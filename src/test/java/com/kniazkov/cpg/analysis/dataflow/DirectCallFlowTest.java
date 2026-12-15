/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis.dataflow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.analysis.GraphPassGroup;
import com.kniazkov.cpg.analysis.StraightLineCfgPass;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Call;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Parameter;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;

class DirectCallFlowTest {

    @Test
    void preparedGraphInstantiatesTheSameReturnSeparatelyAtEachCallSite() throws Exception {
        final var formal = new Parameter(null, "int", "int", "n");
        final var use = new Variable(null, "n");
        final var returned = new Return(null, use);
        final var id = new Function(null, "id", "int", List.of(formal), false, new Block(null, List.of(returned)));
        final var x = new IntegerLiteral(null, 4);
        final var y = new IntegerLiteral(null, 7);
        final var first = new NamedCall(null, "id", List.of(x));
        final var second = new NamedCall(null, "id", List.of(y));
        final var caller = new Function(null, "f", "int", new Block(null,
            List.of(new ExpressionStatement(null, first), new Return(null, second))));
        final var graph = Graph.builder().setRoot(new TranslationUnit(null, List.of(id, caller)))
            .addEdge(use, formal, Relation.REFERS_TO).addEdge(first, id, Relation.CALLS)
            .addEdge(second, id, Relation.CALLS).create();
        try (var workers = Executors.newSingleThreadExecutor()) {
            final var prepared = GraphPassGroup.run(graph, List.of(new StraightLineCfgPass()), workers);
            final var a = DirectCallFlow.forCall(prepared, caller, first).orElseThrow();
            final var b = DirectCallFlow.forCall(prepared, caller, second).orElseThrow();
            assertSame(id, a.target());
            assertEquals(Set.of(x), a.returns().get(returned));
            assertEquals(Set.of(y), b.returns().get(returned));
            assertEquals(List.of(Set.of(x)), a.arguments());
            assertEquals(List.of(Set.of(y)), b.arguments());
            assertFalse(a.resultSources().contains(y));
            assertTrue(DirectCallFlow.forCall(prepared, id, first).isEmpty());
        }
    }

    @Test
    void positionalSubstitutionSeparatesLocalsAndComposesNestedCalls() {
        final String source = """
            int id(int v) { return v; }
            int pick(int a, int b) { return a; }
            int f() {
                int x = 4;
                int y = 7;
                pick(x, y);
                return pick(id(y), x);
            }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            final var f = ((TranslationUnit) graph.root()).functions().getLast();
            final var stmts = f.body().statements();
            final var x = ((Declaration) stmts.get(0)).declarators().getFirst().initializer().orElseThrow();
            final var y = ((Declaration) stmts.get(1)).declarators().getFirst().initializer().orElseThrow();
            final var first = (Call) ((ExpressionStatement) stmts.get(2)).expression().orElseThrow();
            final var second = (Call) ((Return) stmts.getLast()).expression().orElseThrow();
            final var a = DirectCallFlow.forCall(graph, f, first).orElseThrow();
            final var b = DirectCallFlow.forCall(graph, f, second).orElseThrow();
            assertEquals(List.of(Set.of(x), Set.of(y)), a.arguments());
            assertEquals(Set.of(x), a.resultSources());
            assertEquals(List.of(Set.of(y), Set.of(x)), b.arguments());
            assertEquals(Set.of(y), b.resultSources());
        }
    }

    @Test
    void mergesOnlyReachableValueReturnsAndLeavesAnUnknownCallOpaque() {
        final String source = """
            int pick(int a, int b) { if (a) return b; return a; return 100; }
            int f() {
                unknown(9);
                return pick(1, 2);
            }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            final var functions = ((TranslationUnit) graph.root()).functions();
            final var f = functions.getLast();
            final var unknown = (Call) ((ExpressionStatement) f.body().statements().getFirst())
                .expression().orElseThrow();
            final var valid = (Call) ((Return) f.body().statements().getLast()).expression().orElseThrow();
            final var result = DirectCallFlow.forCall(graph, f, valid).orElseThrow();
            assertTrue(DirectCallFlow.forCall(graph, f, unknown).isEmpty());
            assertSame(functions.getFirst(), result.target());
            assertEquals(2, result.returns().size());
            assertEquals(Set.copyOf(valid.arguments()), result.resultSources());
            assertFalse(result.returns().containsKey(result.target().body().statements().getLast()));
        }
    }

    @Test
    void recursiveEdgeRemainsOpaqueAndDoesNotContaminateAResolvedSibling() {
        final String source = """
            int id(int x) { return x; }
            int r(int x) { return r(x); }
            int f() { return r(3) + id(7); }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            final var f = ((TranslationUnit) graph.root()).functions().getLast();
            final var returned = (Return) f.body().statements().getFirst();
            final var add = (Addition) returned.expression().orElseThrow();
            final var recursive = DirectCallFlow.forCall(graph, f, (Call) add.left()).orElseThrow();
            final var sibling = DirectCallFlow.forCall(graph, f, (Call) add.right()).orElseThrow();
            final var inner = ((Return) recursive.target().body().statements().getFirst()).expression().orElseThrow();
            assertEquals(Set.of(inner), recursive.resultSources());
            assertEquals(Set.copyOf(((Call) add.right()).arguments()), sibling.resultSources());
        }
    }
}
