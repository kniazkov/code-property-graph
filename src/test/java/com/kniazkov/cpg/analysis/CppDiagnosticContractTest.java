/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.DiagnosticLevel;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.parser.SourceProvider;
import com.kniazkov.cpg.parser.TranslationUnitOptions;
import com.kniazkov.cpg.tree.Call;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Dereference;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.Diagnostic.Phase;
import com.kniazkov.cpg.tree.Diagnostic.Severity;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Position;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import com.kniazkov.cpg.tree.cpp.AmbiguousStatement;
import com.kniazkov.cpg.tree.cpp.DirectiveOccurrence;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;

class CppDiagnosticContractTest {

    private static final Path FIXTURE = Path.of("src/test/resources/fixtures/cpp/03/contracts/DiagnosticDereference.cpp");
    private static final String INVALID = DiagnosticCodes.INVALID_DEREFERENCE;
    private static final String ALLOWED = "preprocessing.includeMissingAllowed";

    @Test
    void publicParserExistingAndSelectiveModesPreserveSyntaxAndOneSemanticReport() throws Exception {
        final var input = new StringSource("DiagnosticDereference.cpp", Files.readString(FIXTURE));
        final var full = ParserConfiguration.builder(Language.CPP03).build();
        final var types = ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.HAS_TYPE).build();
        final var diagnostics = ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.DIAGNOSTICS).build();
        final var syntax = ParserConfiguration.builder(Language.CPP03).syntaxOnly().build();
        final var supported = Set.of(AnalysisResult.HAS_TYPE, AnalysisResult.DIAGNOSTICS, AnalysisResult.CFG);
        assertEquals(supported, full.analysisResults(supported));
        assertEquals(Set.of(AnalysisResult.HAS_TYPE), types.analysisResults(supported));
        assertEquals(Set.of(AnalysisResult.DIAGNOSTICS), diagnostics.analysisResults(supported));
        assertTrue(syntax.analysisResults(supported).isEmpty());
        for (final var config : List.of(full, types, diagnostics, syntax)) {
            try (var parser = new Parser(config)) {
                final var result = parser.parse(input);
                for (final var graph : List.of(result, roundTrip(result))) {
                    final var dereference = dereference(graph, "f");
                    final var operand = assertInstanceOf(IntegerLiteral.class, dereference.operand());
                    assertEquals(42, operand.value());
                    assertRange(dereference, "DiagnosticDereference.cpp", 1, 18, 17, 21, 20);
                    assertRange(operand, "DiagnosticDereference.cpp", 1, 19, 18, 21, 20);
                    assertSame(dereference, graph.parent(operand).orElseThrow());
                    assertTrue(targets(graph, dereference, Relation.HAS_TYPE).isEmpty());
                    if (config == full || config == types) {
                        assertEquals(ComputedType.Kind.INT, kind(graph, operand));
                        final var report = assertInvalid(graph, dereference, "INT");
                        assertSame(report, DiagnosticCollector.collect(graph).getFirst());
                        assertEquals("Cannot dereference an operand of type INT",
                            DiagnosticMessages.forLocale(Locale.ENGLISH).format(report));
                        assertEquals("Нельзя разыменовать операнд типа INT",
                            DiagnosticMessages.forLocale(Locale.forLanguageTag("ru-RU")).format(report));
                        assertEquals(List.of("INT"), report.parameters());
                        assertEquals(INVALID, report.code());
                    } else {
                        assertTrue(targets(graph, operand, Relation.HAS_TYPE).isEmpty());
                        assertTrue(targets(graph, dereference, Relation.HAS_DIAGNOSTIC).isEmpty());
                        assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                    }
                    if (config != full) {
                        assertTrue(graph.nodes().stream().flatMap(node -> graph.edges(node).stream())
                            .noneMatch(edge -> edge.relation().name().startsWith("CFG_")));
                    }
                }
            }
        }
    }

    @Test
    void dereferencingKnownPointerAndMissingHeaderTypeAreNotSemanticErrors() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(new StringSource("valid.cpp", "int f(int *p) { return *p; }"));
            for (final var snapshot : List.of(graph, roundTrip(graph))) {
                final var dereference = dereference(snapshot, "f");
                final var pointer = assertInstanceOf(Variable.class, dereference.operand());
                assertEquals("p", pointer.name());
                assertEquals(ComputedType.Kind.POINTER, kind(snapshot, pointer));
                assertEquals(ComputedType.Kind.INT, kind(snapshot, dereference));
                assertSame(function(snapshot, "f").parameters().getFirst(), only(snapshot, pointer, Relation.REFERS_TO));
                assertTrue(DiagnosticCollector.collect(snapshot).isEmpty());
            }
        }

        final var input = new StringSource("header.cpp", """
            #include <sdk/p.h>
            int f() { return *ptr(); }
            int tail() { return 7; }
            """);
        final var options = new TranslationUnitOptions(Path.of(""), List.of(Path.of("inc")), List.of(), Map.of(), 256,
            Set.of("sdk/p.h"));
        for (final String specification : List.of("", "int *ptr();", "int ptr();")) {
            final var provider = SourceProvider.inMemory(specification.isEmpty() ? Map.of()
                : Map.of("inc/sdk/p.h", specification));
            try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).sourceProvider(provider).build())) {
                final var current = parser.parse(input, options);
                for (final var graph : List.of(current, roundTrip(current))) {
                    final var dereference = dereference(graph, "f");
                    final var call = assertInstanceOf(Call.class, dereference.operand());
                    final var reports = DiagnosticCollector.collect(graph);
                    assertEquals(7, assertInstanceOf(IntegerLiteral.class, returned(graph, "tail")).value());
                    assertEquals(ComputedType.Kind.INT, kind(graph, returned(graph, "tail")));
                    final var include = assertInstanceOf(DirectiveOccurrence.class,
                        only(graph, graph.root(), Relation.HAS_DIRECTIVE));
                    if (specification.isEmpty()) {
                        assertEquals(DirectiveOccurrence.Outcome.INCLUDE_MISSING_ALLOWED, include.outcome());
                        assertEquals(List.of(ALLOWED), reports.stream().map(Diagnostic::code).toList());
                        assertEquals(Severity.INFO, reports.getFirst().severity());
                        assertEquals(List.of("sdk/p.h"), reports.getFirst().parameters());
                        assertTrue(targets(graph, call, Relation.CALLS).isEmpty());
                        assertTrue(targets(graph, call, Relation.HAS_TYPE).isEmpty());
                        assertTrue(targets(graph, dereference, Relation.HAS_TYPE).isEmpty());
                        assertTrue(targets(graph, dereference, Relation.HAS_DIAGNOSTIC).isEmpty());
                    } else {
                        assertEquals(DirectiveOccurrence.Outcome.INCLUDE_RESOLVED, include.outcome());
                        assertEquals("ptr", assertInstanceOf(com.kniazkov.cpg.tree.Function.class,
                            only(graph, call, Relation.CALLS)).name());
                        if (specification.contains("*")) {
                            assertEquals(ComputedType.Kind.POINTER, kind(graph, call));
                            assertEquals(ComputedType.Kind.INT, kind(graph, dereference));
                            assertTrue(reports.isEmpty());
                        } else {
                            assertEquals(ComputedType.Kind.INT, kind(graph, call));
                            assertTrue(targets(graph, dereference, Relation.HAS_TYPE).isEmpty());
                            assertInvalid(graph, dereference, "INT");
                        }
                    }
                }
            }
        }
    }

    @Test
    void publicationThresholdDoesNotChangeAnalysisAndPresentationCanFilterTheSameSnapshot() throws Exception {
        final var input = new StringSource("threshold.cpp", """
            #include <vector>
            int f() { return *42; }
            int tail() { return 7; }
            """);
        for (final var level : DiagnosticLevel.values()) {
            try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).diagnosticLevel(level).build())) {
                final var result = parser.parse(input);
                for (final var graph : List.of(result, roundTrip(result))) {
                    final var invalid = dereference(graph, "f");
                    assertEquals(ComputedType.Kind.INT, kind(graph, invalid.operand()));
                    assertEquals(ComputedType.Kind.INT, kind(graph, returned(graph, "tail")));
                    final var expected = switch (level) {
                        case OFF -> List.<String>of();
                        case ERROR, WARNING -> List.of(INVALID);
                        case INFO -> List.of(ALLOWED, INVALID);
                    };
                    assertEquals(expected, DiagnosticCollector.collect(graph).stream().map(Diagnostic::code).toList());
                }
            }
        }
        // A prepared graph can contain a warning from a future pass. Filter presentation,
        // not stored diagnostics, and do not rerun any semantic stage.
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(input);
            final var tail = returned(graph, "tail");
            final var warning = new Diagnostic(tail.fragment().orElseThrow(), Phase.SEMANTIC, Severity.WARNING,
                "test.warning", List.of("tail"));
            final var snapshot = roundTrip(graph.edit().addEdge(tail, warning, Relation.HAS_DIAGNOSTIC).create());
            final var jsonBefore = GraphSerializer.serialize(snapshot);
            assertEquals(List.of(ALLOWED, INVALID, "test.warning"), codes(snapshot, DiagnosticLevel.INFO));
            assertEquals(List.of(INVALID, "test.warning"), codes(snapshot, DiagnosticLevel.WARNING));
            assertEquals(List.of(INVALID), codes(snapshot, DiagnosticLevel.ERROR));
            assertEquals(List.of(), codes(snapshot, DiagnosticLevel.OFF));
            final var findings = DiagnosticCollector.findings(snapshot, DiagnosticLevel.ERROR);
            assertEquals(1, findings.size());
            assertEquals(List.of(dereference(snapshot, "f")), findings.getFirst().anchors());
            assertSame(findings.getFirst().diagnostic(), DiagnosticCollector.collect(snapshot, DiagnosticLevel.ERROR).getFirst());
            assertThrows(UnsupportedOperationException.class, () -> findings.clear());
            assertEquals(jsonBefore, GraphSerializer.serialize(snapshot));
        }
    }

    @Test
    void mandatoryPhysicalFailureAndRecoveredSyntaxRemainInRawGraphAtOff() throws Exception {
        final var input = new StringSource("bad.cpp", "#include \"absent.h\"\nint f() { return *42; }\nint broken() { return +; }\n");
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).diagnosticLevel(DiagnosticLevel.OFF).build())) {
            final var graph = roundTrip(parser.parse(input));
            final var raw = DiagnosticCollector.collect(graph);
            assertTrue(raw.stream().anyMatch(report -> report.code().equals("preprocessing.includeNotFound")));
            assertTrue(raw.stream().anyMatch(report -> report.phase() == Phase.SYNTAX));
            assertTrue(raw.stream().noneMatch(report -> report.phase() == Phase.SEMANTIC));
            assertTrue(DiagnosticCollector.collect(graph, DiagnosticLevel.OFF).isEmpty());
            assertEquals(raw.size(), DiagnosticCollector.collect(graph, DiagnosticLevel.ERROR).size());
        }
    }

    @Test
    void recheckingOneBadOperandDoesNotAppendDuplicatesOrCascade() throws Exception {
        try (var parser = new Parser(Language.CPP03); var workers = Executors.newSingleThreadExecutor()) {
            final var graph = parser.parse(new StringSource("cascade.cpp", "int f() { return **42; }\nint tail() { return 7; }\n"));
            final var outer = dereference(graph, "f");
            final var inner = assertInstanceOf(Dereference.class, outer.operand());
            assertTrue(targets(graph, outer, Relation.HAS_DIAGNOSTIC).isEmpty());
            assertInvalid(graph, inner, "INT");
            final var rechecked = GraphPassGroup.run(roundTrip(graph), List.of(new ExpressionTypePass()), workers);
            final var next = dereference(rechecked, "f");
            final var bad = assertInstanceOf(Dereference.class, next.operand());
            assertTrue(targets(rechecked, next, Relation.HAS_DIAGNOSTIC).isEmpty());
            assertInvalid(rechecked, bad, "INT");
            assertEquals(7, assertInstanceOf(IntegerLiteral.class, returned(rechecked, "tail")).value());
            assertEquals(ComputedType.Kind.INT, kind(rechecked, returned(rechecked, "tail")));
            final var report = assertInstanceOf(Diagnostic.class, only(rechecked, bad, Relation.HAS_DIAGNOSTIC));
            // Equal reports from independently prepared passes are merged by the collector.
            final var duplicate = new Diagnostic(report.fragment().orElseThrow(), report.phase(), report.severity(),
                report.code(), report.parameters());
            final var aggregated = roundTrip(rechecked.edit().addEdge(bad, duplicate, Relation.HAS_DIAGNOSTIC).create());
            assertEquals(1, DiagnosticCollector.findings(aggregated).size());
            assertEquals(List.of(assertInstanceOf(Dereference.class, dereference(aggregated, "f").operand())),
                DiagnosticCollector.findings(aggregated).getFirst().anchors());
        }
    }

    @Test
    void unresolvedAndDiscardedAlternativesAreNotPublishedAsCommittedErrors() throws Exception {
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build());
             var workers = Executors.newSingleThreadExecutor()) {
            final var graph = parser.parse("void f() { typedef int T; T * x; }");
            final var choice = assertInstanceOf(AmbiguousStatement.class, function(graph, "f").body().statements().getLast());
            final var alternative = choice.expression();
            final var fake = new Diagnostic(alternative.fragment().orElseThrow(), Phase.SEMANTIC, Severity.ERROR,
                INVALID, List.of("INT"));
            final var pending = graph.edit().addEdge(alternative, fake, Relation.HAS_DIAGNOSTIC).create();
            assertTrue(DiagnosticCollector.collect(pending).isEmpty());
            assertTrue(DiagnosticCollector.collect(roundTrip(pending)).isEmpty());
            final var committed = CppAlternativeResolver.resolve(pending);
            assertFalse(committed.nodes().contains(alternative));
            assertFalse(committed.nodes().contains(fake));
            final var checked = GraphPassGroup.run(committed, List.of(new ExpressionTypePass()), workers);
            assertTrue(DiagnosticCollector.collect(checked).isEmpty());
        }
    }

    private static List<String> codes(final Graph graph, final DiagnosticLevel level) {
        return DiagnosticCollector.collect(graph, level).stream().map(Diagnostic::code).toList();
    }

    private static Diagnostic assertInvalid(final Graph graph, final Dereference expression, final String argument) {
        final var report = assertInstanceOf(Diagnostic.class, only(graph, expression, Relation.HAS_DIAGNOSTIC));
        assertEquals(Phase.SEMANTIC, report.phase());
        assertEquals(Severity.ERROR, report.severity());
        assertEquals(INVALID, report.code());
        assertEquals(List.of(argument), report.parameters());
        assertEquals(expression.fragment().orElseThrow().begin(), report.fragment().orElseThrow().begin());
        assertEquals(expression.fragment().orElseThrow().end(), report.fragment().orElseThrow().end());
        assertEquals(expression.fragment().orElseThrow().source().name(), report.fragment().orElseThrow().source().name());
        assertEquals(List.of(report), DiagnosticCollector.collect(graph));
        assertEquals(List.of(expression), DiagnosticCollector.findings(graph).getFirst().anchors());
        return report;
    }

    private static void assertRange(final Node node, final String file, final int line, final int column,
                                    final int start, final int endColumn, final int end) {
        final var fragment = node.fragment().orElseThrow();
        assertEquals(file, fragment.source().name());
        assertEquals(new Position(line, column, start), fragment.begin());
        assertEquals(new Position(line, endColumn, end), fragment.end());
    }

    private static com.kniazkov.cpg.tree.Function function(final Graph graph, final String name) {
        return assertInstanceOf(TranslationUnit.class, graph.root()).functions().stream()
            .filter(function -> function.name().equals(name)).findFirst().orElseThrow();
    }

    private static Node returned(final Graph graph, final String name) {
        return assertInstanceOf(Return.class, function(graph, name).body().statements().getLast())
            .expression().orElseThrow();
    }

    private static Dereference dereference(final Graph graph, final String name) {
        return assertInstanceOf(Dereference.class, returned(graph, name));
    }

    private static ComputedType.Kind kind(final Graph graph, final Node node) {
        return assertInstanceOf(ComputedType.class, only(graph, node, Relation.HAS_TYPE)).kind();
    }

    private static List<Node> targets(final Graph graph, final Node node, final Relation relation) {
        return graph.edges(node).stream().filter(edge -> edge.relation() == relation).map(edge -> edge.node()).toList();
    }

    private static Node only(final Graph graph, final Node node, final Relation relation) {
        final var hits = targets(graph, node, relation);
        assertEquals(1, hits.size());
        return hits.getFirst();
    }

    private static Graph roundTrip(final Graph graph) throws Exception {
        return GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph));
    }
}
