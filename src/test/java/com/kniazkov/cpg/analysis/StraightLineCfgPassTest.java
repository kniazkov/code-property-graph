/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Constructor;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.FunctionEntry;
import com.kniazkov.cpg.tree.FunctionExit;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.MemberCall;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.UnorderedEvaluation;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(10)
class StraightLineCfgPassTest {

    @Test
    void preparedReturnEvaluatesAllOperandsWithoutInventingTheirOrderOrContinuing() throws Exception {
        final var lhs = new IntegerLiteral(null, 1);
        final var rhs = new IntegerLiteral(null, 2);
        final var sum = new Addition(null, lhs, rhs);
        final var returned = new Return(null, sum);
        final var unreachable = new IntegerLiteral(null, 3);
        final var f = new Function(null, "f", "int",
            new Block(null, List.of(returned, new ExpressionStatement(null, unreachable))));
        final var root = new TranslationUnit(null, List.of(f));
        final var input = Graph.builder().setRoot(root).create();
        try (var workers = Executors.newSingleThreadExecutor()) {
            final var graph = GraphPassGroup.run(input, List.of(new StraightLineCfgPass()), workers);
            final var entry = assertInstanceOf(FunctionEntry.class, only(graph, f, Relation.HAS_ENTRY));
            final var exit = assertInstanceOf(FunctionExit.class, only(graph, f, Relation.HAS_EXIT));
            final var group = assertInstanceOf(UnorderedEvaluation.class, only(graph, entry, Relation.CFG_NEXT));
            assertEquals(Set.of(lhs, rhs), targets(graph, group, Relation.CFG_EVALUATES));
            assertTrue(targets(graph, lhs, Relation.CFG_NEXT).isEmpty());
            assertTrue(targets(graph, rhs, Relation.CFG_NEXT).isEmpty());
            assertSame(sum, only(graph, group, Relation.CFG_NEXT));
            assertSame(returned, only(graph, sum, Relation.CFG_NEXT));
            assertSame(exit, only(graph, returned, Relation.CFG_NEXT));
            assertTrue(targets(graph, exit, Relation.CFG_NEXT).isEmpty());
            assertTrue(graph.incoming(unreachable, Relation.CFG_NEXT).isEmpty());
            assertSame(root, graph.root());
            assertEquals(input.treeNodes(), graph.treeNodes());
        }
    }

    @Test
    void publicParserAndJsonSeparateCallableBoundariesAndDoNotEnterCallee() throws Exception {
        final String code = """
            class Counter {
                int value, extra;
            public:
                Counter() : extra(2), value(1) {}
                int get() const { return value; }
            };
            int prototype();
            void empty() {}
            int invalidFallthrough() {}
            int main() { Counter c; return c.get(); }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(code);
            final var restored = GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(original));
            for (final var graph : List.of(original, restored)) {
                final var unit = (TranslationUnit) graph.root();
                final var clazz = unit.classes().getFirst();
                final var ctor = clazz.members().stream().filter(Constructor.class::isInstance)
                    .map(Constructor.class::cast).findFirst().orElseThrow();
                final var get = assertInstanceOf(Function.class, clazz.members().getLast());
                final var entry = only(graph, ctor, Relation.HAS_ENTRY);
                final var extra = ctor.initializers().getFirst();
                final var value = ctor.initializers().getLast();
                assertSame(value.arguments().getFirst(), only(graph, entry, Relation.CFG_NEXT));
                assertSame(value, only(graph, value.arguments().getFirst(), Relation.CFG_NEXT));
                assertSame(extra.arguments().getFirst(), only(graph, value, Relation.CFG_NEXT));
                assertSame(extra, only(graph, extra.arguments().getFirst(), Relation.CFG_NEXT));
                assertSame(only(graph, ctor, Relation.HAS_EXIT), only(graph, extra, Relation.CFG_NEXT));
                assertTrue(targets(graph, unit.functions().getFirst(), Relation.HAS_ENTRY).isEmpty());
                assertTrue(targets(graph, unit.functions().getFirst(), Relation.HAS_EXIT).isEmpty());
                final var empty = unit.functions().get(1);
                assertSame(only(graph, empty, Relation.HAS_EXIT),
                    only(graph, only(graph, empty, Relation.HAS_ENTRY), Relation.CFG_NEXT));
                assertTrue(targets(graph, only(graph, unit.functions().get(2), Relation.HAS_ENTRY),
                    Relation.CFG_NEXT).isEmpty());
                final var main = unit.functions().getLast();
                final var returned = assertInstanceOf(Return.class, main.body().statements().getLast());
                final var call = assertInstanceOf(MemberCall.class, returned.expression().orElseThrow());
                assertSame(get, only(graph, call, Relation.CALLS));
                assertSame(call, only(graph, call.receiver(), Relation.CFG_NEXT));
                assertSame(returned, only(graph, call, Relation.CFG_NEXT));
                assertSame(only(graph, main, Relation.HAS_EXIT), only(graph, returned, Relation.CFG_NEXT));
                assertFalse(graph.treeNodes().contains(only(graph, get, Relation.HAS_ENTRY)));
                assertFalse(graph.treeNodes().contains(only(graph, main, Relation.HAS_EXIT)));
                assertEquals(5, graph.nodes().stream().filter(FunctionEntry.class::isInstance).count());
                assertEquals(5, graph.nodes().stream().filter(FunctionExit.class::isInstance).count());
            }
        }
    }

    @Test
    void selectiveCfgStopsAtUnsupportedControlAndSyntaxOnlyCreatesNoBoundaries() {
        final String code = "int main() { if (1) return 1; return 2; }";
        try (var selected = new Parser(ParserConfiguration.builder(Language.CPP03)
                .analysis(AnalysisResult.CFG).build());
             var syntax = new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build())) {
            final var graph = selected.parse(code);
            final var main = ((TranslationUnit) graph.root()).functions().getFirst();
            assertTrue(targets(graph, only(graph, main, Relation.HAS_ENTRY), Relation.CFG_NEXT).isEmpty());
            assertTrue(graph.incoming(only(graph, main, Relation.HAS_EXIT), Relation.CFG_NEXT).isEmpty());
            assertTrue(syntax.parse(code).nodes().stream().noneMatch(FunctionEntry.class::isInstance));
        }
    }

    private static Node only(final Graph graph, final Node source, final Relation relation) {
        final var targets = targets(graph, source, relation);
        assertEquals(1, targets.size());
        return targets.iterator().next();
    }

    private static Set<Node> targets(final Graph graph, final Node source, final Relation relation) {
        return graph.edges(source).stream().filter(edge -> edge.relation() == relation)
            .map(edge -> edge.node()).collect(Collectors.toSet());
    }
}
