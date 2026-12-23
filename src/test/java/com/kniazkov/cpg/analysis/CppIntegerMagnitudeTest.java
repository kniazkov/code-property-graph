/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.algorithms.TreeCloner;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.json.Json;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;

class CppIntegerMagnitudeTest {
    private static final BigInteger INT_NEXT = BigInteger.ONE.shiftLeft(31);
    private static final BigInteger UINT64_MAX = BigInteger.ONE.shiftLeft(64).subtract(BigInteger.ONE);
    private static final Path FIXTURE = Path.of("src/test/resources/fixtures/cpp/03/contracts/IntegerMagnitude.cpp");

    @Test
    void publicFixtureRetainsLegacyAccessorAndAnalysisSelection() throws Exception {
        final var input = new StringSource("IntegerMagnitude.cpp", Files.readString(FIXTURE));
        final var full = ParserConfiguration.builder(Language.CPP03).build();
        final var constants = ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.CONSTANTS).build();
        final var syntax = ParserConfiguration.builder(Language.CPP03).syntaxOnly().build();
        final var supported = Set.of(AnalysisResult.HAS_TYPE, AnalysisResult.CONSTANTS, AnalysisResult.DIAGNOSTICS);
        assertEquals(supported, full.analysisResults(supported));
        assertEquals(Set.of(AnalysisResult.CONSTANTS), constants.analysisResults(supported));
        assertTrue(syntax.analysisResults(supported).isEmpty());
        for (final var configuration : List.of(full, constants, syntax)) {
            try (var parser = new Parser(configuration)) {
                final var original = parser.parse(input);
                for (final var graph : List.of(original, snapshot(original))) {
                    final var unit = assertInstanceOf(TranslationUnit.class, graph.root());
                    final var f = unit.functions().getFirst();
                    final var literal = assertInstanceOf(IntegerLiteral.class,
                        assertInstanceOf(Return.class, f.body().statements().getLast()).expression().orElseThrow());
                    assertEquals(Integer.MAX_VALUE, literal.value());
                    assertEquals(BigInteger.valueOf(Integer.MAX_VALUE), literal.exactValue());
                    assertEquals(Integer.MAX_VALUE, literal.property(Properties.VALUE).orElseThrow());
                    assertTrue(literal.property(Properties.EXACT_INTEGER_VALUE).isEmpty());
                    final var range = literal.fragment().orElseThrow();
                    assertEquals("IntegerMagnitude.cpp", range.source().name());
                    assertEquals(17, range.begin().offset());
                    assertEquals(27, range.end().offset());
                    assertSame(f.body().statements().getLast(), graph.parent(literal).orElseThrow());
                    assertEquals(configuration != syntax, graph.property(literal, Properties.CONSTANT_VALUE).isPresent());
                    if (configuration != syntax) {
                        assertEquals(Integer.MAX_VALUE, graph.property(literal, Properties.CONSTANT_VALUE).orElseThrow());
                    }
                    final var types = graph.edges(literal).stream().filter(edge -> edge.relation() == Relation.HAS_TYPE)
                        .map(edge -> edge.node()).toList();
                    if (configuration == full) {
                        assertEquals(1, types.size());
                        assertEquals(ComputedType.Kind.INT, assertInstanceOf(ComputedType.class, types.getFirst()).kind());
                    } else {
                        assertTrue(types.isEmpty());
                    }
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
    }

    @Test
    void exactBuilderJsonAndCloneKeepAllBitsAndSourceCoordinates() throws Exception {
        for (final var magnitude : List.of(BigInteger.ZERO, BigInteger.valueOf(Integer.MAX_VALUE), INT_NEXT,
            BigInteger.ONE.shiftLeft(63), UINT64_MAX, BigInteger.ONE.shiftLeft(100).add(BigInteger.valueOf(123)))) {
            final var source = new StringSource("builder.cpp", magnitude.toString());
            final var builder = new IntegerLiteral.IntegerLiteralBuilder().setValue(magnitude);
            builder.setFragment(source.fragment(0, magnitude.toString().length()));
            assertTrue(builder.setProperty(IntegerLiteral.SPELLING, magnitude.toString()));
            final var literal = assertInstanceOf(IntegerLiteral.class, builder.create());
            final var graph = Graph.builder().setRoot(literal).create();
            final var json = GraphSerializer.serialize(graph);
            final var properties = Json.parse(json).objectValueOrThrow().element("root").orElseThrow()
                .objectValueOrThrow().element("properties").orElseThrow().objectValueOrThrow();
            final boolean small = magnitude.bitLength() <= 31;
            final String key = small ? "value" : "exactIntegerValue";
            assertEquals(magnitude, properties.element(key).orElseThrow().decimalValueOrThrow().toBigIntegerExact());
            assertTrue(properties.element(small ? "exactIntegerValue" : "value").isEmpty());
            assertEquals(json, GraphSerializer.serialize(snapshot(graph)));
            for (final var node : List.of(literal, assertInstanceOf(IntegerLiteral.class, snapshot(graph).root()),
                assertInstanceOf(IntegerLiteral.class, TreeCloner.clone(literal)))) {
                assertEquals(magnitude, node.exactValue());
                assertEquals(magnitude.toString(), node.property(IntegerLiteral.SPELLING).orElseThrow());
                assertEquals("builder.cpp", node.fragment().orElseThrow().source().name());
                assertEquals(0, node.fragment().orElseThrow().begin().offset());
                assertEquals(magnitude.toString().length(), node.fragment().orElseThrow().end().offset());
                if (small) {
                    assertEquals(magnitude.intValueExact(), node.value());
                    assertEquals(magnitude.intValueExact(), node.property(Properties.VALUE).orElseThrow());
                } else {
                    assertThrows(ArithmeticException.class, node::value);
                    assertTrue(node.property(Properties.VALUE).isEmpty());
                    assertEquals(magnitude, node.property(Properties.EXACT_INTEGER_VALUE).orElseThrow());
                }
            }
        }
    }

    @Test
    void oldDocumentsAndInvalidEncodingsRemainUnambiguous() throws Exception {
        for (final int small : List.of(0, Integer.MAX_VALUE, Integer.MIN_VALUE, -1)) {
            final var graph = GraphDeserializer.deserializeOrThrow(document("\"value\":" + small));
            final var literal = assertInstanceOf(IntegerLiteral.class, graph.root());
            assertEquals(small, literal.value());
            assertEquals(BigInteger.valueOf(small), literal.exactValue());
            assertTrue(literal.property(Properties.EXACT_INTEGER_VALUE).isEmpty());
            assertEquals(small, new IntegerLiteral(null, small).value());
        }
        for (final var invalid : List.of("\"value\":2147483648", "\"value\":1.5",
            "\"exactIntegerValue\":1.5", "\"exactIntegerValue\":-2147483649", "\"exactIntegerValue\":\"2147483648\"",
            "\"value\":0,\"exactIntegerValue\":2147483648", "\"exactIntegerValue\":2147483648,\"value\":0", "")) {
            assertTrue(GraphDeserializer.deserialize(document(invalid)).isEmpty(), invalid);
        }
        final var builder = new IntegerLiteral.IntegerLiteralBuilder().setValue(INT_NEXT);
        assertFalse(builder.setProperty(Properties.VALUE, 0));
        assertFalse(builder.setProperty(Properties.EXACT_INTEGER_VALUE, BigInteger.valueOf(-1)));
        assertThrows(IllegalArgumentException.class, () -> builder.setValue(BigInteger.valueOf(-1)));
        assertThrows(IllegalArgumentException.class, () -> new IntegerLiteral(null, BigInteger.valueOf(-1)));
        assertEquals(INT_NEXT, assertInstanceOf(IntegerLiteral.class, builder.create()).exactValue());
        assertEquals(7, assertInstanceOf(IntegerLiteral.class, builder.setValue(7).create()).value());
    }

    @Test
    void preparedWideOperandsNeverFabricateSignedIntTypesOrConstants() throws Exception {
        try (var worker = Executors.newSingleThreadExecutor()) {
            for (final var magnitude : List.of(INT_NEXT, UINT64_MAX)) {
                final var wide = new IntegerLiteral(null, magnitude);
                final var small = new IntegerLiteral(null, 1);
                final var sum = new Addition(null, wide, small);
                final var input = Graph.builder().setRoot(sum).create();
                final var evaluated = GraphPassGroup.run(input, List.of(new IntegerConstantPass(),
                    new ExpressionTypePass()), worker);
                for (final var graph : List.of(evaluated, snapshot(evaluated))) {
                    final var expression = assertInstanceOf(Addition.class, graph.root());
                    final var large = assertInstanceOf(IntegerLiteral.class, expression.left());
                    assertEquals(magnitude, large.exactValue());
                    for (final var node : List.of(expression, large)) {
                        assertTrue(graph.property(node, Properties.CONSTANT_VALUE).isEmpty());
                        assertTrue(graph.edges(node).stream().noneMatch(edge -> edge.relation() == Relation.HAS_TYPE));
                    }
                    assertEquals(1, graph.property(expression.right(), Properties.CONSTANT_VALUE).orElseThrow());
                    assertEquals(1, graph.edges(expression.right()).stream()
                        .filter(edge -> edge.relation() == Relation.HAS_TYPE).count());
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
    }

    private static String document(final String properties) {
        return "{\"root\":{\"id\":1,\"type\":\"integer\",\"properties\":{" + properties + "}}}";
    }

    private static Graph snapshot(final Graph graph) throws Exception {
        return GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph));
    }
}
