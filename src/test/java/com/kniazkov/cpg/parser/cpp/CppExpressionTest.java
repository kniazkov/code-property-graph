/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.algorithms.TreeCloner;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.Dereference;
import com.kniazkov.cpg.tree.Expression;
import com.kniazkov.cpg.tree.Grouping;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Multiplication;
import com.kniazkov.cpg.tree.Negation;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.PreIncrement;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.Subtraction;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(10)
class CppExpressionTest {

    @Test
    void parenthesesAndArithmeticPrecedenceProduceDistinctPhysicalRanges() {
        try (var parser = new Parser(Language.CPP03)) {
            final var subtraction = assertInstanceOf(Subtraction.class,
                expression(parser.parse(source("(1 + (2 * 3)) - 4"))));
            final var outer = assertInstanceOf(Grouping.class, subtraction.left());
            final var addition = assertInstanceOf(Addition.class, outer.expression());
            final var inner = assertInstanceOf(Grouping.class, addition.right());
            final var mult = assertInstanceOf(Multiplication.class, inner.expression());
            assertText(subtraction, "(1 + (2 * 3)) - 4");
            assertText(outer, "(1 + (2 * 3))");
            assertText(addition, "1 + (2 * 3)");
            assertText(inner, "(2 * 3)");
            assertText(mult, "2 * 3");
            assertText(addition.left(), "1");
            assertText(mult.left(), "2");
            assertText(mult.right(), "3");
            assertText(subtraction.right(), "4");

            final var flat = assertInstanceOf(Addition.class, expression(parser.parse(source("1 + 2 * 3"))));
            assertInstanceOf(Multiplication.class, flat.right());
            final var regrouped = assertInstanceOf(Multiplication.class,
                expression(parser.parse(source("(1 + 2) * 3"))));
            final var group = assertInstanceOf(Grouping.class, regrouped.left());
            assertInstanceOf(Addition.class, group.expression());
            assertText(group, "(1 + 2)");
        }
    }

    @Test
    void subtractionAssociatesLeftAndUnaryOperatorsDoNotConsumeLowerPrecedenceInfixes() {
        try (var parser = new Parser(Language.CPP03)) {
            final var chain = assertInstanceOf(Subtraction.class, expression(parser.parse(source("8 - 3 - 1"))));
            final var left = assertInstanceOf(Subtraction.class, chain.left());
            assertText(left, "8 - 3");
            assertText(chain.right(), "1");

            final var mixed = assertInstanceOf(Multiplication.class, expression(parser.parse(source("-1 * ++i"))));
            final var negated = assertInstanceOf(Negation.class, mixed.left());
            assertEquals(1, assertInstanceOf(IntegerLiteral.class, negated.operand()).value());
            assertText(negated, "-1");
            final var incremented = assertInstanceOf(PreIncrement.class, mixed.right());
            assertEquals("i", assertInstanceOf(Variable.class, incremented.operand()).name());
            assertText(incremented, "++i");
        }
    }

    @Test
    void starCanBeBinaryOrUnaryWithoutTypeChecking() {
        try (var parser = new Parser(Language.CPP03)) {
            final var binary = assertInstanceOf(Multiplication.class, expression(parser.parse(source("a * b"))));
            assertEquals("a", assertInstanceOf(Variable.class, binary.left()).name());
            assertEquals("b", assertInstanceOf(Variable.class, binary.right()).name());

            final var unary = assertInstanceOf(Dereference.class, expression(parser.parse(source("*2"))));
            assertEquals(2, assertInstanceOf(IntegerLiteral.class, unary.operand()).value());
            assertEquals(List.of(unary.operand()), unary.children(Identifiers.OPERAND));
            assertText(unary, "*2");
        }
    }

    @Test
    void repeatedNamesKeepIdentityAndAllOperatorsSurviveJsonAndCloning() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source("x + x"));
            final var equal = assertInstanceOf(Addition.class, expression(original));
            final var left = assertInstanceOf(Variable.class, equal.left());
            final var right = assertInstanceOf(Variable.class, equal.right());
            assertEquals("x", left.name());
            assertEquals(left.name(), right.name());
            assertNotSame(left, right);
            assertNotEquals(left.fragment(), right.fragment());
            assertSame(equal, original.parent(left).orElseThrow());
            assertSame(equal, original.parent(right).orElseThrow());

            for (final Graph graph : List.of(original, parser.parse(source("(-1 + ++i) * *2 - x")))) {
                final String json = GraphSerializer.serialize(graph);
                final var restored = GraphDeserializer.deserializeOrThrow(json);
                final var cloned = Graph.builder().setRoot(TreeCloner.clone(graph.root())).create();
                assertEquals(json, GraphSerializer.serialize(restored));
                assertEquals(json, GraphSerializer.serialize(cloned));
                assertNotSame(expression(graph), expression(cloned));
            }
            final var restored = assertInstanceOf(Addition.class,
                expression(GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(original))));
            assertNotSame(restored.left(), restored.right());
            assertEquals(left.fragment().orElseThrow().begin(), restored.left().fragment().orElseThrow().begin());
            assertEquals(right.fragment().orElseThrow().begin(), restored.right().fragment().orElseThrow().begin());
        }
    }

    @Test
    void incompleteExpressionsReportTheOffendingDelimiter() {
        try (var parser = new Parser(Language.CPP03)) {
            final var missingOperand = source("1 + ");
            final var missingClose = source("(1 + 2");
            for (final var source : List.of(missingOperand, missingClose)) {
                final var error = assertThrows(CppParser.SyntaxException.class, () -> parser.parse(source));
                final int delimiter = source.text().indexOf(';');
                assertEquals(source.fragment(delimiter, delimiter + 1), error.fragment());
            }
        }
    }

    private static StringSource source(final String text) {
        return new StringSource("expression.cpp", "int f() { return " + text + "; }");
    }

    private static Expression expression(final Graph graph) {
        final var unit = (TranslationUnit) graph.root();
        final var statement = (Return) unit.functions().getFirst().body().statements().getFirst();
        return statement.expression().orElseThrow();
    }

    private static void assertText(final Node node, final String expected) {
        final var fragment = node.fragment().orElseThrow();
        final String text = ((StringSource) fragment.source()).text();
        assertEquals(expected, text.substring(fragment.begin().offset(), fragment.end().offset()));
    }
}
