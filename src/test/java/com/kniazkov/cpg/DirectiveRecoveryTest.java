/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.PresumedLocations;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.parser.SourceProvider;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.ErrorExpression;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Variable;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.DirectiveOccurrence;
import com.kniazkov.cpg.tree.cpp.MacroOrigin;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DirectiveRecoveryTest {
    static final String SOURCE_NAME = "src/kernel.cpp";
    static final String SOURCE = """
        #define MSG 7
        #line 40 "device.dsl"
        #if 0
        #error hidden
        #endif
        #error MSG
        int twice(int x) { return x + x; }
        int run() { return twice(__LINE__); }
        """;

    @Test
    void publicParserPreservesThePartialGraphAndItsExactOriginsThroughJson() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            for (final var severity : List.of(Diagnostic.Severity.ERROR, Diagnostic.Severity.WARNING)) {
                final String text = severity == Diagnostic.Severity.ERROR ? SOURCE : SOURCE.replace("#error MSG", "#warning MSG");
                final var graph = parser.parse(new StringSource(SOURCE_NAME, text));
                assertControlGraph(graph, severity);
                assertControlGraph(roundTrip(graph), severity);
            }
        }
    }

    @Test
    void malformedDirectiveAndUnclosedInvocationRecoverBeforeFollowingMacroDefinition() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final var malformed = parser.parse(new StringSource("main.cpp", """
                #line BAD
                #define NEXT 9
                int tail() { return NEXT; }
                """));
            for (final var graph : List.of(malformed, roundTrip(malformed))) {
                assertEquals(List.of("preprocessing.invalidLineNumber"), codes(graph));
                assertNext(graph, 2);
            }
            final var unclosed = parser.parse(new StringSource("main.cpp", """
                #define LOAD(x) x
                int interrupted() { return LOAD(2; }
                #define NEXT 9
                int tail() { return NEXT; }
                """));
            for (final var graph : List.of(unclosed, roundTrip(unclosed))) {
                assertEquals(List.of("preprocessing.unterminatedMacroInvocation"), codes(graph));
                assertNext(graph, 3);
                assertInstanceOf(ErrorExpression.class, expression(function(graph, "interrupted")));
            }
            final var multiline = parser.parse(new StringSource("main.cpp", """
                #define LOAD(x) x
                int good() { return LOAD(
                    8); }
                #define NEXT 9
                int tail() { return NEXT; }
                """));
            assertTrue(codes(multiline).isEmpty());
            assertEquals(8, assertInstanceOf(IntegerLiteral.class, expression(function(multiline, "good"))).value());
            assertNext(roundTrip(multiline), 4);
        }
    }

    @Test
    void excessMacroArgumentsKeepTheirOwnNameLinksWithoutFakeCalls() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final var parsed = parser.parse(new StringSource("main.cpp", """
                int LOAD(int a, int b);
                #define LOAD(x) x
                int wrong(int a, int b) { return LOAD(a, b); }
                int tail() { return 9; }
                """));
            for (final var graph : List.of(parsed, roundTrip(parsed))) {
                final var wrong = function(graph, "wrong");
                final var error = assertInstanceOf(ErrorExpression.class, expression(wrong));
                final var arguments = error.children("recoveredArgument");
                assertEquals(List.of("a", "b"), arguments.stream().map(n -> assertInstanceOf(Variable.class, n).name()).toList());
                for (int i = 0; i < arguments.size(); i++) {
                    assertEquals(List.of(wrong.parameters().get(i)), targets(graph, arguments.get(i), Relation.REFERS_TO));
                    assertTrue(targets(graph, arguments.get(i), Relation.CALLS).isEmpty());
                }
                assertTrue(targets(graph, error, Relation.CALLS).isEmpty());
                assertTrue(graph.nodes().stream().noneMatch(n -> n instanceof NamedCall call && call.name().equals("LOAD")));
                assertEquals(List.of("preprocessing.macroArgumentCount"), codes(graph));
                assertEquals(List.of("LOAD", "1", "2"), DiagnosticCollector.collect(graph).getFirst().parameters());
                assertEquals(9, assertInstanceOf(IntegerLiteral.class, expression(function(graph, "tail"))).value());
            }
        }
    }

    @Test
    void extraEndifAndUnclosedHeaderGroupDoNotChangeTheParentsBranch() throws Exception {
        final var provider = SourceProvider.inMemory(Map.of(
            "src/extra.h", "#endif\nint extra();\n",
            "src/open.h", "#if 1\nint open();\n"));
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).sourceProvider(provider).build())) {
            final var parsed = parser.parse(new StringSource("src/main.cpp", """
                #if 1
                #include "extra.h"
                #include "open.h"
                int chosen();
                #else
                #error parent branch lost
                #endif
                #define NEXT 9
                int tail() { return NEXT; }
                """));
            for (final var graph : List.of(parsed, roundTrip(parsed))) {
                assertEquals(List.of("extra", "open", "chosen", "tail"), ((TranslationUnit) graph.root()).functions()
                    .stream().map(Function::name).toList());
                assertEquals(List.of("preprocessing.unexpectedConditional", "preprocessing.unclosedConditional"), codes(graph));
                assertEquals(List.of("src/extra.h", "src/open.h"), DiagnosticCollector.collect(graph).stream()
                    .map(d -> d.fragment().orElseThrow().source().name()).toList());
                final var findings = DiagnosticCollector.findings(graph);
                for (final var finding : findings) {
                    assertEquals(1, finding.anchors().size());
                    assertEquals(1, targets(graph, finding.anchors().getFirst(), Relation.FROM_INCLUDE).size());
                }
                assertNext(graph, 8);
            }
        }
    }

    static void assertControlGraph(final Graph graph, final Diagnostic.Severity severity) {
        final var unit = (TranslationUnit) graph.root();
        assertEquals(List.of("twice", "run"), unit.functions().stream().map(Function::name).toList());
        final var twice = function(graph, "twice");
        final var run = function(graph, "run");
        final var findings = DiagnosticCollector.findings(graph);
        assertEquals(1, findings.size());
        final var finding = findings.getFirst();
        final var diagnostic = finding.diagnostic();
        assertEquals(Diagnostic.Phase.PREPROCESSING, diagnostic.phase());
        assertEquals(severity, diagnostic.severity());
        assertEquals(List.of("MSG"), diagnostic.parameters());
        final var physical = diagnostic.fragment().orElseThrow();
        final var presumed = PresumedLocations.fragment(graph, diagnostic).orElseThrow();
        assertEquals(SOURCE_NAME, physical.source().name());
        assertEquals(6, physical.begin().line());
        assertEquals(1, physical.begin().column());
        assertEquals("device.dsl", presumed.source().name());
        assertEquals(43, presumed.begin().line());
        assertEquals(1, presumed.begin().column());
        assertEquals(1, finding.anchors().size());
        final var directive = assertInstanceOf(DirectiveOccurrence.class, finding.anchors().getFirst());
        assertEquals(severity == Diagnostic.Severity.ERROR ? "error" : "warning", directive.name());
        assertEquals(List.of(diagnostic), targets(graph, directive, Relation.HAS_DIAGNOSTIC));
        assertEquals(1, graph.incoming(diagnostic, Relation.HAS_DIAGNOSTIC).size());
        final var inactive = targets(graph, unit, Relation.HAS_INACTIVE_CODE);
        assertEquals(1, inactive.size());
        assertEquals(4, inactive.getFirst().fragment().orElseThrow().begin().line());
        final var call = assertInstanceOf(NamedCall.class, expression(run));
        assertEquals(List.of(twice), targets(graph, call, Relation.CALLS));
        final var refs = graph.nodes().stream().filter(n -> n instanceof Variable id && id.name().equals("x")).toList();
        assertEquals(2, refs.size());
        refs.forEach(id -> assertEquals(List.of(twice.parameters().getFirst()), targets(graph, id, Relation.REFERS_TO)));
        final var literal = assertInstanceOf(IntegerLiteral.class, call.arguments().getFirst());
        assertEquals(45, literal.value());
        assertEquals(8, literal.fragment().orElseThrow().begin().line());
        final var expansion = targets(graph, literal, Relation.HAS_MACRO_EXPANSION).getFirst();
        assertEquals("__LINE__", graph.property(expansion, Properties.NAME).orElseThrow());
        final var emitted = targets(graph, expansion, Relation.HAS_MACRO_TOKEN).getFirst();
        assertEquals("45", graph.property(emitted, Properties.NAME).orElseThrow());
        final var origin = targets(graph, emitted, Relation.MACRO_TOKEN_ORIGIN).getFirst();
        assertEquals("__LINE__", graph.property(origin, Properties.NAME).orElseThrow());
        assertEquals(SOURCE_NAME, origin.fragment().orElseThrow().source().name());
        assertEquals(8, origin.fragment().orElseThrow().begin().line());
        final var definition = targets(graph, expansion, Relation.HAS_MACRO_DEFINITION).getFirst();
        assertEquals("builtIn", graph.property(definition, MacroOrigin.MACRO_KIND).orElseThrow());
        assertTrue(definition.fragment().isEmpty());
    }

    private static void assertNext(final Graph graph, final int defineLine) {
        final var value = assertInstanceOf(IntegerLiteral.class, expression(function(graph, "tail")));
        assertEquals(9, value.value());
        final var definition = targets(graph, graph.root(), Relation.HAS_MACRO_DEFINITION).stream()
            .filter(n -> "NEXT".equals(graph.property(n, Properties.NAME).orElse(""))).toList();
        assertEquals(1, definition.size());
        assertEquals(defineLine, definition.getFirst().fragment().orElseThrow().begin().line());
        final var expansion = targets(graph, value, Relation.HAS_MACRO_EXPANSION).getFirst();
        assertEquals(List.of(definition.getFirst()), targets(graph, expansion, Relation.HAS_MACRO_DEFINITION));
    }

    private static Function function(final Graph graph, final String name) {
        return ((TranslationUnit) graph.root()).functions().stream().filter(f -> f.name().equals(name)).findFirst().orElseThrow();
    }

    private static Node expression(final Function function) {
        return assertInstanceOf(Return.class, function.body().statements().getFirst()).expression().orElseThrow();
    }

    private static List<Node> targets(final Graph graph, final Node node, final Relation relation) {
        return graph.edges(node).stream().filter(e -> e.relation() == relation).map(e -> e.node()).toList();
    }

    private static List<String> codes(final Graph graph) {
        return DiagnosticCollector.collect(graph).stream().map(Diagnostic::code).toList();
    }

    private static Graph roundTrip(final Graph graph) throws Exception {
        return GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph));
    }
}
