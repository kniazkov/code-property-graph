/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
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
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.ComputedType.Kind;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.PointerSpecifier;
import com.kniazkov.cpg.tree.Project;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(10)
class DeclarationTypePassTest {

    @Test
    void typesPreparedDeclaratorsWithoutChangingTheirSyntax() throws Exception {
        final var x = new Declarator(null, "x");
        final var p = new Declarator(null, "p", List.of(new PointerSpecifier(null, false)), null);
        final var root = new Block(null, List.of(new Declaration(null, "int", List.of(x, p))));
        final var input = Graph.builder().setRoot(root).create();
        try (var workers = Executors.newSingleThreadExecutor()) {
            final Graph graph = GraphPassGroup.run(input, List.of(new DeclarationTypePass()), workers);
            final var intType = type(graph, x, Kind.INT);
            final var pointer = type(graph, p, Kind.POINTER);
            assertSame(intType, relation(graph, pointer, Relation.TYPE_ELEMENT));
            assertSame(Declarator.TYPE, x.type());
            assertSame(Declarator.TYPE, p.type());
            assertSame(root, graph.root());
            assertEquals(input.treeNodes(), graph.treeNodes());
        }
    }

    @Test
    void publicParserTypesClassesMethodsAndParametersAndPreservesSharedJsonIdentity() throws Exception {
        final var first = new StringSource("first.cpp", """
            class Counter {
                double value;
            public:
                bool ready(int n, Counter *other) { return n > 0; }
            };
            void f() { Counter a, b; int x, *p; }
            """);
        final var second = new StringSource("second.cpp",
            "class Counter {}; void f() { Counter a, b; int x, *p; }");
        final var configuration = ParserConfiguration.builder(Language.CPP03)
            .analysis(AnalysisResult.HAS_TYPE).maxWorkers(2).build();
        try (var parser = new Parser(configuration);
             var syntax = new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build())) {
            final var input = List.of(first, second);
            final var original = parser.parseProject(input);
            final var restored = GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(original));
            for (final var graph : List.of(original, restored)) {
                final var units = ((Project) graph.root()).translationUnits();
                final var a = units.getFirst();
                final var b = units.getLast();
                final var classType = checkUnit(graph, a);
                assertNotSame(classType, checkUnit(graph, b));
                assertSame(type(graph, declarators(a, 1).getFirst(), Kind.INT),
                    type(graph, declarators(b, 1).getFirst(), Kind.INT));
                assertSame(type(graph, declarators(a, 1).getLast(), Kind.POINTER),
                    type(graph, declarators(b, 1).getLast(), Kind.POINTER));
                final var clazz = a.classes().getFirst();
                final var field = assertInstanceOf(Declaration.class, clazz.members().getFirst());
                type(graph, field.declarators().getFirst(), Kind.DOUBLE);
                final var method = assertInstanceOf(Function.class, clazz.members().getLast());
                type(graph, method, Kind.BOOL);
                assertSame(type(graph, declarators(a, 1).getFirst(), Kind.INT),
                    type(graph, method.parameters().getFirst(), Kind.INT));
                assertSame(classType,
                    relation(graph, type(graph, method.parameters().getLast(), Kind.POINTER), Relation.TYPE_ELEMENT));
                assertTrue(graph.treeNodes().stream().noneMatch(ComputedType.class::isInstance));
            }
            final var next = parser.parseProject(input);
            assertNotSame(checkUnit(original, ((Project) original.root()).translationUnits().getFirst()),
                checkUnit(next, ((Project) next.root()).translationUnits().getFirst()));
            assertTrue(syntax.parseProject(input).nodes().stream().noneMatch(ComputedType.class::isInstance));
        }
    }

    @Test
    void overlappingTypingWorkersShareTheirBuiltinAndPointerInstances() throws Exception {
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build());
             var workers = Executors.newFixedThreadPool(2)) {
            final var a = new StringSource("a.cpp", "void f() { int x, *p; }");
            final var b = new StringSource("b.cpp", "void g() { int y, *q; }");
            final var syntax = parser.parseProject(List.of(a, b));
            final var units = ((Project) syntax.root()).translationUnits();
            final var barrier = new CyclicBarrier(2);
            final var pool = new TypePool();
            final List<Pass> passes = units.stream().<Pass>map(unit -> (graph, writer) -> {
                barrier.await(5, TimeUnit.SECONDS);
                new DeclarationTypePass(pool, unit).run(graph, writer);
            }).toList();
            final var result = GraphPassGroup.run(syntax, passes, workers);
            assertSame(type(result, declarators(units.getFirst(), 0).getFirst(), Kind.INT),
                type(result, declarators(units.getLast(), 0).getFirst(), Kind.INT));
            assertSame(type(result, declarators(units.getFirst(), 0).getLast(), Kind.POINTER),
                type(result, declarators(units.getLast(), 0).getLast(), Kind.POINTER));
        }
    }

    private static ComputedType checkUnit(final Graph graph, final TranslationUnit unit) {
        final var clazz = unit.classes().getFirst();
        final var classType = type(graph, clazz, Kind.CLASS);
        assertSame(clazz, relation(graph, classType, Relation.TYPE_DECLARATION));
        type(graph, unit.functions().getFirst(), Kind.VOID);
        final var pair = declarators(unit, 0);
        assertNotSame(pair.getFirst(), pair.getLast());
        assertSame(classType, type(graph, pair.getFirst(), Kind.CLASS));
        assertSame(classType, type(graph, pair.getLast(), Kind.CLASS));
        return classType;
    }

    private static List<Declarator> declarators(final TranslationUnit unit, final int index) {
        return ((Declaration) unit.functions().getFirst().body().statements().get(index)).declarators();
    }

    private static ComputedType type(final Graph graph, final Node node, final Kind expected) {
        final var type = assertInstanceOf(ComputedType.class, relation(graph, node, Relation.HAS_TYPE));
        assertEquals(expected, type.kind());
        return type;
    }

    private static Node relation(final Graph graph, final Node node, final Relation relation) {
        final var edges = graph.edges(node).stream().filter(edge -> edge.relation() == relation).toList();
        assertEquals(1, edges.size());
        return edges.getFirst().node();
    }
}
