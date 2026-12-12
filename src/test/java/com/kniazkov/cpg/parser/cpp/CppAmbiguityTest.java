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
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.algorithms.TreeCloner;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.ErrorExpression;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Multiplication;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StatementType;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.SyntaxError;
import com.kniazkov.cpg.tree.Variable;
import com.kniazkov.cpg.tree.cpp.AmbiguousStatement;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(10)
class CppAmbiguityTest {

    @Test
    void twoIndependentAlternativesShareOnlyCoordinatesEvenAfterJsonAndCloning() throws Exception {
        final var source = source("T * x;\r\nreturn 1;");
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var parsed = parser.parse(source);
            final var pair = CppDeclarationTest.roundTrip(parsed);
            final var clone = Graph.builder().setRoot(TreeCloner.clone(parsed.root())).create();
            assertNotSame(parsed.root(), clone.root());
            assertEquals(GraphSerializer.serialize(parsed), GraphSerializer.serialize(clone));
            for (final var graph : List.of(pair.getFirst(), pair.getLast(), clone)) {
                final var body = CppDeclarationTest.statements(graph);
                assertEquals(2, body.size());
                final var choice = assertInstanceOf(AmbiguousStatement.class, body.getFirst());
                final var declaration = choice.declaration();
                final var expression = choice.expression();
                assertTrue(choice.type().isSubtypeOf(StatementType.INSTANCE));
                assertEquals(Identifiers.CPP_AMBIGUOUS_STATEMENT, choice.type().name());
                assertEquals(List.of(declaration, expression), choice.alternatives());
                assertEquals(List.of(declaration), choice.children(Identifiers.DECLARATION));
                assertEquals(List.of(expression), choice.children(Identifiers.EXPRESSION_STATEMENT));
                assertSame(choice, graph.parent(declaration).orElseThrow());
                assertSame(choice, graph.parent(expression).orElseThrow());

                assertEquals("T", declaration.typeName());
                final var declarator = declaration.declarators().getFirst();
                assertEquals("x", declarator.name());
                assertEquals(1, declarator.pointers().size());
                final var multiply = assertInstanceOf(Multiplication.class, expression.expression().orElseThrow());
                assertEquals("T", assertInstanceOf(Variable.class, multiply.left()).name());
                assertEquals("x", assertInstanceOf(Variable.class, multiply.right()).name());

                assertRange(source, choice, "T * x;");
                assertEquals(choice.fragment(), declaration.fragment());
                assertEquals(choice.fragment(), expression.fragment());
                assertRange(source, multiply, "T * x");
                assertTrue(identityNodes(declaration).stream().noneMatch(identityNodes(expression)::contains));

                final var returning = assertInstanceOf(Return.class, body.getLast());
                assertEquals(1, assertInstanceOf(IntegerLiteral.class, returning.expression().orElseThrow()).value());
                assertRange(source, returning, "return 1;");
                assertTrue(graph.nodes().stream().allMatch(node -> graph.edges(node).isEmpty()));
            }
        }
    }

    @Test
    void failedProbesDoNotLeaveDiagnosticsOrChangeTheCommittedCursor() {
        final var source = source("a * b + c; T * const x; int *p; return 2;");
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var graph = parser.parse(source);
            final var body = CppDeclarationTest.statements(graph);
            assertEquals(4, body.size());
            final var expression = assertInstanceOf(ExpressionStatement.class, body.getFirst());
            final var sum = assertInstanceOf(Addition.class, expression.expression().orElseThrow());
            assertInstanceOf(Multiplication.class, sum.left());
            assertRange(source, expression, "a * b + c;");
            final var namedPointer = assertInstanceOf(Declaration.class, body.get(1));
            assertTrue(namedPointer.declarators().getFirst().pointers().getFirst().isConst());
            assertRange(source, namedPointer, "T * const x;");
            final var builtinPointer = assertInstanceOf(Declaration.class, body.get(2));
            assertEquals("int", builtinPointer.typeName());
            assertEquals("p", builtinPointer.declarators().getFirst().name());
            assertRange(source, builtinPointer, "int *p;");
            assertRange(source, assertInstanceOf(Return.class, body.getLast()), "return 2;");
            assertTrue(graph.treeNodes().stream().noneMatch(node ->
                node instanceof SyntaxError || node instanceof AmbiguousStatement));
        }
    }

    @Test
    void failedBranchesRecoverOnceAndPreserveTheNextStatement() {
        final var source = source("T * ; return 2;");
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var graph = parser.parse(source);
            final var statements = CppDeclarationTest.statements(graph);
            final var expression = assertInstanceOf(ExpressionStatement.class, statements.getFirst());
            final var multiply = assertInstanceOf(Multiplication.class, expression.expression().orElseThrow());
            final var error = assertInstanceOf(ErrorExpression.class, multiply.right());
            final int delimiter = source.text().indexOf(';');
            assertEquals(source.fragment(delimiter, delimiter), error.fragment().orElseThrow());
            assertEquals(List.of(error), graph.treeNodes().stream().filter(SyntaxError.class::isInstance).toList());
            assertRange(source, assertInstanceOf(Return.class, statements.getLast()), "return 2;");
        }
    }

    @Test
    void typedefFlagSurvivesJsonWithoutChoosingAnAlternative() throws Exception {
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var source = source("typedef int T; T * x; { int T, x; T * x; }");
            for (final var graph : CppDeclarationTest.roundTrip(parser.parse(source))) {
                final var statements = CppDeclarationTest.statements(graph);
                final var alias = assertInstanceOf(Declaration.class, statements.getFirst());
                assertTrue(alias.isTypedef());
                assertEquals(true, alias.property(Properties.TYPEDEF).orElseThrow());
                assertEquals("int", alias.typeName());
                assertEquals("T", alias.declarators().getFirst().name());
                assertRange(source, alias, "typedef int T;");
                assertInstanceOf(AmbiguousStatement.class, statements.get(1));
                final var inner = assertInstanceOf(Block.class, statements.getLast());
                assertInstanceOf(AmbiguousStatement.class, inner.statements().getLast());
            }
        }
    }

    @Test
    void independentAmbiguitiesGrowLinearlyRatherThanCombiningAcrossStatements() {
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final int base = parser.parse(source("")).treeNodes().size();
            final int count = 96;
            final var single = parser.parse(source("T * x;\n".repeat(count)));
            final var doubled = parser.parse(source("T * x;\n".repeat(2 * count)));
            assertEquals(count, CppDeclarationTest.statements(single).size());
            assertEquals(2L * count, doubled.treeNodes().stream().filter(AmbiguousStatement.class::isInstance).count());
            assertEquals(2 * (single.treeNodes().size() - base), doubled.treeNodes().size() - base);
            assertTrue(doubled.treeNodes().size() < base + 20 * (2 * count));
            assertEquals(doubled.treeNodes().size(), identityNodes(doubled.root()).size());
        }
    }

    private static Set<Node> identityNodes(final Node root) {
        final Set<Node> nodes = Collections.newSetFromMap(new IdentityHashMap<>());
        final var pending = new ArrayDeque<Node>();
        pending.push(root);
        while (!pending.isEmpty()) {
            final Node node = pending.pop();
            assertTrue(nodes.add(node), "Each structural occurrence must have its own node");
            node.type().children().forEach(role -> pending.addAll(node.children(role.tag())));
        }
        return nodes;
    }

    private static StringSource source(final String body) {
        return new StringSource("ambiguity.cpp", "int f() { " + body + " }");
    }

    private static void assertRange(final StringSource source, final Node node, final String text) {
        final var fragment = node.fragment().orElseThrow();
        final int start = fragment.begin().offset();
        assertEquals(source.name(), fragment.source().name());
        assertEquals(text, source.text().substring(start, fragment.end().offset()));
        assertEquals(source.positionAt(start), fragment.begin());
        assertEquals(source.positionAt(start + text.length()), fragment.end());
    }
}
