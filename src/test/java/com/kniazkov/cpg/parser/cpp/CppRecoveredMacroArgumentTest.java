/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.ErrorExpression;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.RecoveredPostIncrement;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.TypeFactory;
import com.kniazkov.cpg.tree.Variable;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppRecoveredMacroArgumentTest {
    @Test
    void keepsExactOrderAndLookupButNoExecutionAfterJson() throws Exception {
        final String source = """
            int LOAD(int, int);
            #define LOAD(x) ((x) + 1)
            int malformed(int a) { return LOAD(a,+); }
            int unknown(int b) { return LOAD(missing,b); }
            int bumped(int a, int b) { return LOAD(a++,b); }
            int good(int a) { return LOAD(a); }
            int tail() { return 9; }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            final var restored = GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(original));
            for (final var graph : List.of(original, restored)) {
                final var functions = ((TranslationUnit) graph.root()).functions();
                assertEquals(List.of("LOAD", "malformed", "unknown", "bumped", "good", "tail"),
                    functions.stream().map(Function::name).toList());
                final var malformed = error(functions.get(1));
                assertEquals("LOAD(a,+)", text(source, malformed));
                final var lone = malformed.children("recoveredArgument").getFirst();
                assertEquals(List.of("a"), malformed.children("recoveredArgument").stream().map(n -> text(source, n)).toList());
                assertEquals(source.indexOf("LOAD(a,+)") + "LOAD(".length(), lone.fragment().orElseThrow().begin().offset());
                final var unknown = error(functions.get(2)).children("recoveredArgument");
                assertEquals(List.of("missing", "b"), unknown.stream().map(n -> text(source, n)).toList());
                assertTrue(graph.edges(unknown.getFirst()).stream().noneMatch(e -> e.relation() == Relation.REFERS_TO));
                final Node damaged = error(functions.get(3));
                final var args = damaged.children("recoveredArgument");
                assertEquals(List.of("a++", "b"), args.stream().map(n -> text(source, n)).toList());
                final var inc = assertInstanceOf(RecoveredPostIncrement.class, args.getFirst());
                final var use = assertInstanceOf(Variable.class, inc.operand());
                assertEquals("a", text(source, use));
                assertEquals(source.indexOf("a++") - source.lastIndexOf((char) 10, source.indexOf("a++")),
                    use.fragment().orElseThrow().begin().column());
                assertEquals(functions.get(3).parameters().getFirst(),
                    CppFunctionMacroExpansionStatementTest.only(graph, use, Relation.REFERS_TO));
                assertTrue(List.of(inc, use).stream().allMatch(node -> graph.edges(node).stream().noneMatch(e ->
                    e.relation().isDataFlow() || e.relation() == Relation.CFG_NEXT)));
                assertTrue(graph.nodes().stream().noneMatch(node -> graph.edges(node).stream().anyMatch(e ->
                    e.relation() == Relation.CALLS && e.node() == functions.getFirst())));
                assertTrue(((com.kniazkov.cpg.tree.Return) functions.get(4).body().statements().getFirst()).expression().orElseThrow()
                    instanceof com.kniazkov.cpg.tree.Grouping);
                final var diagnostics = DiagnosticCollector.collect(graph);
                assertEquals(3, diagnostics.size());
                assertTrue(diagnostics.stream().allMatch(d -> d.phase() == Diagnostic.Phase.PREPROCESSING
                    && d.severity() == Diagnostic.Severity.ERROR && d.parameters().equals(List.of("LOAD", "1", "2"))));

                final var factory = TypeFactory.instance().byName(ErrorExpression.TYPE.name()).orElseThrow().builder();
                factory.setFragment(damaged.fragment().orElseThrow());
                assertTrue(factory.setProperty(Properties.ERROR_CODE, "preprocessing.macroArgumentCount"));
                assertTrue(factory.setChildren("recoveredArgument", args));
                final Node rebuilt = factory.create();
                assertEquals(damaged.fragment(), rebuilt.fragment());
                assertEquals(args, rebuilt.children("recoveredArgument"));
            }
        }
    }

    @Test
    void oldJsonWithoutAChildrenFieldStillLoads() throws Exception {
        final String old = """
            {"root":{"id":0,"type":"errorExpression","properties":{"errorCode":"syntax.legacy"}}}
            """;
        final Node node = GraphDeserializer.deserializeOrThrow(old).root();
        assertInstanceOf(ErrorExpression.class, node);
        assertEquals(List.of(), node.children("recoveredArgument"));
    }

    @Test
    void normalPostIncrementIsNotEnabled() {
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse("int f(int a) { return a++; }");
            assertTrue(graph.treeNodes().stream().noneMatch(RecoveredPostIncrement.class::isInstance));
            assertTrue(!DiagnosticCollector.collect(graph).isEmpty());
        }
    }

    private static ErrorExpression error(final Function function) {
        return assertInstanceOf(ErrorExpression.class, ((com.kniazkov.cpg.tree.Return)
            function.body().statements().getFirst()).expression().orElseThrow());
    }

    private static String text(final String source, final Node node) {
        return CppMacroArgumentCountStatementTest.text(source, node);
    }
}
