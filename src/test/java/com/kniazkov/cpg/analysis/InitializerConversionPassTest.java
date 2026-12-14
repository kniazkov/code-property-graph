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
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.ComputedType.Kind;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.ImplicitConversion;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(10)
class InitializerConversionPassTest {

    @Test
    void preparedInitializerRetainsItsTypeAndOwnership() throws Exception {
        final var literal = new IntegerLiteral(null, 42);
        final var x = new Declarator(null, "x", List.of(), literal);
        final var root = new Declaration(null, "double", List.of(x));
        final var integer = new ComputedType(Kind.INT);
        final var floating = new ComputedType(Kind.DOUBLE);
        final var input = Graph.builder().setRoot(root)
            .addEdge(literal, integer, Relation.HAS_TYPE)
            .addEdge(x, floating, Relation.HAS_TYPE).create();
        try (var workers = Executors.newSingleThreadExecutor()) {
            final var graph = GraphPassGroup.run(input, List.of(new InitializerConversionPass()), workers);
            assertSame(root, graph.root());
            assertEquals(input.treeNodes(), graph.treeNodes());
            assertSame(literal, x.initializer().orElseThrow());
            assertSame(integer, target(graph, literal, Relation.HAS_TYPE));
            assertSame(floating, target(graph, verifyConversion(graph, x), Relation.HAS_TYPE));
            assertTrue(input.edges(x).stream().noneMatch(edge -> edge.relation() == Relation.HAS_CONVERSION));
        }
    }

    @Test
    void publicParserAndJsonKeepSourceSiteAndNativeAndConvertedTypesSeparate() throws Exception {
        final String code = """
            void f() {
                double x = 42;
                double y = 20 + 22;
                int z = 42;
                double unknownSource = notResolved();
                Unknown unknownTarget = 42;
            }
            """;
        final var configuration = ParserConfiguration.builder(Language.CPP03)
            .analysis(AnalysisResult.HAS_TYPE).build();
        try (var parser = new Parser(configuration);
             var syntax = new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build())) {
            final var original = parser.parse(code);
            final var restored = GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(original));
            for (final var graph : List.of(original, restored)) {
                final var x = declarator(graph, 0);
                final var y = declarator(graph, 1);
                final var literal = assertInstanceOf(IntegerLiteral.class, x.initializer().orElseThrow());
                assertEquals(42, literal.value());
                assertInstanceOf(Addition.class, y.initializer().orElseThrow());
                final var xConversion = verifyConversion(graph, x);
                final var yConversion = verifyConversion(graph, y);
                assertNotSame(xConversion, yConversion);
                assertSame(target(graph, x, Relation.HAS_TYPE), target(graph, y, Relation.HAS_TYPE));
                assertSame(target(graph, literal, Relation.HAS_TYPE),
                    target(graph, y.initializer().orElseThrow(), Relation.HAS_TYPE));

                for (int index = 2; index <= 4; index++) {
                    assertTrue(graph.edges(declarator(graph, index)).stream()
                        .noneMatch(edge -> edge.relation() == Relation.HAS_CONVERSION));
                }
                assertEquals(2, graph.nodes().stream().filter(ImplicitConversion.class::isInstance).count());
            }
            assertTrue(syntax.parse(code).nodes().stream().noneMatch(ImplicitConversion.class::isInstance));
        }
    }

    private static ImplicitConversion verifyConversion(final Graph graph, final Declarator site) {
        final var source = site.initializer().orElseThrow();
        final var conversion = assertInstanceOf(ImplicitConversion.class, target(graph, site, Relation.HAS_CONVERSION));
        assertSame(source, target(graph, conversion, Relation.CONVERSION_SOURCE));
        assertEquals(Set.of(site), graph.incoming(conversion, Relation.HAS_CONVERSION));
        assertSame(site, graph.parent(source).orElseThrow());
        assertTrue(graph.parent(conversion).isEmpty());
        assertTrue(graph.treeNodes().stream().noneMatch(node -> node == conversion));
        final var nativeType = assertInstanceOf(ComputedType.class, target(graph, source, Relation.HAS_TYPE));
        final var convertedType = assertInstanceOf(ComputedType.class, target(graph, conversion, Relation.HAS_TYPE));
        assertEquals(Kind.INT, nativeType.kind());
        assertEquals(Kind.DOUBLE, convertedType.kind());
        assertSame(convertedType, target(graph, site, Relation.HAS_TYPE));
        return conversion;
    }

    private static Declarator declarator(final Graph graph, final int statement) {
        final var unit = (TranslationUnit) graph.root();
        return ((Declaration) unit.functions().getFirst().body().statements().get(statement)).declarators().getFirst();
    }

    private static Node target(final Graph graph, final Node node, final Relation relation) {
        final var edges = graph.edges(node).stream().filter(edge -> edge.relation() == relation).toList();
        assertEquals(1, edges.size());
        return edges.getFirst().node();
    }
}
