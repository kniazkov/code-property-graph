/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.Edge;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.PresumedLocations;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.DiagnosticLevel;
import com.kniazkov.cpg.tree.AlternativeNode;
import com.kniazkov.cpg.tree.ChildDescriptor;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.Diagnostic.Phase;
import com.kniazkov.cpg.tree.Diagnostic.Severity;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.FunctionSuffix;
import com.kniazkov.cpg.tree.Parameter;
import com.kniazkov.cpg.tree.MetadataSource;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Position;
import com.kniazkov.cpg.tree.Source;
import com.kniazkov.cpg.tree.SyntaxError;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** Reads diagnostic data from a prepared graph without running other analysis passes. */
public final class DiagnosticCollector {

    private static final Comparator<Fragment> RANGES = Comparator
        .comparing((Fragment range) -> range.source().name(), Comparator.nullsFirst(Comparator.naturalOrder()))
        .thenComparingInt(range -> range.begin().offset())
        .thenComparingInt(range -> range.end().offset())
        .thenComparingInt(range -> range.begin().line())
        .thenComparingInt(range -> range.begin().column())
        .thenComparingInt(range -> range.end().line())
        .thenComparingInt(range -> range.end().column());

    private static final Comparator<Diagnostic> SOURCE_ORDER = Comparator
        .comparing((Diagnostic value) -> value.fragment().orElse(null), Comparator.nullsLast(RANGES))
        .thenComparing(Diagnostic::phase)
        .thenComparing(Diagnostic::severity)
        .thenComparing(Diagnostic::code)
        .thenComparing(Diagnostic::parameters, DiagnosticCollector::compareArguments);

    private DiagnosticCollector() {
    }

    /**
     * Returns immutable, unformatted reports from committed syntax and its diagnostic edges.
     * Named sources are ordered by name, then by physical range; rangeless reports come last.
     * Unresolved candidates and detached anchors are not committed syntax.
     */
    public static List<Diagnostic> collect(final Graph graph) {
        return findings(graph).stream().map(Finding::diagnostic).toList();
    }

    /**
     * Presents collected reports above a threshold without rewriting the graph, including
     * mandatory preprocessing failures and recoverable syntax errors in the original snapshot.
     */
    public static List<Diagnostic> collect(final Graph graph, final DiagnosticLevel level) {
        return findings(graph, level).stream().map(Finding::diagnostic).toList();
    }

    /** One distinct report and the committed AST occurrences that own it. */
    public record Finding(Diagnostic diagnostic, List<Node> anchors) {
        public Finding {
            Objects.requireNonNull(diagnostic);
            anchors = List.copyOf(anchors);
        }
    }

    /** Collects the same reports as collect(), retaining anchors for graph projections. */
    public static List<Finding> findings(final Graph graph) {
        Objects.requireNonNull(graph, "graph");
        final var findings = new ArrayList<Occurrences>();
        final Map<Diagnostic, Occurrences> seen = new IdentityHashMap<>();
        final Map<ReportKey, Occurrences> positioned = new HashMap<>();
        for (final Location location : committedNodes(graph)) {
            final Node node = location.node();
            final Map<ReportKey, Occurrences> rangelessAtNode = new HashMap<>();
            final var reports = new ArrayList<Diagnostic>();
            for (final Edge edge : graph.edges(node)) {
                if (edge.relation() == Relation.HAS_DIAGNOSTIC) {
                    reports.add((Diagnostic) edge.node());
                }
            }
            if (node instanceof SyntaxError error && !isPreprocessingInvocation(error.code())) {
                reports.add(syntaxDiagnostic(graph, location, error));
            }
            for (final Diagnostic report : reports) {
                final ReportKey key = ReportKey.of(graph, report, location);
                // A positioned report identifies a physical occurrence. Without a range,
                // equal codes at different anchors can represent independent problems.
                final var index = key.fragment().isPresent() ? positioned : rangelessAtNode;
                Occurrences occurrence = seen.getOrDefault(report, index.get(key));
                if (occurrence == null) {
                    occurrence = new Occurrences(report);
                    findings.add(occurrence);
                }
                seen.put(report, occurrence);
                index.putIfAbsent(key, occurrence);
                occurrence.add(node);
            }
        }
        return findings.stream().map(Occurrences::freeze)
            .sorted(Comparator.comparing(Finding::diagnostic, SOURCE_ORDER)).toList();
    }

    /** Filters report presentation while preserving the same diagnostic objects and anchors. */
    public static List<Finding> findings(final Graph graph, final DiagnosticLevel level) {
        Objects.requireNonNull(level, "level");
        return findings(graph).stream().filter(finding -> level.accepts(finding.diagnostic().severity())).toList();
    }

    private static final class Occurrences {
        private final Diagnostic report;
        private final List<Node> anchors = new ArrayList<>();
        private final Set<Node> seen = identitySet();

        Occurrences(Diagnostic report) { this.report = report; }

        void add(Node anchor) {
            if (seen.add(anchor)) {
                anchors.add(anchor);
            }
        }

        Finding freeze() { return new Finding(report, anchors); }
    }

    /** Publishes syntax reports for the configured analysis product without mutating the tree. */
    static void publishSyntax(final Graph graph, final Writer writer) {
        for (final Location location : committedNodes(graph)) {
            final Node node = location.node();
            if (node instanceof SyntaxError error && !isPreprocessingInvocation(error.code())) {
                publish(graph, writer, location, syntaxDiagnostic(graph, location, error));
            } else if (node instanceof Parameter parameter
                && ParameterScopeRules.callableOwner(graph, parameter) instanceof FunctionSuffix) {
                // The committed owner is a recursive function-type clause, not the
                // declared callable's own clause. Keep the actual written expression;
                // diagnose its placement independently of computed types and lookup.
                parameter.defaultArgument().filter(argument -> !(argument instanceof SyntaxError))
                    .ifPresent(argument -> publish(graph, writer, location,
                        new Diagnostic(argument.fragment().orElse(null), Phase.SYNTAX, Severity.ERROR,
                            DiagnosticCodes.INVALID_DEFAULT_ARGUMENT_PLACEMENT, List.of())));
            }
        }
    }

    /**
     * Publishes a report on a committed syntax anchor if the prepared input does not already
     * contain the same report there. Different codes, arguments and ranges stay independent.
     * Concurrent publications are still deduplicated by the collector.
     */
    static void publish(final Graph graph, final Writer writer, final Node anchor, final Diagnostic diagnostic) {
        TranslationUnit unit = null;
        for (Node current = anchor; current != null; current = graph.parent(current).orElse(null)) {
            if (current instanceof TranslationUnit owner) {
                unit = owner;
                break;
            }
        }
        publish(graph, writer, new Location(anchor, unit), diagnostic);
    }

    private static void publish(final Graph graph, final Writer writer, final Location location,
                                final Diagnostic diagnostic) {
        final var expected = ReportKey.of(graph, diagnostic, location);
        final Node anchor = location.node();
        if (graph.edges(anchor).stream().noneMatch(edge -> edge.relation() == Relation.HAS_DIAGNOSTIC
            && expected.equals(ReportKey.of(graph, (Diagnostic) edge.node(), location)))) {
            writer.addDiagnostic(anchor, diagnostic);
        }
    }

    private static boolean isPreprocessingInvocation(final String code) {
        return code.equals("preprocessing.macroArgumentCount") || code.equals("preprocessing.emptyMacroArgument")
            || code.equals("preprocessing.unterminatedMacroInvocation");
    }

    private static Diagnostic syntaxDiagnostic(final Graph graph, final Location location, final SyntaxError error) {
        final boolean lexical = error.code().equals("lexicalError");
        if (lexical) {
            // Historical JSON stored some lexer failures as SYNTAX.
            // Preserve that stored fact instead of inventing a second LEXICAL report on read.
            final var legacy = new Diagnostic(error.diagnosticFragment().orElse(null), Phase.SYNTAX, Severity.ERROR,
                error.code(), error.parameters());
            final var key = ReportKey.of(graph, legacy, location);
            if (graph.edges(location.node()).stream().anyMatch(edge -> edge.relation() == Relation.HAS_DIAGNOSTIC
                && key.equals(ReportKey.of(graph, (Diagnostic) edge.node(), location)))) {
                return legacy;
            }
        }
        return new Diagnostic(error.diagnosticFragment().orElse(null), lexical || error.code().equals("lexical.invalidIdentifier") ? Phase.LEXICAL :
            "preprocessing.invalidTokenPaste".equals(error.code()) || "preprocessing.invalidStringization".equals(error.code())
                ? Phase.PREPROCESSING : Phase.SYNTAX, Severity.ERROR,
            error.code(), error.parameters());
    }

    private static List<Location> committedNodes(final Graph graph) {
        final var nodes = new ArrayList<Location>();
        final var pending = new ArrayDeque<Location>();
        final Set<Node> seen = identitySet();
        pending.push(new Location(graph.root(), null));
        while (!pending.isEmpty()) {
            final Location location = pending.pop();
            final Node node = location.node();
            if (!seen.add(node)) {
                continue;
            }
            final TranslationUnit unit = node instanceof TranslationUnit own ? own : location.unit();
            nodes.add(new Location(node, unit));
            if (node instanceof TranslationUnit) {
                // Directive occurrences are committed but detached from C++ syntax.
                graph.edges(node).stream().filter(edge -> edge.relation() == Relation.HAS_DIRECTIVE || edge.relation() == Relation.HAS_MACRO_INVOCATION)
                    .forEach(edge -> pending.push(new Location(edge.node(), unit)));
            }
            final List<? extends Node> alternatives = node instanceof AlternativeNode unresolved
                ? unresolved.alternatives() : List.of();
            // Walk child roles, not graph vertices: rejected candidates may still be edge sources.
            final var roles = new ArrayList<>(node.type().children());
            for (final ChildDescriptor role : roles.reversed()) {
                for (final Node child : node.children(role.tag()).reversed()) {
                    if (alternatives.stream().noneMatch(candidate -> candidate == child)) {
                        pending.push(new Location(child, unit));
                    }
                }
            }
        }
        return nodes;
    }

    private static <T> Set<T> identitySet() {
        return Collections.newSetFromMap(new IdentityHashMap<>());
    }

    private static int compareArguments(final List<String> first, final List<String> second) {
        for (int index = 0; index < Math.min(first.size(), second.size()); index++) {
            final int comparison = first.get(index).compareTo(second.get(index));
            if (comparison != 0) {
                return comparison;
            }
        }
        return Integer.compare(first.size(), second.size());
    }

    private record Location(Node node, TranslationUnit unit) {
    }

    private record SourceRange(String name, AnonymousSource anonymous, Position begin, Position end) {

        private static SourceRange of(final Fragment fragment, final Location location) {
            final Source source = fragment.source();
            final String name = source.name();
            Source anonymous = null;
            if (name.isEmpty()) {
                // The wire stores no identity for a detached anonymous source. Reuse the
                // anonymous anchor's source on read so a syntax report still matches its edge.
                anonymous = source instanceof MetadataSource
                    ? location.node().fragment().map(Fragment::source).filter(value -> value.name().isEmpty()).orElse(source)
                    : source;
            }
            // Independent units can share cached lexer fragments for identical anonymous input.
            return new SourceRange(name, anonymous == null ? null : new AnonymousSource(anonymous, location.unit()),
                fragment.begin(), fragment.end());
        }
    }

    private record AnonymousSource(Source source, TranslationUnit unit) {

        @Override
        public boolean equals(final Object other) {
            return other instanceof AnonymousSource anonymous && source == anonymous.source && unit == anonymous.unit;
        }

        @Override
        public int hashCode() {
            return 31 * System.identityHashCode(source) + System.identityHashCode(unit);
        }
    }

    private record ReportKey(Optional<SourceRange> fragment, Optional<PresumedLocations.Location> presumed,
                             Phase phase, Severity severity, String code, List<String> parameters) {

        private static ReportKey of(final Graph graph, final Diagnostic diagnostic, final Location location) {
            final var presumed = diagnostic.fragment().map(range -> {
                final var display = PresumedLocations.location(graph, location.node(), range.begin());
                // Keep existing physical deduplication unless two occurrences display different locations.
                return display.sourceName().equals(range.source().name()) && display.position().equals(range.begin())
                    ? null : display;
            });
            return new ReportKey(diagnostic.fragment().map(range -> SourceRange.of(range, location)), presumed,
                diagnostic.phase(), diagnostic.severity(), diagnostic.code(), diagnostic.parameters());
        }
    }
}
