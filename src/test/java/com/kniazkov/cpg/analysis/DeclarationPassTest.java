/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.graph.Edge;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.For;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Scope;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(10)
class DeclarationPassTest {

    @Test
    void registersEachDeclaratorInOnlyItsImmediatePreparedScope() throws Exception {
        final var source = new StringSource("int a, b; { int a; }");
        final var a = new Declarator(source.fragment(4, 5), "a");
        final var b = new Declarator(source.fragment(7, 8), "b");
        final var innerA = new Declarator(source.fragment(16, 17), "a");
        final var nested = new Block(source.fragment(10, 20),
            List.of(new Declaration(source.fragment(12, 18), "int", List.of(innerA))));
        final var root = new Block(source.fragment(0, 20),
            List.of(new Declaration(source.fragment(0, 9), "int", List.of(a, b)), nested));
        final var outer = new Scope(null);
        final var inner = new Scope(null);
        final var graph = Graph.builder().setRoot(root)
            .addEdge(root, outer, Relation.HAS_SCOPE).addEdge(nested, inner, Relation.HAS_SCOPE)
            .addEdge(inner, outer, Relation.PARENT_SCOPE).create();
        try (var workers = Executors.newSingleThreadExecutor()) {
            final var indexed = GraphPassGroup.run(graph, List.of(new DeclarationPass()), workers);
            assertSame(root, indexed.root());
            assertEquals(Set.of(a, b), declarations(indexed, outer));
            assertEquals(Set.of(innerA), declarations(indexed, inner));
            assertEquals(Set.of(outer), indexed.incoming(b, Relation.DECLARES));
            assertEquals(Optional.of(5), indexed.property(a, Properties.DECLARATION_OFFSET));
            assertEquals(Optional.of(8), indexed.property(b, Properties.DECLARATION_OFFSET));
            assertEquals(Optional.of(17), indexed.property(innerA, Properties.DECLARATION_OFFSET));
            assertTrue(declarations(graph, outer).isEmpty());
        }
    }

    @Test
    void counterDeclarationsBelongToTheirScopesAndKeepPhysicalPointsAfterJson() throws Exception {
        final String source;
        try (var stream = DeclarationPassTest.class.getResourceAsStream("/fixtures/cpp/03/Counter.cpp")) {
            source = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            final var restored = GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(original));
            for (final var graph : List.of(original, restored)) {
                final var unit = (TranslationUnit) graph.root();
                final var counter = unit.classes().getFirst();
                final var main = unit.functions().getFirst();
                final var field = assertInstanceOf(Declaration.class, counter.members().getFirst())
                    .declarators().getFirst();
                final var methods = counter.members().stream().filter(Function.class::isInstance)
                    .map(Function.class::cast).toList();
                final var add = methods.getFirst();
                final var n = add.parameters().getFirst();
                final var c = assertInstanceOf(Declaration.class, main.body().statements().getFirst())
                    .declarators().getFirst();
                final var loop = assertInstanceOf(For.class, main.body().statements().get(1));
                final var i = assertInstanceOf(Declaration.class, loop.initializer().orElseThrow())
                    .declarators().getFirst();
                assertEquals(Set.of(counter, main), declarations(graph, graph.scope(unit).orElseThrow()));
                assertTrue(declarations(graph, graph.scope(counter).orElseThrow()).containsAll(List.of(field, add)));
                assertEquals(Set.of(n), declarations(graph, graph.scope(add).orElseThrow()));
                assertEquals(Set.of(c), declarations(graph, graph.scope(main.body()).orElseThrow()));
                assertEquals(Set.of(i), declarations(graph, graph.scope(loop).orElseThrow()));
                assertPoint(source, graph, counter, "class Counter");
                assertPoint(source, graph, field, "int value");
                assertPoint(source, graph, add, "void add(int n)");
                assertPoint(source, graph, n, "int n");
                assertPoint(source, graph, c, "Counter c");
                assertPoint(source, graph, i, "int i");
                assertPoint(source, graph, methods.getLast(), "get() const");
            }
        }
    }

    @Test
    void preservesOverloadsAndSkipsDiscardedNamesWithoutResolvingUses() {
        final String text = "int f(int); int f(char); void g() { int T; T * x; U * y; typedef int V; V * z; }";
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03)
                .analysis(AnalysisResult.DECLARATIONS).build());
             var syntax = new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build());
             var scopesOnly = new Parser(ParserConfiguration.builder(Language.CPP03)
                 .analysis(AnalysisResult.SCOPES).build())) {
            final var graph = parser.parse(text);
            final var unit = (TranslationUnit) graph.root();
            assertEquals(Set.copyOf(unit.functions()), declarations(graph, graph.scope(unit).orElseThrow()));
            final var body = unit.functions().getLast().body();
            final var locals = declarations(graph, graph.scope(body).orElseThrow());
            assertEquals(Set.of("T", "V", "z"), locals.stream().map(Declarator.class::cast)
                .map(Declarator::name).collect(Collectors.toSet()));
            assertTrue(graph.nodes().stream().flatMap(node -> graph.edges(node).stream())
                .noneMatch(edge -> edge.relation() == Relation.REFERS_TO));
            final var raw = syntax.parse(text);
            assertTrue(raw.scope(raw.root()).isEmpty());
            final var scopes = scopesOnly.parse(text);
            assertTrue(declarations(scopes, scopes.scope(scopes.root()).orElseThrow()).isEmpty());
        }
    }

    private static void assertPoint(final String source, final Graph graph, final Node node, final String prefix) {
        assertTrue(source.contains(prefix));
        assertEquals(Optional.of(source.indexOf(prefix) + prefix.length()),
            graph.property(node, Properties.DECLARATION_OFFSET));
    }

    private static Set<Node> declarations(final Graph graph, final Scope scope) {
        return graph.edges(scope).stream().filter(edge -> edge.relation() == Relation.DECLARES)
            .map(Edge::node).collect(Collectors.toSet());
    }
}
