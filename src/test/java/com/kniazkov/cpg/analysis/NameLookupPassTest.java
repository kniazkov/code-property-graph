/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Constructor;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Scope;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(10)
class NameLookupPassTest {

    @Test
    void resolvesPreparedScopesAtTheExactPointOfShadowing() throws Exception {
        final var source = new StringSource("int x; { x; int x; x; }");
        final var outerX = new Declarator(source.fragment(4, 5), "x");
        final var innerX = new Declarator(source.fragment(16, 17), "x");
        final var before = new Variable(source.fragment(9, 10), "x");
        final var after = new Variable(source.fragment(19, 20), "x");
        final var outer = new Scope(null);
        final var inner = new Scope(null);
        final var local = new Block(null, List.of(new ExpressionStatement(null, before),
            new Declaration(null, "int", List.of(innerX)), new ExpressionStatement(null, after)));
        final var root = new Block(null, List.of(new Declaration(null, "int", List.of(outerX)), local));
        final var prepared = Graph.builder().setRoot(root)
            .addEdge(root, outer, Relation.HAS_SCOPE).addEdge(local, inner, Relation.HAS_SCOPE)
            .addEdge(inner, outer, Relation.PARENT_SCOPE)
            .addEdge(outer, outerX, Relation.DECLARES).addEdge(inner, innerX, Relation.DECLARES)
            .addProperty(outerX, Properties.DECLARATION_OFFSET, 5)
            .addProperty(innerX, Properties.DECLARATION_OFFSET, 17).create();
        try (var workers = Executors.newFixedThreadPool(2)) {
            final var result = GraphPassGroup.run(prepared, List.of(new NameLookupPass()), workers);
            final var repeated = GraphPassGroup.run(prepared, List.of(new NameLookupPass()), workers);
            assertSame(root, result.root());
            assertEquals(Optional.of(outerX), target(result, before));
            assertEquals(Optional.of(innerX), target(result, after));
            assertEquals(lookupPairs(result), lookupPairs(repeated));
            assertTrue(target(prepared, before).isEmpty());
        }
    }

    @Test
    void linksCounterFieldParameterAndLoopCounterThroughPublicParserAndJson() throws Exception {
        final String fixture;
        try (var stream = NameLookupPassTest.class.getResourceAsStream("/fixtures/cpp/03/Counter.cpp")) {
            fixture = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03)
            .analysis(AnalysisResult.REFERS_TO).build())) {
            final var original = parser.parse(fixture);
            final var restored = GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(original));
            for (final var graph : List.of(original, restored)) {
                final var unit = (TranslationUnit) graph.root();
                final var clazz = unit.classes().getFirst();
                final var field = ((Declaration) clazz.members().getFirst()).declarators().getFirst();
                final var ctor = clazz.members().stream().filter(Constructor.class::isInstance)
                    .map(Constructor.class::cast).findFirst().orElseThrow();
                final var add = clazz.members().stream().filter(Function.class::isInstance)
                    .map(Function.class::cast).findFirst().orElseThrow();
                final var n = add.parameters().getFirst();
                assertSame(field, target(graph, ctor.initializers().getFirst().identifier()).orElseThrow());
                assertEquals(2, variables(graph, "value").size());
                variables(graph, "value").forEach(use -> assertSame(field, target(graph, use).orElseThrow()));
                variables(graph, "n").forEach(use -> assertSame(n, target(graph, use).orElseThrow()));
                final var i = graph.nodes().stream().filter(Declarator.class::isInstance).map(Declarator.class::cast)
                    .filter(node -> node.name().equals("i")).findFirst().orElseThrow();
                assertEquals(3, variables(graph, "i").size());
                variables(graph, "i").forEach(use -> assertSame(i, target(graph, use).orElseThrow()));
                assertTrue(graph.nodes().stream().flatMap(node -> graph.edges(node).stream())
                    .noneMatch(edge -> edge.relation() == Relation.CALLS));
            }
        }
    }

    @Test
    void initializerArgumentsUseOrdinaryLookupAndUnknownUsesDoNotStopFollowingOnes() {
        final String source = """
            class Counter {
            public:
                Counter(int value) : value(value) {}
                int get(int n) const { return value + n; }
            private:
                int value;
            };
            int f(int x) {
                for (int i = 0; i < 2; ++i) x += i;
                i;
                unknown;
                return x;
            }
            """;
        try (var selected = new Parser(ParserConfiguration.builder(Language.CPP03)
                .analysis(AnalysisResult.REFERS_TO).build());
             var syntax = new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build())) {
            final Graph graph = selected.parse(source);
            final var unit = (TranslationUnit) graph.root();
            final var clazz = unit.classes().getFirst();
            final var ctor = clazz.members().stream().filter(Constructor.class::isInstance)
                .map(Constructor.class::cast).findFirst().orElseThrow();
            final var initializer = ctor.initializers().getFirst();
            final var field = ((Declaration) clazz.members().getLast()).declarators().getFirst();
            assertSame(field, target(graph, initializer.identifier()).orElseThrow());
            assertSame(ctor.parameters().getFirst(), target(graph, initializer.arguments().getFirst()).orElseThrow());
            assertSame(field, target(graph, variables(graph, "value").getLast()).orElseThrow());
            final var counterUses = variables(graph, "i");
            assertEquals(4, counterUses.size());
            counterUses.subList(0, 3).forEach(use -> assertTrue(target(graph, use).isPresent()));
            assertTrue(target(graph, counterUses.getLast()).isEmpty());
            assertTrue(target(graph, variables(graph, "unknown").getFirst()).isEmpty());
            final var x = unit.functions().getFirst().parameters().getFirst();
            assertSame(x, target(graph, variables(graph, "x").getLast()).orElseThrow());

            assertEquals(lookupPairs(graph), lookupPairs(selected.parse(source)));
            assertTrue(lookupPairs(syntax.parse(source)).isEmpty());
        }
    }

    @Test
    void overloadedBareNameIsNotAssignedAnArbitraryDeclaration() {
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse("int f(int); int f(char); int g() { f; return 0; }");
            assertTrue(target(graph, variables(graph, "f").getFirst()).isEmpty());
        }
    }

    private static Optional<Node> target(final Graph graph, final Node use) {
        final var targets = graph.edges(use).stream().filter(edge -> edge.relation() == Relation.REFERS_TO).toList();
        assertTrue(targets.size() <= 1);
        return targets.stream().map(edge -> edge.node()).findFirst();
    }

    private static List<Variable> variables(final Graph graph, final String name) {
        return graph.treeNodes().stream().filter(Variable.class::isInstance).map(Variable.class::cast)
            .filter(node -> node.name().equals(name))
            .sorted(Comparator.comparingInt(node -> node.fragment().orElseThrow().begin().offset())).toList();
    }

    private static List<String> lookupPairs(final Graph graph) {
        return graph.treeNodes().stream().flatMap(use -> target(graph, use).stream().map(declaration ->
            use.fragment().orElseThrow().begin().offset() + ":" + declaration.fragment().orElseThrow().begin().offset()))
            .sorted().toList();
    }
}
