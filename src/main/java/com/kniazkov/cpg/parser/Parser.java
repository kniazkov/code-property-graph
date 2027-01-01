/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser;

import com.kniazkov.cpg.analysis.AnalysisPipeline;
import com.kniazkov.cpg.analysis.CppAlternativeResolver;
import com.kniazkov.cpg.analysis.CppFunctionAliasClassifier;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.CppTargetModels;
import com.kniazkov.cpg.graph.PresumedLocations;
import com.kniazkov.cpg.parser.cpp.CppPreprocessor;
import com.kniazkov.cpg.parser.cpp.CppTargetDataModel;
import com.kniazkov.cpg.parser.cpp.MacroProvenance;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.SyntaxError;
import com.kniazkov.cpg.tree.AlternativeNode;
import java.util.ArrayDeque;
import com.kniazkov.cpg.tree.Project;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Source;
import com.kniazkov.cpg.tree.cpp.DirectiveOccurrence;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Parses and analyzes source using one immutable configuration and a shared worker budget.
 * Calls may run concurrently; an externally supplied source provider must be thread-safe.
 */
public final class Parser implements AutoCloseable {

    private final ParserExecution execution;
    private final AnalysisPipeline analysis;
    private final Consumer<String> observer;

    /** Creates a parser with default settings for the given language and revision. */
    public Parser(final Language language) {
        this(ParserConfiguration.builder(language).build());
    }

    /** Creates a parser with the given settings. */
    public Parser(final ParserConfiguration configuration) {
        this(configuration, AnalysisPipeline.forLanguage(configuration.language()));
    }

    Parser(final ParserConfiguration configuration, final Consumer<String> observer) {
        this(configuration, AnalysisPipeline.forLanguage(configuration.language(), observer), observer);
    }

    Parser(final ParserConfiguration configuration, final AnalysisPipeline analysis) {
        this(configuration, analysis, ignored -> { });
    }

    private Parser(final ParserConfiguration configuration, final AnalysisPipeline analysis,
                   final Consumer<String> observer) {
        this(configuration, analysis, observer, CppPreprocessor::snapshot);
    }

    Parser(final ParserConfiguration configuration, final AnalysisPipeline analysis, final Consumer<String> observer,
           final Function<StringSource, CppPreprocessor.Snapshot> preprocessLexer) {
        this.observer = observer;
        this.analysis = Objects.requireNonNull(analysis, "analysis");
        this.execution = new ParserExecution(configuration, preprocessLexer);
    }

    /** Parses unnamed in-memory source text. */
    public Graph parse(final String text) {
        return parse(SourceInputs.fromText(text));
    }

    /** Parses the given immutable source snapshot, preserving its name and physical ranges. */
    public Graph parse(final StringSource source) {
        Objects.requireNonNull(source, "source");
        return execution.run(context -> parse(context, source, context.configuration().translationUnit()));
    }

    /** Parses in-memory source with options local to this call. */
    public Graph parse(final StringSource source, final TranslationUnitOptions options) {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(options, "options");
        return execution.run(context -> parse(context, source, options));
    }

    /**
     * Resolves a path with the configured source provider and parses the returned source.
     * The path uses that provider's syntax, not necessarily a filesystem path.
     *
     * @throws IOException if the source is missing or cannot be read
     */
    public Graph parsePath(final String path) throws IOException {
        return execution.run(context -> {
            final var options = context.configuration().translationUnit();
            return parse(context, resolve(context, path, options));
        });
    }

    /** Resolves and parses one path with options local to this call. */
    public Graph parsePath(final String path, final TranslationUnitOptions options) throws IOException {
        Objects.requireNonNull(options, "options");
        return execution.run(context -> parse(context, resolve(context, path, options)));
    }

    /**
     * Parses immutable in-memory sources as independent units under a common project.
     * The returned units follow input order, including repeated sources.
     */
    public Graph parseProject(final List<? extends StringSource> sources) {
        final List<StringSource> inputs = List.copyOf(sources);
        return execution.run(context -> project(context, inputs, (run, source) ->
            new LoadedInput(source, run.configuration().translationUnit(), source.name())));
    }

    /** One in-memory project unit and its explicit preprocessing options. */
    public record ProjectInput(StringSource source, TranslationUnitOptions options) {
        public ProjectInput {
            Objects.requireNonNull(source, "source");
            Objects.requireNonNull(options, "options");
        }
    }

    /** Parses ordered in-memory units, each with its own preprocessing options. */
    public Graph parseProjectUnits(final List<ProjectInput> units) {
        final var inputs = List.copyOf(units);
        return execution.run(context -> project(context, inputs, (run, input) -> new LoadedInput(input.source(), input.options(), input.source().name())));
    }

    /**
     * Resolves each path with the configured provider and parses the results as a project.
     * Resolution and syntax share the configured worker budget; paths keep their input order.
     *
     * @throws IOException if an input source is missing or cannot be read
     */
    public Graph parseProjectPaths(final List<String> paths) throws IOException {
        final List<String> inputs = List.copyOf(paths);
        try {
            return execution.run(context -> project(context, inputs, (run, path) ->
                resolve(run, path, run.configuration().translationUnit())));
        } catch (final UncheckedIOException exception) {
            throw exception.getCause();
        }
    }

    private record LoadedInput(StringSource source, TranslationUnitOptions options, String entryPath) {
    }

    private static LoadedInput resolve(final ParseContext context, final String path, final TranslationUnitOptions options) throws IOException {
        final String entryPath = options.resolve(path);
        final var source = SourceInputs.fromPath(entryPath, context.configuration().sourceProvider())
            .orElseThrow(() -> new IOException("Source not found: " + path));
        return new LoadedInput(source, options, entryPath);
    }

    private Graph parse(final ParseContext context, final StringSource source, final TranslationUnitOptions options) {
        return parse(context, new LoadedInput(source, options, source.name()));
    }

    private Graph parse(final ParseContext context, final LoadedInput input) {
        final SyntaxUnit unit = awaitSyntax(context.workers().submit(() -> syntax(context, input)));
        return attachPreprocessing(analyze(context, unit.tree(), List.of(unit)), List.of(unit), context.configuration().diagnosticLevel());
    }

    private <T> Graph project(final ParseContext context, final List<T> inputs, final SourceLoader<T> loader) {
        final var pending = new ArrayList<Future<SyntaxUnit>>(inputs.size());
        for (final T input : inputs) {
            pending.add(context.workers().submit(() -> {
                final var unit = loader.load(context, input);
                return syntax(context, unit);
            }));
        }
        // Submit every unit before waiting. Collect futures in input order, not completion order.
        // The caller coordinates the project, leaving even a single worker free to parse.
        final var units = new ArrayList<SyntaxUnit>(pending.size());
        for (final Future<SyntaxUnit> future : pending) {
            units.add(awaitSyntax(future));
        }
        return attachPreprocessing(analyze(context, new Project(null, units.stream().map(SyntaxUnit::tree).toList()), units), units,
            context.configuration().diagnosticLevel());
    }

    private record SyntaxUnit(TranslationUnit tree, CppPreprocessor.Result preprocessing, CppTargetDataModel dataModel) {
    }

    private static SyntaxUnit syntax(final ParseContext context, final LoadedInput input) {
        return switch (context.configuration().language()) {
            case CPP03 -> {
                final var snapshot = context.preprocessingTokens(input.source());
                final var translation = CppPreprocessor.parseTranslation(snapshot, input.options(),
                    context.configuration().sourceProvider(), context::preprocessingTokens, context::tokens,
                    input.entryPath(), context.configuration().translationClock());
                yield new SyntaxUnit(translation.tree(), translation.preprocessing(), input.options().cppDataModel());
            }
        };
    }

    private static Graph attachPreprocessing(final Graph graph, final List<SyntaxUnit> units,
                                             final DiagnosticLevel diagnosticLevel) {
        if (units.stream().allMatch(unit -> unit.preprocessing().occurrences().isEmpty()
            && unit.preprocessing().definitions().isEmpty() && unit.preprocessing().reports().isEmpty()
            && unit.preprocessing().expansions().isEmpty())) {
            return graph;
        }
        // Analysis may replace syntax nodes; attach to the final translation unit, not a speculative root.
        final List<? extends Node> roots = graph.root() instanceof Project project
            ? project.translationUnits() : List.of(graph.root());
        final var builder = graph.edit();
        for (int index = 0; index < units.size(); index++) {
            final Node anchor = roots.get(index);
            final var preprocessing = units.get(index).preprocessing();
            ConditionalPresence.attach(builder, anchor, preprocessing.conditionalPresence());
            if (!preprocessing.lineMappings().isEmpty()) {
                // Key by physical occurrence now; the persisted owner edge survives name-only source JSON.
                final var owners = new IdentityHashMap<Source, Node>();
                preprocessing.includes().forEach(entry -> owners.put(entry.source(), entry.directive()));
                preprocessing.lineMappings().forEach(mapping -> {
                    final var directive = mapping.directive();
                    final Node owner = owners.getOrDefault(directive.range().source(), anchor);
                    builder.addEdge(owner, directive, Relation.HAS_LINE_MAPPING);
                    builder.addProperty(directive, PresumedLocations.PHYSICAL_LINE_START, mapping.physicalLine());
                    builder.addProperty(directive, PresumedLocations.PRESUMED_LINE_START, mapping.presumedLine());
                    if (mapping.presumedName() != null) {
                        builder.addProperty(directive, PresumedLocations.PRESUMED_SOURCE_NAME, mapping.presumedName());
                    }
                });
            }
            preprocessing.occurrences().forEach(item -> builder.addEdge(anchor, item, Relation.HAS_DIRECTIVE));
            preprocessing.inactive().forEach(item -> builder.addEdge(anchor, item, Relation.HAS_INACTIVE_CODE));
            MacroProvenance.attach(builder, anchor, preprocessing);
            preprocessing.conditions().forEach(condition -> {
                condition.operands().forEach(operand ->
                    builder.addEdge(condition.directive(), operand, Relation.HAS_CONDITION_OPERAND));
                if (condition.branchMayChange()) {
                    builder.addProperty(condition.directive(), DirectiveOccurrence.BRANCH_MAY_CHANGE, true);
                }
            });
            preprocessing.reports().forEach(item -> {
                if (item.diagnostic().severity() != com.kniazkov.cpg.tree.Diagnostic.Severity.INFO
                    || diagnosticLevel == DiagnosticLevel.INFO) {
                    final Node owner = item.unterminatedComment()
                        ? committedCommentAnchor(anchor, item) : item.occurrence() == null ? anchor : item.occurrence();
                    // A syntax pass may already have published the same physical error
                    // on the recovery node. In syntax-only/OFF we still retain the mandatory report.
                    if (!item.unterminatedComment() || graph.edges(owner).stream().noneMatch(edge ->
                        edge.relation() == Relation.HAS_DIAGNOSTIC && edge.node() instanceof com.kniazkov.cpg.tree.Diagnostic report
                            && report.phase() == item.diagnostic().phase() && report.code().equals(item.diagnostic().code())
                            && report.parameters().equals(item.diagnostic().parameters()))) {
                        builder.addEdge(owner, item.diagnostic(), Relation.HAS_DIAGNOSTIC);
                    }
                }
                if (item.failureKind() != null) {
                    builder.addProperty(item.occurrence(), DirectiveOccurrence.INCLUDE_FAILURE_KIND, item.failureKind());
                    builder.addProperty(item.occurrence(), DirectiveOccurrence.INCLUDE_FAILED_CANDIDATE, item.candidate());
                }
            });
        }
        final var preprocessingGraph = builder.create();
        final var entries = new IdentityHashMap<Source, DirectiveOccurrence>();
        final var origins = preprocessingGraph.edit();
        for (final var unit : units) {
            for (final var entry : unit.preprocessing().includes()) {
                entries.put(entry.source(), entry.directive());
                origins.addProperty(entry.directive(), DirectiveOccurrence.INCLUDE_ORDINAL, entry.ordinal());
                origins.addProperty(entry.directive(), DirectiveOccurrence.INCLUDE_SPELLING, entry.spelling());
                origins.addProperty(entry.directive(), DirectiveOccurrence.INCLUDE_ENTRY_PATH, entry.entryPath());
                origins.addProperty(entry.directive(), DirectiveOccurrence.INCLUDE_SOURCE_IDENTITY, entry.source().identity());
            }
        }
        if (entries.isEmpty()) {
            return preprocessingGraph;
        }
        // Physical source objects are per occurrence; an equal path or offset is not an identity.
        for (final var node : preprocessingGraph.nodes()) {
            node.fragment().ifPresent(range -> {
                final var owner = entries.get(range.source());
                if (owner != null) {
                    origins.addEdge(node, owner, Relation.FROM_INCLUDE);
                    if (node instanceof DirectiveOccurrence directive && directive.name().equals("include")) {
                        origins.addEdge(owner, directive, Relation.HAS_NESTED_INCLUDE);
                    }
                }
            });
        }
        return origins.create();
    }

    private static Node committedCommentAnchor(final Node unit, final CppPreprocessor.Report report) {
        final var pending = new ArrayDeque<Node>();
        pending.push(unit);
        while (!pending.isEmpty()) {
            final var node = pending.pop();
            if (node instanceof SyntaxError error && report.representedBy(error)) {
                return node;
            }
            final List<? extends Node> alternatives = node instanceof AlternativeNode choice
                ? choice.alternatives() : List.of();
            node.type().children().forEach(role -> node.children(role.tag()).stream()
                .filter(child -> alternatives.stream().noneMatch(candidate -> candidate == child))
                .forEach(pending::push));
        }
        return unit;
    }

    private Graph analyze(final ParseContext context, final Node root, final List<SyntaxUnit> units) {
        final Graph syntax = Graph.builder().setRoot(root).create();
        try {
            final var configuration = context.configuration();
            final Graph input = configuration.analysisMode() == ParserConfiguration.AnalysisMode.SYNTAX_ONLY
                ? syntax : switch (configuration.language()) {
                    case CPP03 -> {
                        observer.accept("resolve-alternatives");
                        yield CppAlternativeResolver.resolve(syntax, context.workers(), units.stream()
                            .map(unit -> unit.preprocessing().expansions().stream().map(CppPreprocessor.Expansion::invocation).toList()).toList());
                    }
                };
            // Attach after syntax replacement, before the semantic passes run. Each final
            // unit is matched to its own input options, even for repeated source occurrences.
            final Graph configured = withTargetModels(input, units);
            final Graph classified = configuration.analysisMode() == ParserConfiguration.AnalysisMode.SYNTAX_ONLY
                ? configured : CppFunctionAliasClassifier.resolve(configured, context.workers());
            // Reclassification rebuilds the syntax tree. Preserve each
            // translation unit's configured model for its actual analysis.
            return analysis.run(classified == configured ? configured : withTargetModels(classified, units),
                configuration, context.workers());
        } catch (final InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Parsing interrupted", exception);
        }
    }

    private static Graph withTargetModels(final Graph graph, final List<SyntaxUnit> units) {
        if (units.stream().allMatch(unit -> CppTargetDataModel.DEFAULT.equals(unit.dataModel()))) {
            return graph;
        }
        final List<TranslationUnit> roots = graph.root() instanceof Project project
            ? project.translationUnits() : List.of((TranslationUnit) graph.root());
        final var builder = graph.edit();
        for (int index = 0; index < units.size(); index++) {
            CppTargetModels.attach(builder, roots.get(index), units.get(index).dataModel());
        }
        return builder.create();
    }

    private static SyntaxUnit awaitSyntax(final Future<SyntaxUnit> future) {
        try {
            return future.get();
        } catch (final ExecutionException exception) {
            final Throwable cause = exception.getCause();
            if (cause instanceof IOException failure) {
                throw new UncheckedIOException(failure);
            }
            if (cause instanceof RuntimeException failure) {
                throw failure;
            }
            if (cause instanceof Error failure) {
                throw failure;
            }
            throw new IllegalStateException("Syntax worker failed", cause);
        } catch (final InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Parsing interrupted", exception);
        }
    }

    @FunctionalInterface
    private interface SourceLoader<T> {

        LoadedInput load(ParseContext context, T input) throws IOException;
    }

    /** Stops admitting work, drains accepted parse calls, and releases the worker pool. */
    @Override
    public void close() {
        execution.close();
    }
}
