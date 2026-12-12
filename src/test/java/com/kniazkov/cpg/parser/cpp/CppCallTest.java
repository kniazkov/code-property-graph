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
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.tree.CallType;
import com.kniazkov.cpg.tree.Dereference;
import com.kniazkov.cpg.tree.Expression;
import com.kniazkov.cpg.tree.ExpressionCall;
import com.kniazkov.cpg.tree.ExpressionType;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Grouping;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.MemberAccess;
import com.kniazkov.cpg.tree.MemberAccessKind;
import com.kniazkov.cpg.tree.MemberCall;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.Variable;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(10)
class CppCallTest {

    @Test
    void namedCallKeepsItsWrittenNameAndArgumentsInOrder() throws Exception {
        final var source = source("f(1, x)");
        try (var parser = CppDeclarationTest.syntaxParser()) {
            for (final var graph : CppDeclarationTest.roundTrip(parser.parse(source))) {
                final var call = assertInstanceOf(NamedCall.class, expression(graph));
                assertEquals("f", call.name());
                assertTrue(call.type().isSubtypeOf(CallType.INSTANCE));
                assertTrue(call.type().isSubtypeOf(ExpressionType.INSTANCE));
                assertEquals(call.arguments(), call.children(Identifiers.ARGUMENT));
                final var arguments = call.arguments();
                assertEquals(2, arguments.size());
                assertEquals(1, assertInstanceOf(IntegerLiteral.class, arguments.getFirst()).value());
                assertEquals("x", assertInstanceOf(Variable.class, arguments.getLast()).name());
                assertSame(call, graph.parent(arguments.getFirst()).orElseThrow());
                assertRange(source, call, "f(1, x)");
                assertRange(source, arguments.getFirst(), "1");
                assertRange(source, arguments.getLast(), "x");
                assertThrows(UnsupportedOperationException.class, arguments::clear);
            }
        }
    }

    @Test
    void memberCallKeepsReceiverAccessSpellingAndPossiblyEmptyArguments() throws Exception {
        try (var parser = CppDeclarationTest.syntaxParser()) {
            for (final String written : List.of("c.add(i)", "c.get()", "p->f()")) {
                final var source = source(written);
                for (final var graph : CppDeclarationTest.roundTrip(parser.parse(source))) {
                    final var call = assertInstanceOf(MemberCall.class, expression(graph));
                    final boolean arrow = written.startsWith("p");
                    final String receiver = arrow ? "p" : "c";
                    final String member = arrow ? "f" : written.startsWith("c.add") ? "add" : "get";
                    assertEquals(member, call.name());
                    assertEquals(arrow ? MemberAccessKind.ARROW : MemberAccessKind.DOT, call.access());
                    assertEquals(receiver, assertInstanceOf(Variable.class, call.receiver()).name());
                    assertEquals(List.of(call.receiver()), call.children(Identifiers.RECEIVER));
                    assertEquals(call.arguments(), call.children(Identifiers.ARGUMENT));
                    assertTrue(call.type().isSubtypeOf(CallType.INSTANCE));
                    assertRange(source, call, written);
                    assertRange(source, call.receiver(), receiver);
                    if (member.equals("add")) {
                        assertEquals(1, call.arguments().size());
                        final var argument = assertInstanceOf(Variable.class, call.arguments().getFirst());
                        assertEquals("i", argument.name());
                        assertRange(source, argument, "i");
                    } else {
                        assertTrue(call.arguments().isEmpty());
                    }
                }
            }
        }
    }

    @Test
    void expressionCallsPreserveCalleeGroupingAndNestedPostfixStructure() throws Exception {
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var indirect = source("(*fp)(x)");
            for (final var graph : CppDeclarationTest.roundTrip(parser.parse(indirect))) {
                final var call = assertInstanceOf(ExpressionCall.class, expression(graph));
                final var callee = assertInstanceOf(Grouping.class, call.callee());
                final var dereference = assertInstanceOf(Dereference.class, callee.expression());
                assertEquals("fp", assertInstanceOf(Variable.class, dereference.operand()).name());
                assertEquals(List.of(callee), call.children(Identifiers.CALLEE));
                assertTrue(call.type().isSubtypeOf(CallType.INSTANCE));
                assertRange(indirect, call, "(*fp)(x)");
                assertRange(indirect, callee, "(*fp)");
                assertRange(indirect, dereference, "*fp");
                assertRange(indirect, dereference.operand(), "fp");
                assertRange(indirect, call.arguments().getFirst(), "x");
            }

            final var chained = source("factory()(x)");
            final var call = assertInstanceOf(ExpressionCall.class, expression(parser.parse(chained)));
            final var factory = assertInstanceOf(NamedCall.class, call.callee());
            assertEquals("factory", factory.name());
            assertTrue(factory.arguments().isEmpty());
            assertRange(chained, call, "factory()(x)");
            assertRange(chained, factory, "factory()");

            final var nested = source("f(g(1))");
            final var outer = assertInstanceOf(NamedCall.class, expression(parser.parse(nested)));
            final var inner = assertInstanceOf(NamedCall.class, outer.arguments().getFirst());
            assertEquals("g", inner.name());
            assertRange(nested, outer, "f(g(1))");
            assertRange(nested, inner, "g(1)");
            assertRange(nested, inner.arguments().getFirst(), "1");
        }
    }

    @Test
    void unresolvedCallSurvivesJsonWithoutSyntheticNodesOrEdges() throws Exception {
        final var source = source("c.missing(i)");
        try (var parser = CppDeclarationTest.syntaxParser()) {
            for (final var graph : CppDeclarationTest.roundTrip(parser.parse(source))) {
                final var call = assertInstanceOf(MemberCall.class, expression(graph));
                assertEquals("missing", call.name());
                assertEquals("c", assertInstanceOf(Variable.class, call.receiver()).name());
                assertEquals("i", assertInstanceOf(Variable.class, call.arguments().getFirst()).name());
                assertEquals(graph.treeNodes(), graph.nodes());
                assertEquals(1, graph.nodes().stream().filter(Function.class::isInstance).count());
                assertTrue(graph.edges(call).isEmpty());
                assertRange(source, call, "c.missing(i)");
            }
        }
    }

    @Test
    void postfixBindsBeforePrefixAndPreservesEachPhysicalRangeInAChain() throws Exception {
        final var source = source("*head-\\\r\n>next.read( f(1), x )");
        try (var parser = CppDeclarationTest.syntaxParser()) {
            for (final var graph : CppDeclarationTest.roundTrip(parser.parse(source))) {
                final var dereference = assertInstanceOf(Dereference.class, expression(graph));
                final var call = assertInstanceOf(MemberCall.class, dereference.operand());
                final var selection = assertInstanceOf(MemberAccess.class, call.receiver());
                assertEquals(MemberAccessKind.DOT, call.access());
                assertEquals(MemberAccessKind.ARROW, selection.access());
                assertEquals("next", selection.name());
                assertRange(source, call, "head-\\\r\n>next.read( f(1), x )");
                assertRange(source, selection, "head-\\\r\n>next");
                assertRange(source, selection.receiver(), "head");
                assertRange(source, call.arguments().getFirst(), "f(1)");
                assertRange(source, call.arguments().getLast(), "x");
            }
        }
    }

    @Test
    void incompleteCallReportsTheTokenWhereParsingCannotContinue() {
        try (var parser = CppDeclarationTest.syntaxParser()) {
            for (final String written : List.of("f(1", "f(1,)", "c.")) {
                final var source = source(written);
                final var failure = assertThrows(CppParser.SyntaxException.class, () -> parser.parse(source));
                final int badOffset = written.equals("f(1,)") ? source.text().indexOf(",)") + 1
                    : source.text().indexOf(';');
                assertEquals(source.fragment(badOffset, badOffset + 1), failure.fragment());
            }
        }
    }

    static StringSource source(final String text) {
        return new StringSource("call.cpp", "int f() { return " + text + "; }");
    }

    static Expression expression(final Graph graph) {
        final var returning = assertInstanceOf(Return.class, CppDeclarationTest.statements(graph).getFirst());
        return returning.expression().orElseThrow();
    }

    private static void assertRange(final StringSource source, final Node node, final String body) {
        final var fragment = node.fragment().orElseThrow();
        assertEquals(source.name(), fragment.source().name());
        final int start = fragment.begin().offset();
        assertEquals(body, source.text().substring(start, fragment.end().offset()));
        assertEquals(source.positionAt(start), fragment.begin());
        assertEquals(source.positionAt(start + body.length()), fragment.end());
    }
}
