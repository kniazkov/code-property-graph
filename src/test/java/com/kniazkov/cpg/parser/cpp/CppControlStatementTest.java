/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.algorithms.TreeCloner;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.tree.Assignment;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Continue;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.For;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.If;
import com.kniazkov.cpg.tree.LessThanOrEqual;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Negation;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.PreIncrement;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.Variable;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(10)
class CppControlStatementTest {

    @Test
    void forSeparatesItsWrittenClausesAndSingleStatementIncludingAfterCloning() throws Exception {
        final var source = source("for (int i = -1; i <= 3; ++i) work(i); return 0;");
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var parsed = parser.parse(source);
            for (final var graph : roundTripAndClone(parsed)) {
                final var statements = CppDeclarationTest.statements(graph);
                assertEquals(2, statements.size());
                final var loop = assertInstanceOf(For.class, statements.getFirst());
                final var init = assertInstanceOf(Declaration.class, loop.initializer().orElseThrow());
                final var condition = assertInstanceOf(LessThanOrEqual.class, loop.condition().orElseThrow());
                final var step = assertInstanceOf(PreIncrement.class, loop.step().orElseThrow());
                final var body = assertInstanceOf(ExpressionStatement.class, loop.body());
                assertEquals("i", init.declarators().getFirst().name());
                assertInstanceOf(Negation.class, init.declarators().getFirst().initializer().orElseThrow());
                assertEquals("i", assertInstanceOf(Variable.class, step.operand()).name());
                assertEquals("work", assertInstanceOf(NamedCall.class, body.expression().orElseThrow()).name());

                assertEquals(List.of(init), loop.children(Identifiers.INITIALIZER));
                assertEquals(List.of(condition), loop.children(Identifiers.CONDITION));
                assertEquals(List.of(step), loop.children(Identifiers.STEP));
                assertEquals(List.of(body), loop.children(Identifiers.BODY));
                for (final Node child : List.of(init, condition, step, body)) {
                    assertSame(loop, graph.parent(child).orElseThrow());
                }
                assertInstanceOf(Return.class, statements.getLast());
                assertRange(source, loop, "for (int i = -1; i <= 3; ++i) work(i);");
                assertRange(source, init, "int i = -1;");
                assertRange(source, condition, "i <= 3");
                assertRange(source, step, "++i");
                assertRange(source, body, "work(i);");
                assertSyntaxOnly(graph);
            }
        }
    }

    @Test
    void nestedForLoopsKeepEmptyClausesAbsentAndContinueInTheInnerBody() throws Exception {
        final var source = source("for (;;) {\r\n { for (; i <= 3;) continue; }\r\n }");
        try (var parser = CppDeclarationTest.syntaxParser()) {
            for (final var graph : roundTripAndClone(parser.parse(source))) {
                final var outer = assertInstanceOf(For.class, CppDeclarationTest.statements(graph).getFirst());
                assertTrue(outer.initializer().isEmpty());
                assertTrue(outer.condition().isEmpty());
                assertTrue(outer.step().isEmpty());
                assertTrue(outer.children(Identifiers.CONDITION).isEmpty());
                final var outerBody = assertInstanceOf(Block.class, outer.body());
                final var nestedBlock = assertInstanceOf(Block.class, outerBody.statements().getFirst());
                final var inner = assertInstanceOf(For.class, nestedBlock.statements().getFirst());
                assertTrue(inner.initializer().isEmpty());
                assertTrue(inner.step().isEmpty());
                assertInstanceOf(LessThanOrEqual.class, inner.condition().orElseThrow());
                final var continued = assertInstanceOf(Continue.class, inner.body());
                assertSame(inner, graph.parent(continued).orElseThrow());
                assertRange(source, outer, "for (;;) {\r\n { for (; i <= 3;) continue; }\r\n }");
                assertRange(source, nestedBlock, "{ for (; i <= 3;) continue; }");
                assertRange(source, inner, "for (; i <= 3;) continue;");
                assertRange(source, continued, "continue;");
                assertSyntaxOnly(graph);
            }
        }
    }

    @Test
    void independentlyOptionalForClausesAndEmptyBodyAreNotInvented() {
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var source = source("for (i = 0;; ++i) ; for (;; ++j) {}");
            final var statements = CppDeclarationTest.statements(parser.parse(source));
            final var loop = assertInstanceOf(For.class, statements.getFirst());
            final var init = assertInstanceOf(ExpressionStatement.class, loop.initializer().orElseThrow());
            assertInstanceOf(Assignment.class, init.expression().orElseThrow());
            assertTrue(loop.condition().isEmpty());
            assertInstanceOf(PreIncrement.class, loop.step().orElseThrow());
            assertTrue(assertInstanceOf(ExpressionStatement.class, loop.body()).expression().isEmpty());
            final var second = assertInstanceOf(For.class, statements.getLast());
            assertTrue(second.initializer().isEmpty());
            assertTrue(second.condition().isEmpty());
            assertInstanceOf(PreIncrement.class, second.step().orElseThrow());
            assertInstanceOf(Block.class, second.body());
        }
    }

    @Test
    void elseBindsToNearestIfUnlessBracesEndItsScope() throws Exception {
        final var source = source("if (a) if (b) work(); else stop(); if (c) { if (d) work(); } else stop();");
        try (var parser = CppDeclarationTest.syntaxParser()) {
            for (final var graph : roundTripAndClone(parser.parse(source))) {
                final var statements = CppDeclarationTest.statements(graph);
                final var first = assertInstanceOf(If.class, statements.getFirst());
                assertTrue(first.elseBranch().isEmpty());
                final var nearest = assertInstanceOf(If.class, first.thenBranch());
                final var alternative = assertInstanceOf(ExpressionStatement.class, nearest.elseBranch().orElseThrow());
                assertEquals(List.of(nearest.condition()), nearest.children(Identifiers.CONDITION));
                assertEquals(List.of(nearest.thenBranch()), nearest.children(Identifiers.THEN));
                assertEquals(List.of(alternative), nearest.children(Identifiers.ELSE));
                assertRange(source, first, "if (a) if (b) work(); else stop();");
                assertRange(source, nearest, "if (b) work(); else stop();");
                assertRange(source, nearest.condition(), "b");
                assertRange(source, alternative, "stop();");

                final var second = assertInstanceOf(If.class, statements.getLast());
                final var braced = assertInstanceOf(Block.class, second.thenBranch());
                assertTrue(assertInstanceOf(If.class, braced.statements().getFirst()).elseBranch().isEmpty());
                assertInstanceOf(ExpressionStatement.class, second.elseBranch().orElseThrow());
                assertRange(source, braced, "{ if (d) work(); }");
                assertSyntaxOnly(graph);
            }
        }
    }

    @Test
    void malformedControlStatementsReportTheUnexpectedDelimiter() {
        try (var parser = CppDeclarationTest.syntaxParser()) {
            for (final String text : List.of("if () ;", "if (a) continue }", "for (int i = 0; i <= 3; ++i }")) {
                final var source = source(text);
                final var failure = assertThrows(CppParser.SyntaxException.class, () -> parser.parse(source));
                final int offset = text.startsWith("if ()") ? source.text().indexOf("() ;") + 1
                    : source.text().indexOf('}');
                assertEquals(source.fragment(offset, offset + 1), failure.fragment());
            }
        }
    }

    static StringSource source(final String text) {
        return new StringSource("control.cpp", "int f() { " + text + " }");
    }

    private static List<Graph> roundTripAndClone(final Graph graph) throws Exception {
        final var pair = CppDeclarationTest.roundTrip(graph);
        final var clone = Graph.builder().setRoot(TreeCloner.clone(graph.root())).create();
        assertNotSame(graph.root(), clone.root());
        assertEquals(GraphSerializer.serialize(graph), GraphSerializer.serialize(clone));
        return List.of(pair.getFirst(), pair.getLast(), clone);
    }

    private static void assertSyntaxOnly(final Graph graph) {
        assertEquals(graph.treeNodes(), graph.nodes());
        assertTrue(graph.nodes().stream().allMatch(node -> graph.edges(node).isEmpty()));
    }

    private static void assertRange(final StringSource source, final Node node, final String body) {
        final var fragment = node.fragment().orElseThrow();
        final int start = fragment.begin().offset();
        assertEquals(source.name(), fragment.source().name());
        assertEquals(body, source.text().substring(start, fragment.end().offset()));
        assertEquals(source.positionAt(start), fragment.begin());
        assertEquals(source.positionAt(start + body.length()), fragment.end());
    }
}
