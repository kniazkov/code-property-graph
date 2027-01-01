/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.analysis.dataflow.ComputedDataFlowPass;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Diagnostic.Severity;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Project;
import com.kniazkov.cpg.tree.Properties;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Consumer;

/** Connects the parser's analysis settings to the internal pass planner and runner. */
public final class AnalysisPipeline {

    private static final AnalysisProduct DIAGNOSTICS =
        new AnalysisProduct("diagnostics", Set.of(Relation.HAS_DIAGNOSTIC), Set.of());

    private static final AnalysisProduct SCOPES =
        new AnalysisProduct("scopes", Set.of(Relation.HAS_SCOPE, Relation.PARENT_SCOPE), Set.of());

    private static final AnalysisProduct ORDINARY_DECLARATIONS = new AnalysisProduct(
        "ordinary-declarations", Set.of(Relation.DECLARES), Set.of(Properties.DECLARATION_OFFSET, Properties.DECLARATION_KIND,
            Properties.IDENTIFIER_RESERVATION, Properties.STORAGE_CLASS, Properties.TYPEDEF, Properties.BASE_CONST, Properties.BASE_VOLATILE));

    private static final AnalysisProduct INLINE_DECLARATIONS = new AnalysisProduct(
        "inline-declarations", ORDINARY_DECLARATIONS.relations(), ORDINARY_DECLARATIONS.properties());

    private static final AnalysisProduct DECLARATIONS = new AnalysisProduct(
        "declarations", Set.of(Relation.DECLARES), Set.of(Properties.DECLARATION_OFFSET, Properties.DECLARATION_KIND,
            Properties.IDENTIFIER_RESERVATION, Properties.STORAGE_CLASS, Properties.TYPEDEF, Properties.BASE_CONST,
            Properties.BASE_VOLATILE, Properties.DECLARATION_ORDER));

    private static final AnalysisProduct DECLARATION_ENTITIES = new AnalysisProduct("declaration-entities",
        Set.of(Relation.HAS_ENTITY, Relation.ENTITY_SCOPE, Relation.ENTITY_TYPE, Relation.ENTITY_DEFINITION,
            Relation.HAS_DIAGNOSTIC), Set.of());

    private static final AnalysisProduct REFERENCES =
        new AnalysisProduct("name-references", Set.of(Relation.REFERS_TO, Relation.HAS_DIAGNOSTIC),
            Set.of(Properties.INVALID_DEFAULT_NAME));

    private static final AnalysisProduct DECLARATION_TYPES = new AnalysisProduct("declaration-types",
        Set.of(Relation.HAS_TYPE, Relation.HAS_WRITTEN_TYPE, Relation.HAS_FUNCTION_TYPE, Relation.TYPE_RESULT, Relation.TYPE_PARAMETER,
            Relation.TYPE_ELEMENT, Relation.TYPE_UNQUALIFIED, Relation.TYPE_DECLARATION, Relation.LINKAGE_TYPEDEF), Set.of(Properties.INVALID_FUNCTION_TYPE));

    private static final AnalysisProduct EXPRESSION_TYPES = new AnalysisProduct("expression-types",
        Set.of(Relation.HAS_TYPE, Relation.HAS_DIAGNOSTIC, Relation.HAS_CONVERSION, Relation.CONVERSION_SOURCE, Relation.TYPE_ELEMENT, Relation.DEFAULT_CALL_TARGET), Set.of());

    private static final AnalysisProduct DEFAULT_EXPRESSION_TYPES = new AnalysisProduct(
        "default-expression-types", EXPRESSION_TYPES.relations(), EXPRESSION_TYPES.properties());

    private static final AnalysisProduct INITIALIZER_CONVERSIONS = new AnalysisProduct("initializer-conversions",
        Set.of(Relation.HAS_CONVERSION, Relation.CONVERSION_SOURCE, Relation.HAS_TYPE), Set.of());

    private static final AnalysisProduct PARAMETER_CONVERSIONS = new AnalysisProduct(
        "parameter-conversions", INITIALIZER_CONVERSIONS.relations(), INITIALIZER_CONVERSIONS.properties());

    private static final AnalysisProduct DEFAULT_ARGUMENTS = new AnalysisProduct("default-arguments",
        Set.of(Relation.AVAILABLE_DEFAULT, Relation.HAS_DIAGNOSTIC),
        Set.of(Properties.DEFAULT_ARGUMENT_STATUS, Properties.DEFAULT_ARGUMENT_COUNT));

    private static final AnalysisProduct CALL_LOOKUP = new AnalysisProduct("ordinary-call-lookup",
        Set.of(Relation.CALL_CANDIDATE, Relation.CALL_LOOKUP_SCOPE),
        Set.of(Properties.CALL_LOOKUP_STATUS, Properties.CALL_CANDIDATE_COUNT));

    private static final AnalysisProduct CALL_TARGETS = new AnalysisProduct("call-targets",
        Set.of(Relation.CALLS, Relation.EFFECTIVE_TARGET, Relation.HAS_DEFAULT_APPLICATION,
            Relation.APPLICATION_PARAMETER, Relation.APPLICATION_EXPRESSION, Relation.APPLICATION_CONVERSION,
            Relation.HAS_TYPE),
        Set.of(Properties.EFFECTIVE_ARGUMENT_STATUS, Properties.EFFECTIVE_ARGUMENT_COUNT));

    private static final AnalysisProduct CONSTANTS =
        new AnalysisProduct("integer-constants", Set.of(), Set.of(Properties.CONSTANT_VALUE, Properties.UNSIGNED_CONSTANT_VALUE,
            Properties.FLOATING_CONSTANT_COEFFICIENT, Properties.FLOATING_CONSTANT_EXPONENT, Properties.BOOLEAN_CONSTANT_VALUE, Properties.STRING_ELEMENT_CODE));

    private static final AnalysisProduct CONTROL_FLOW = new AnalysisProduct("control-flow",
        Set.of(Relation.HAS_ENTRY, Relation.HAS_EXIT, Relation.CFG_NEXT, Relation.CFG_EVALUATES,
            Relation.CFG_TRUE, Relation.CFG_FALSE, Relation.CFG_DEFAULT_ORIGIN, Relation.CFG_DEFAULT_CALL,
            Relation.CFG_DEFAULT_APPLICATION, Relation.CFG_DEFAULT_CALL_TARGET), Set.of());

    private static final AnalysisProduct DATA_FLOW = new AnalysisProduct("data-flow",
        Set.of(Relation.DFG_INITIALIZES, Relation.DFG_READ, Relation.DFG_WRITE,
            Relation.DFG_ARGUMENT, Relation.DFG_RETURN, Relation.FLOW_ORIGIN,
            Relation.FLOW_CALL, Relation.FLOW_RECEIVER), Set.of());

    private static final Set<AnalysisResult> CPP03_RESULTS = Set.of(AnalysisResult.DIAGNOSTICS, AnalysisResult.SCOPES,
        AnalysisResult.DECLARATIONS, AnalysisResult.DECLARATION_ENTITIES, AnalysisResult.REFERS_TO, AnalysisResult.HAS_TYPE, AnalysisResult.CALL_LOOKUP, AnalysisResult.CALLS,
        AnalysisResult.CONSTANTS, AnalysisResult.CFG, AnalysisResult.DFG, AnalysisResult.DEFAULT_ARGUMENTS);

    private final BiFunction<Graph, ParserConfiguration, Catalog> catalog;

    AnalysisPipeline(final Function<Graph, Catalog> catalog) {
        Objects.requireNonNull(catalog, "catalog");
        this.catalog = (graph, configuration) -> catalog.apply(graph);
    }

    private AnalysisPipeline(final BiFunction<Graph, ParserConfiguration, Catalog> catalog) {
        this.catalog = catalog;
    }

    /** Selects the built-in catalog for the language revision. */
    public static AnalysisPipeline forLanguage(final Language language) {
        return switch (language) {
            case CPP03 -> new AnalysisPipeline(AnalysisPipeline::cpp03);
        };
    }

    /** Selects the built-in catalog with a callback at the start of each actual pass invocation. */
    public static AnalysisPipeline forLanguage(final Language language, final Consumer<String> observer) {
        final var pipeline = forLanguage(language);
        Objects.requireNonNull(observer, "observer");
        return new AnalysisPipeline((graph, configuration) -> {
            final Catalog original = pipeline.catalog.apply(graph, configuration);
            final var wrapped = original.contracts().stream().map(contract -> new PassContract(
                contract.name(), contract.requires(), contract.provides(), (input, writer) -> {
                    observer.accept(contract.name());
                    contract.pass().run(input, writer);
                })).toList();
            return new Catalog(wrapped, original.outputs());
        });
    }

    /**
     * Applies the configured analysis to the syntax graph on the parser's worker budget.
     * A failed plan does not appear to the caller as a fully analyzed graph.
     *
     * @throws InterruptedException if the coordinator is interrupted
     */
    public Graph run(final Graph graph, final ParserConfiguration configuration, final ExecutorService workers)
        throws InterruptedException {
        if (configuration.analysisMode() == ParserConfiguration.AnalysisMode.SYNTAX_ONLY) {
            // Do not even bind passes to the graph for a syntax-only run.
            return graph;
        }
        final Catalog available = catalog.apply(graph, configuration);
        final List<ScopedResult> requested = configuration.analysisResults(available.outputs().keySet()).stream()
            .flatMap(category -> available.outputs().get(category).stream()).toList();
        if (requested.isEmpty()) {
            return graph;
        }
        final var result = AnalysisOrchestrator.run(graph, PassPlan.build(available.contracts(), requested), workers);
        if (!result.failures().isEmpty()) {
            final var first = result.failures().getFirst();
            final var error = new IllegalStateException("Analysis pass failed: " + first.contract().name(), first.cause());
            result.failures().stream().skip(1).map(AnalysisOrchestrator.Failure::cause).forEach(error::addSuppressed);
            throw error;
        }
        return result.graph();
    }

    private static Catalog cpp03(final Graph graph, final ParserConfiguration configuration) {
        final var output = new ScopedResult(DIAGNOSTICS, graph.root());
        final var pass = new PassContract("collect-syntax-diagnostics", List.of(), List.of(output),
            (input, writer) -> {
                // Today this pass only emits errors, so OFF is the only threshold that suppresses them.
                if (configuration.diagnosticLevel().accepts(Severity.ERROR)) {
                    DiagnosticCollector.publishSyntax(input, writer);
                }
            });
        final var scopes = new ScopedResult(SCOPES, graph.root());
        final var scopePass = new PassContract("build-lexical-scopes", List.of(), List.of(scopes), new ScopePass());
        final var declarations = new ScopedResult(DECLARATIONS, graph.root());
        final boolean inline = NamedInlineDeclarationPass.hasPotential(graph);
        final boolean introduce = inline || ClassOccurrenceReplay.hasPublicPotential(graph);
        final var ordinary = introduce ? new ScopedResult(ORDINARY_DECLARATIONS, graph.root()) : declarations;
        final var declarationPass = new PassContract("index-declarations", List.of(scopes), List.of(ordinary),
            new DeclarationPass(configuration.diagnosticLevel().accepts(Severity.ERROR), introduce));
        final var references = new ScopedResult(REFERENCES, graph.root());
        final var lookupPass = new PassContract("resolve-simple-names", List.of(declarations), List.of(references),
            new NameLookupPass(configuration.diagnosticLevel().accepts(Severity.ERROR)));
        // Each unit is a parallel job; the pool belongs to this catalog/run, never to the Parser.
        final var contracts = new ArrayList<>(List.of(pass, scopePass, declarationPass, lookupPass));
        if (introduce) {
            // The producer needs committed ordinary declaration edges and
            // roles. Its one ordered overlay is published as the same public
            // product that every downstream pass already consumes.
            final var indexed = inline ? new ScopedResult(INLINE_DECLARATIONS, graph.root()) : ordinary;
            if (inline) contracts.add(new PassContract("index-named-inline-definitions", List.of(ordinary), List.of(indexed),
                new NamedInlineDeclarationPass()));
            contracts.add(new PassContract("introduce-elaborated-class-names", List.of(indexed), List.of(declarations),
                new IntroducedClassDeclarationPass(configuration.diagnosticLevel().accepts(Severity.ERROR), true)));
        }
        final List<? extends Node> units = graph.root() instanceof Project project
            ? project.translationUnits() : List.of(graph.root());
        final var typed = new ArrayList<ScopedResult>();
        final var pool = new TypePool();
        for (final Node unit : units) {
            final var result = new ScopedResult(DECLARATION_TYPES, unit);
            typed.add(result);
            contracts.add(new PassContract("type-declarations", List.of(declarations), List.of(result),
                new DeclarationTypePass(pool, unit, configuration.diagnosticLevel().accepts(Severity.ERROR))));
        }
        // Entity indexing observes canonical declaration types, not resolved
        // call sites. It remains independently selectable; the later exact
        // call selection consumes only its proved visible memberships.
        final var entities = new ScopedResult(DECLARATION_ENTITIES, graph.root());
        contracts.add(new PassContract("index-declaration-entities", typed, List.of(entities),
            new DeclarationEntityPass(configuration.diagnosticLevel().accepts(Severity.ERROR))));
        // Default availability is a declaration-prefix fact. It deliberately
        // does not depend on global entities (which may include later declarations),
        // expression lookup, default conversion, or executed calls.
        final var defaults = new ScopedResult(DEFAULT_ARGUMENTS, graph.root());
        contracts.add(new PassContract("index-default-arguments", typed, List.of(defaults),
            new DefaultArgumentPass(configuration.diagnosticLevel().accepts(Severity.ERROR))));
        final var expressionTypes = new ScopedResult(EXPRESSION_TYPES, graph.root());
        // The declaration and reference products must be visible before inspecting expressions.
        final var prerequisites = new ArrayList<>(typed);
        prerequisites.add(references);
        final var callLookup = new ScopedResult(CALL_LOOKUP, graph.root());
        contracts.add(new PassContract("lookup-called-names", List.of(declarations), List.of(callLookup), new CallLookupPass()));
        final var calls = new ScopedResult(CALL_TARGETS, graph.root());
        final var requested = configuration.analysisResults(CPP03_RESULTS);
        final boolean resolveCalls = requested.contains(AnalysisResult.CALLS) || requested.contains(AnalysisResult.DFG);
        // sizeof may need an unevaluated call's result even when executed
        // CALLS were not requested. Both paths consume the ordinary lookup.
        // Written defaults can have a known declaration-context call type
        // without implying execution or selecting the CALLS product.
        if (resolveCalls || DefaultNameContext.hasWrittenNamedCall(graph)
            || graph.treeNodes().stream().anyMatch(com.kniazkov.cpg.tree.cpp.Sizeof.class::isInstance)) {
            prerequisites.add(callLookup);
            prerequisites.add(entities);
        }
        final boolean writtenDefaults = graph.treeNodes().stream().anyMatch(node ->
            node instanceof com.kniazkov.cpg.tree.Parameter parameter && parameter.defaultArgument().isPresent());
        final boolean reportErrors = configuration.diagnosticLevel().accepts(Severity.ERROR);
        final List<ScopedResult> ordinaryPrerequisites;
        if (writtenDefaults) {
            // The two typing stages share canonical identities, but each sees
            // committed facts from the preceding phase. A written default is
            // typed in the declaring environment before any ordinary call.
            final var nativeDefaults = new ScopedResult(DEFAULT_EXPRESSION_TYPES, graph.root());
            contracts.add(new PassContract("type-default-expressions", prerequisites, List.of(nativeDefaults),
                new ExpressionTypePass(pool, reportErrors, resolveCalls, true, ExpressionTypePass.PhaseSelection.DEFAULTS)));
            if (requested.contains(AnalysisResult.HAS_TYPE)) {
                final var parameterConversions = new ScopedResult(PARAMETER_CONVERSIONS, graph.root());
                contracts.add(new PassContract("convert-parameter-defaults", List.of(nativeDefaults),
                    List.of(parameterConversions), new InitializerConversionPass(InitializerConversionPass.PhaseSelection.PARAMETERS)));
                ordinaryPrerequisites = List.of(parameterConversions);
            } else {
                // CALLS/DFG and constants may require expression types without
                // requesting initializer conversions. Preserve that public boundary.
                ordinaryPrerequisites = List.of(nativeDefaults);
            }
        } else {
            ordinaryPrerequisites = prerequisites;
        }
        // At each ordinary occurrence: type children, resolve the target, publish its result type.
        final var products = resolveCalls ? List.of(expressionTypes, calls) : List.of(expressionTypes);
        contracts.add(new PassContract("type-expressions", ordinaryPrerequisites, products,
            new ExpressionTypePass(pool, reportErrors, resolveCalls, true, writtenDefaults
                ? ExpressionTypePass.PhaseSelection.ORDINARY : ExpressionTypePass.PhaseSelection.ALL,
                writtenDefaults && resolveCalls)));
        final var conversions = new ScopedResult(INITIALIZER_CONVERSIONS, graph.root());
        contracts.add(new PassContract("convert-initializers", List.of(expressionTypes), List.of(conversions),
            new InitializerConversionPass(writtenDefaults
                ? InitializerConversionPass.PhaseSelection.ORDINARY : InitializerConversionPass.PhaseSelection.ALL)));
        final var constants = new ScopedResult(CONSTANTS, graph.root());
        // Literal-only forms retain their old independent contract. sizeof
        // needs the type of its unevaluated operand, including resolved declarations.
        final boolean needsOperandTypes = graph.treeNodes().stream().anyMatch(node ->
            node instanceof com.kniazkov.cpg.tree.cpp.Sizeof
                || node instanceof com.kniazkov.cpg.tree.Subscript subscript
                    && (AddressCompatibility.ungroup(subscript.left()) instanceof com.kniazkov.cpg.tree.StringLiteral
                        || AddressCompatibility.ungroup(subscript.right()) instanceof com.kniazkov.cpg.tree.StringLiteral));
        contracts.add(new PassContract("fold-integer-constants", needsOperandTypes ? List.of(expressionTypes) : List.of(),
            List.of(constants), new IntegerConstantPass()));
        final var flow = new ScopedResult(CONTROL_FLOW, graph.root());
        // CFG alone does not require call selection; only consume it when independently requested.
        final boolean contextualDefaults = resolveCalls && writtenDefaults;
        contracts.add(new PassContract("build-straight-line-cfg", contextualDefaults ? List.of(calls) : List.of(),
            List.of(flow), new StraightLineCfgPass(contextualDefaults)));
        final var data = new ScopedResult(DATA_FLOW, graph.root());
        contracts.add(new PassContract("materialize-data-flow", List.of(flow, calls), List.of(data),
            new ComputedDataFlowPass()));
        return new Catalog(contracts, Map.ofEntries(
            Map.entry(AnalysisResult.DIAGNOSTICS, List.of(output)), Map.entry(AnalysisResult.SCOPES, List.of(scopes)),
            Map.entry(AnalysisResult.DECLARATIONS, List.of(declarations)), Map.entry(AnalysisResult.DECLARATION_ENTITIES, List.of(entities)),
            Map.entry(AnalysisResult.REFERS_TO, List.of(references)), Map.entry(AnalysisResult.DEFAULT_ARGUMENTS, List.of(defaults)), Map.entry(AnalysisResult.HAS_TYPE, List.of(conversions)),
            Map.entry(AnalysisResult.CALL_LOOKUP, List.of(callLookup)), Map.entry(AnalysisResult.CALLS, List.of(calls)),
            Map.entry(AnalysisResult.CONSTANTS, List.of(constants)), Map.entry(AnalysisResult.CFG, List.of(flow)),
            Map.entry(AnalysisResult.DFG, List.of(data))));
    }

    /** Products are bound to nodes of the current graph, never shared between parse runs. */
    record Catalog(List<PassContract> contracts, Map<AnalysisResult, List<ScopedResult>> outputs) {
    }
}
