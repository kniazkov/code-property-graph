/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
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
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.For;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.Scope;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(10)
class ScopePassTest {

    @Test
    void buildsScopeHierarchyOnPreparedTreeAndKeepsSharedTargetsAfterJson() throws Exception {
        final var loop = new For(null,
            new Declaration(null, "int", List.of(new Declarator(null, "i"))), null, null,
            new Block(null, List.of()));
        final var expression = new Addition(null, new IntegerLiteral(null, 1), new IntegerLiteral(null, 2));
        final var returned = new Return(null, expression);
        final var main = new Function(null, "main", "int", new Block(null, List.of(loop, returned)));
        final var counter = new CppClass(null, "Counter", List.of());
        final var unit = new TranslationUnit(null, List.of(main), List.of(counter));
        final var input = Graph.builder().setRoot(unit).create();
        try (var workers = Executors.newSingleThreadExecutor()) {
            final var analyzed = GraphPassGroup.run(input, List.of(new ScopePass()), workers);
            assertSame(unit, analyzed.root());
            assertEquals(input.treeNodes(), analyzed.treeNodes());
            assertTrue(input.scope(loop).isEmpty());
            final var restored = GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(analyzed));
            for (final var graph : List.of(analyzed, restored)) {
                assertHierarchy(graph);
                final var function = ((TranslationUnit) graph.root()).functions().getFirst();
                final var loopNode = assertInstanceOf(For.class, function.body().statements().getFirst());
                final var init = assertInstanceOf(Declaration.class, loopNode.initializer().orElseThrow());
                final var loopScope = graph.scope(loopNode).orElseThrow();
                assertSame(loopScope, graph.scope(init.declarators().getFirst()).orElseThrow());
                assertEquals(Set.of(new Edge(loopScope, Relation.PARENT_SCOPE)),
                    graph.edges(graph.scope(loopNode.body()).orElseThrow()));

                final var returnNode = assertInstanceOf(Return.class, function.body().statements().getLast());
                final var nested = assertInstanceOf(Addition.class, returnNode.expression().orElseThrow()).left();
                final var blockScope = graph.scope(function.body()).orElseThrow();
                assertSame(blockScope, graph.scope(nested).orElseThrow());
                assertNotSame(loopScope, graph.scope(returnNode).orElseThrow());
                assertEquals(Set.of(new Edge(blockScope, Relation.PARENT_SCOPE)), graph.edges(loopScope));
            }
        }
    }

    @Test
    void publicParserCanSelectScopesAndSyntaxOnlyKeepsThemAbsent() throws Exception {
        final String source;
        try (var stream = ScopePassTest.class.getResourceAsStream("/fixtures/cpp/03/Counter.cpp")) {
            source = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        try (var full = new Parser(Language.CPP03);
             var selected = new Parser(ParserConfiguration.builder(Language.CPP03)
                 .analysis(AnalysisResult.SCOPES).build());
             var syntax = new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build())) {
            final var fullGraph = full.parse(source);
            assertHierarchy(fullGraph);
            assertHierarchy(selected.parse(source));
            final var unit = (TranslationUnit) fullGraph.root();
            final var counter = unit.classes().getFirst();
            final var method = counter.members().stream().filter(Function.class::isInstance)
                .map(Function.class::cast).findFirst().orElseThrow();
            assertEquals(Set.of(new Edge(fullGraph.scope(counter).orElseThrow(), Relation.PARENT_SCOPE)),
                scopeParents(fullGraph, fullGraph.scope(method).orElseThrow()));
            final var syntaxGraph = syntax.parse(source);
            assertTrue(syntaxGraph.scope(syntaxGraph.root()).isEmpty());
            assertTrue(syntaxGraph.nodes().stream().noneMatch(Scope.class::isInstance));
        }
    }

    private static Set<Edge> scopeParents(final Graph graph, final Scope scope) {
        return graph.edges(scope).stream().filter(edge -> edge.relation() == Relation.PARENT_SCOPE)
            .collect(Collectors.toSet());
    }

    private static void assertHierarchy(final Graph graph) {
        final var unit = assertInstanceOf(TranslationUnit.class, graph.root());
        final var counter = unit.classes().getFirst();
        final var main = unit.functions().getFirst();
        final var global = graph.scope(unit).orElseThrow();
        final var classScope = graph.scope(counter).orElseThrow();
        final var functionScope = graph.scope(main).orElseThrow();
        assertNotSame(classScope, functionScope);
        assertEquals(Set.of(new Edge(classScope, Relation.HAS_SCOPE)), graph.edges(counter).stream().filter(edge -> edge.relation() == Relation.HAS_SCOPE)
            .collect(Collectors.toSet()));
        assertEquals(Set.of(new Edge(functionScope, Relation.HAS_SCOPE)), graph.edges(main).stream().filter(edge -> edge.relation() == Relation.HAS_SCOPE)
            .collect(Collectors.toSet()));
        assertEquals(Set.of(new Edge(global, Relation.PARENT_SCOPE)), scopeParents(graph, classScope));
        assertEquals(Set.of(new Edge(global, Relation.PARENT_SCOPE)), scopeParents(graph, functionScope));
        assertTrue(graph.edges(global).stream().noneMatch(edge -> edge.relation() == Relation.PARENT_SCOPE));
        assertFalse(graph.treeNodes().contains(global));
        assertTrue(graph.parent(global).isEmpty());
        assertTrue(graph.scope(global).isEmpty());
    }
}
