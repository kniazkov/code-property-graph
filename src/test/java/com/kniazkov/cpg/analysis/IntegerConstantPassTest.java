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
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Expression;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.Grouping;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Multiplication;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Subtraction;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(10)
class IntegerConstantPassTest {

    @Test
    void foldsPreparedSyntaxWithoutChangingItOrRequiringTypes() throws Exception {
        final var sum = new Addition(null, literal(1), new Multiplication(null, literal(2), literal(3)));
        final var first = new Subtraction(null, sum, literal(4));
        final var left = new Subtraction(null, new Subtraction(null, literal(8), literal(3)), literal(1));
        final var grouped = new Subtraction(null, literal(8),
            new Grouping(null, new Subtraction(null, literal(3), literal(1))));
        final var root = new Block(null, List.of(new ExpressionStatement(null, first),
            new ExpressionStatement(null, left), new ExpressionStatement(null, grouped)));
        final var input = Graph.builder().setRoot(root).create();
        try (var workers = Executors.newSingleThreadExecutor()) {
            final var folded = GraphPassGroup.run(input, List.of(new IntegerConstantPass()), workers);
            assertSame(root, folded.root());
            assertEquals(input.treeNodes(), folded.treeNodes());
            assertEquals(Optional.of(3), folded.property(first, Properties.CONSTANT_VALUE));
            assertEquals(Optional.of(4), folded.property(left, Properties.CONSTANT_VALUE));
            assertEquals(Optional.of(6), folded.property(grouped, Properties.CONSTANT_VALUE));
            assertTrue(first.property(Properties.CONSTANT_VALUE).isEmpty());
            assertTrue(input.property(first, Properties.CONSTANT_VALUE).isEmpty());
        }
    }

    @Test
    void overflowErrorsUnknownValuesAndMutationDoNotFabricateConstants() {
        final String source = """
            int f(int x) {
                (2147483647 + 1) - 1;
                50000 * 50000;
                (-2147483647 - 1) - 1;
                -(-2147483647 - 1);
                missing(1 + 2) * 0;
                x * 0;
                (x += 1) * 0;
                (++x) * 0;
                1 + ;
                -2147483647 - 1;
                2 * (3 - 3);
            }
            """;
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03)
            .analysis(AnalysisResult.CONSTANTS).build())) {
            final var graph = parser.parse(source);
            for (int index = 0; index < 9; index++) {
                assertTrue(graph.property(expression(graph, index), Properties.CONSTANT_VALUE).isEmpty());
            }
            assertEquals(Optional.of(Integer.MIN_VALUE), graph.property(expression(graph, 9),
                Properties.CONSTANT_VALUE));
            assertEquals(Optional.of(0), graph.property(expression(graph, 10), Properties.CONSTANT_VALUE));
            assertTrue(graph.nodes().stream().flatMap(node -> graph.edges(node).stream())
                .noneMatch(edge -> edge.relation() == Relation.HAS_TYPE));
        }
    }

    @Test
    void publicFullParserAndJsonKeepTypedZeroAndTheOriginalSyntax() throws Exception {
        final String text = "int f(int x) { (2 - 2) * 3; x + 1; }";
        try (var parser = new Parser(Language.CPP03);
             var syntax = new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build())) {
            final var original = parser.parse(text);
            final var restored = GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(original));
            for (final var graph : List.of(original, restored)) {
                final var product = assertInstanceOf(Multiplication.class, expression(graph, 0));
                final var left = assertInstanceOf(Grouping.class, product.left());
                assertInstanceOf(Subtraction.class, left.expression());
                assertEquals(Optional.of(0), graph.property(product, Properties.CONSTANT_VALUE));
                assertTrue(product.property(Properties.VALUE).isEmpty());
                assertEquals(Optional.of(3), product.right().property(Properties.VALUE));
                assertTrue(graph.property(expression(graph, 1), Properties.CONSTANT_VALUE).isEmpty());
            }
            final var raw = syntax.parse(text);
            assertTrue(raw.property(expression(raw, 0), Properties.CONSTANT_VALUE).isEmpty());
        }
    }

    private static IntegerLiteral literal(final int value) {
        return new IntegerLiteral(null, value);
    }

    private static Expression expression(final Graph graph, final int index) {
        final var unit = assertInstanceOf(TranslationUnit.class, graph.root());
        final var statement = unit.functions().getFirst().body().statements().get(index);
        return assertInstanceOf(ExpressionStatement.class, statement).expression().orElseThrow();
    }
}
