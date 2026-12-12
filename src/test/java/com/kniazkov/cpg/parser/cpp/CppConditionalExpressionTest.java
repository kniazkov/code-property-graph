/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.TokenCursor;
import com.kniazkov.cpg.parser.cpp.CppToken.Kind;
import com.kniazkov.cpg.tree.AdditionAssignment;
import com.kniazkov.cpg.tree.Assignment;
import com.kniazkov.cpg.tree.Conditional;
import com.kniazkov.cpg.tree.EqualTo;
import com.kniazkov.cpg.tree.Expression;
import com.kniazkov.cpg.tree.GreaterThan;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.LessThan;
import com.kniazkov.cpg.tree.LessThanOrEqual;
import com.kniazkov.cpg.tree.LogicalAnd;
import com.kniazkov.cpg.tree.LogicalOr;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(10)
class CppConditionalExpressionTest {

    @Test
    void conditionalContainsOneConditionAndTwoAlternatives() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final String text = "value == 3 ? 0 : 1";
            for (final var graph : beforeAndAfterJson(parse(parser, text))) {
                final var conditional = assertInstanceOf(Conditional.class, expression(graph));
                final var comparison = assertInstanceOf(EqualTo.class, conditional.condition());
                assertVariable("value", comparison.left());
                assertEquals(3, assertInstanceOf(IntegerLiteral.class, comparison.right()).value());
                assertEquals(0, assertInstanceOf(IntegerLiteral.class, conditional.whenTrue()).value());
                assertEquals(1, assertInstanceOf(IntegerLiteral.class, conditional.whenFalse()).value());
                assertEquals(List.of(comparison), conditional.children(Identifiers.CONDITION));
                assertEquals(List.of(conditional.whenTrue()), conditional.children(Identifiers.WHEN_TRUE));
                assertEquals(List.of(conditional.whenFalse()), conditional.children(Identifiers.WHEN_FALSE));
                assertSame(conditional, graph.parent(comparison).orElseThrow());
                assertRange(text, conditional, 0, text.length());
                assertRange(text, comparison, 0, 10);
                assertRange(text, conditional.whenTrue(), 13, 14);
                assertRange(text, conditional.whenFalse(), 17, 18);
            }
        }
    }

    @Test
    void nestedConditionalsAndAssignmentsAssociateRight() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : beforeAndAfterJson(parse(parser, "a ? b : c ? d : e"))) {
                final var outer = assertInstanceOf(Conditional.class, expression(graph));
                assertVariable("a", outer.condition());
                assertVariable("b", outer.whenTrue());
                final var nested = assertInstanceOf(Conditional.class, outer.whenFalse());
                assertVariable("c", nested.condition());
                assertVariable("d", nested.whenTrue());
                assertVariable("e", nested.whenFalse());
            }
            for (final var graph : beforeAndAfterJson(parse(parser, "a = b = c"))) {
                final var outer = assertInstanceOf(Assignment.class, expression(graph));
                assertVariable("a", outer.left());
                final var nested = assertInstanceOf(Assignment.class, outer.right());
                assertVariable("b", nested.left());
                assertVariable("c", nested.right());
            }

            // C++ allows an assignment in either alternative, and the outer assignment
            // accepts a conditional as its right operand without needing parentheses.
            final var outer = assertInstanceOf(Assignment.class,
                expression(parse(parser, "a = b ? c = d : e += f")));
            assertVariable("a", outer.left());
            final var choice = assertInstanceOf(Conditional.class, outer.right());
            assertVariable("b", choice.condition());
            final var trueArm = assertInstanceOf(Assignment.class, choice.whenTrue());
            assertVariable("c", trueArm.left());
            assertVariable("d", trueArm.right());
            final var falseArm = assertInstanceOf(AdditionAssignment.class, choice.whenFalse());
            assertVariable("e", falseArm.left());
            assertVariable("f", falseArm.right());

            final var nestedTrue = assertInstanceOf(Conditional.class,
                expression(parse(parser, "a ? b ? c : d : e")));
            assertInstanceOf(Conditional.class, nestedTrue.whenTrue());
            assertVariable("e", nestedTrue.whenFalse());
        }
    }

    @Test
    void comparisonsAndLogicalOperatorsRespectPrecedenceAfterJson() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : beforeAndAfterJson(parse(parser, "i <= 3 || n > 0 && a < b == c"))) {
                final var or = assertInstanceOf(LogicalOr.class, expression(graph));
                final var lessEqual = assertInstanceOf(LessThanOrEqual.class, or.left());
                assertVariable("i", lessEqual.left());
                assertEquals(3, assertInstanceOf(IntegerLiteral.class, lessEqual.right()).value());

                final var and = assertInstanceOf(LogicalAnd.class, or.right());
                final var greater = assertInstanceOf(GreaterThan.class, and.left());
                assertVariable("n", greater.left());
                assertEquals(0, assertInstanceOf(IntegerLiteral.class, greater.right()).value());
                final var equal = assertInstanceOf(EqualTo.class, and.right());
                final var less = assertInstanceOf(LessThan.class, equal.left());
                assertVariable("a", less.left());
                assertVariable("b", less.right());
                assertVariable("c", equal.right());
            }

            final var or = assertInstanceOf(LogicalOr.class, expression(parse(parser, "a || b && c")));
            assertVariable("a", or.left());
            final var and = assertInstanceOf(LogicalAnd.class, or.right());
            assertVariable("b", and.left());
            assertVariable("c", and.right());
        }
    }

    @Test
    void compoundAssignmentDoesNotDuplicateItsTarget() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final String text = "value += n";
            for (final var graph : beforeAndAfterJson(parse(parser, text))) {
                final var plusEquals = assertInstanceOf(AdditionAssignment.class, expression(graph));
                assertVariable("value", plusEquals.left());
                assertVariable("n", plusEquals.right());
                assertEquals(List.of(plusEquals.left()), plusEquals.children(Identifiers.LEFT));
                assertEquals(List.of(plusEquals.right()), plusEquals.children(Identifiers.RIGHT));
                assertRange(text, plusEquals.left(), 0, 5);
                assertRange(text, plusEquals.right(), 9, 10);
            }
        }
    }

    @Test
    void expressionsLeaveTheirEnclosingDelimiterUnread() {
        final String text = "a ? b : c ? d : e";
        final String padded = text + "   ";
        for (final var delimiter : List.of(Kind.SEMICOLON, Kind.RIGHT_PAREN, Kind.COMMA)) {
            final var source = new StringSource("fragment.cpp", padded + delimiter.fixedSpelling() + " tail");
            final var tokens = new TokenCursor<>(CppLexer.lex(source).tokens());
            final var parser = new CppParser(tokens);
            final var expression = assertInstanceOf(Conditional.class, parser.expression());
            assertEquals(source.fragment(0, text.length()), expression.fragment().orElseThrow());
            assertEquals(delimiter, tokens.peek().kind());
            assertEquals(padded.length(), tokens.peek().fragment().begin().offset());
        }
    }

    @Test
    void missingConditionalDelimitersAndOperandsFailAtTheUnexpectedToken() {
        try (var parser = new Parser(Language.CPP03)) {
            for (final String text : List.of("a ? b", "a ? b :", "a ? : c")) {
                final var error = assertThrows(CppParser.SyntaxException.class, () -> parse(parser, text));
                final String source = "int f() { return " + text + "; }";
                final int unexpected = text.equals("a ? : c") ? source.indexOf(':') : source.indexOf(';');
                assertEquals(unexpected, error.fragment().begin().offset());
                assertEquals(unexpected + 1, error.fragment().end().offset());
            }
        }
    }

    private static Graph parse(final Parser parser, final String expression) {
        return parser.parse(new StringSource("expression.cpp", "int f() { return " + expression + "; }"));
    }

    private static Expression expression(final Graph graph) {
        final var unit = (TranslationUnit) graph.root();
        final var stmt = (Return) unit.functions().getFirst().body().statements().getFirst();
        return stmt.expression().orElseThrow();
    }

    private static void assertVariable(final String name, final Expression node) {
        assertEquals(name, assertInstanceOf(Variable.class, node).name());
    }

    private static void assertRange(final String text, final Expression node, final int begin, final int end) {
        final int base = "int f() { return ".length();
        final var fragment = node.fragment().orElseThrow();
        assertEquals(base + begin, fragment.begin().offset());
        assertEquals(base + end, fragment.end().offset());
        assertEquals("expression.cpp", fragment.source().name());
        final var original = new StringSource("expression.cpp", "int f() { return " + text + "; }");
        assertEquals(original.fragment(base + begin, base + end).begin(), fragment.begin());
        assertEquals(original.fragment(base + begin, base + end).end(), fragment.end());
    }

    private static List<Graph> beforeAndAfterJson(final Graph graph) throws Exception {
        final String json = GraphSerializer.serialize(graph);
        final Graph restored = GraphDeserializer.deserializeOrThrow(json);
        assertEquals(json, GraphSerializer.serialize(restored));
        return List.of(graph, restored);
    }
}
