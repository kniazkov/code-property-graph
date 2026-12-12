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
import com.kniazkov.cpg.algorithms.NodeReplacer;
import com.kniazkov.cpg.algorithms.TreeCloner;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.ErrorExpression;
import com.kniazkov.cpg.tree.ErrorStatement;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.ExpressionType;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.If;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StatementType;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.SyntaxError;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(10)
class CppRecoveryTest {

    @Test
    void missingOperandIsZeroWidthAndTreeKeepsTheFollowingReturn() throws Exception {
        final var source = source("int f() { int value = 1 + ; return value; }");
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var graph = parser.parse(source);
            for (final var candidate : roundTripAndClone(graph)) {
                final var statements = CppDeclarationTest.statements(candidate);
                assertEquals(2, statements.size());
                final var declaration = assertInstanceOf(Declaration.class, statements.getFirst());
                final var addition = assertInstanceOf(Addition.class,
                    declaration.declarators().getFirst().initializer().orElseThrow());
                assertEquals(1, assertInstanceOf(IntegerLiteral.class, addition.left()).value());

                final var error = assertInstanceOf(ErrorExpression.class, addition.right());
                assertTrue(error.type().isSubtypeOf(ExpressionType.INSTANCE));
                assertEquals(List.of(error), addition.children(Identifiers.RIGHT));
                assertSame(addition, candidate.parent(error).orElseThrow());
                final int delimiter = source.text().indexOf(';');
                assertError(source, error, "missingExpression", List.of("SEMICOLON"), delimiter, delimiter);
                assertEquals(List.of(error), errors(candidate));
                assertTrue(candidate.nodes().stream().allMatch(node -> candidate.edges(node).isEmpty()));

                final var returning = assertInstanceOf(Return.class, statements.getLast());
                assertEquals("value", assertInstanceOf(Variable.class, returning.expression().orElseThrow()).name());
            }
        }
    }

    @Test
    void skipsOnlyBrokenStatementTextWhileKeepingNestedBracesElseAndFollowingFunctions() throws Exception {
        final var source = source("""
            int f() {
                if (ready) {
                    int x = 1 + ;
                    int bad(7, 8);
                    return 1;
                } else {
                    int y,
                }
                @;
                return 3;
            }
            int done() { return 8; }
            """);
        try (var parser = CppDeclarationTest.syntaxParser()) {
            for (final var graph : roundTripAndClone(parser.parse(source))) {
                final var root = assertInstanceOf(TranslationUnit.class, graph.root());
                assertEquals(List.of("f", "done"), root.functions().stream().map(function -> function.name()).toList());
                final var body = root.functions().getFirst().body().statements();
                assertEquals(3, body.size());
                final var branch = assertInstanceOf(If.class, body.getFirst());
                final var thenBlock = assertInstanceOf(Block.class, branch.thenBranch());
                assertEquals(3, thenBlock.statements().size());
                assertInstanceOf(Declaration.class, thenBlock.statements().getFirst());
                final var broken = assertInstanceOf(ErrorStatement.class, thenBlock.statements().get(1));
                assertTrue(broken.type().isSubtypeOf(StatementType.INSTANCE));
                assertSame(thenBlock, graph.parent(broken).orElseThrow());
                assertErrorText(source, broken, "expectedToken", List.of("SEMICOLON", "LEFT_PAREN"), "int bad(7, 8);");
                assertInstanceOf(Return.class, thenBlock.statements().getLast());

                final var elseBlock = assertInstanceOf(Block.class, branch.elseBranch().orElseThrow());
                final var dangling = assertInstanceOf(ErrorStatement.class, elseBlock.statements().getFirst());
                assertErrorText(source, dangling, "expectedToken", List.of("IDENTIFIER", "RIGHT_BRACE"), "int y,");
                final var unknown = assertInstanceOf(ErrorStatement.class, body.get(1));
                assertErrorText(source, unknown, "lexicalError", List.of("UNKNOWN_SYMBOL"), "@;");
                assertInstanceOf(Return.class, body.getLast());
                assertEquals(4, errors(graph).size());
            }
        }
    }

    @Test
    void missingArgumentAndMissingThenBranchLeaveTheirDelimitersToTheCaller() {
        final var source = source("int f() { if (ready) else run(1,); return 0; }");
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var graph = parser.parse(source);
            final var body = CppDeclarationTest.statements(graph);
            final var branch = assertInstanceOf(If.class, body.getFirst());
            final var missingBranch = assertInstanceOf(ErrorStatement.class, branch.thenBranch());
            final int elseStart = source.text().indexOf("else");
            assertError(source, missingBranch, "expectedToken", List.of("expression", "ELSE"), elseStart, elseStart);
            final var alternative = assertInstanceOf(ExpressionStatement.class, branch.elseBranch().orElseThrow());
            final var call = assertInstanceOf(NamedCall.class, alternative.expression().orElseThrow());
            final var argument = assertInstanceOf(ErrorExpression.class, call.arguments().getLast());
            final int close = source.text().indexOf(",)") + 1;
            assertError(source, argument, "missingExpression", List.of("RIGHT_PAREN"), close, close);
            assertInstanceOf(Return.class, body.getLast());
            assertEquals(2, errors(graph).size());
        }
    }

    @Test
    void brokenForHeaderDoesNotSplitAtItsSemicolonsAndMissingTerminatorKeepsReturn() {
        final String brokenLoop = "for (int i + 0; i <= 3; ++i) work();";
        final var source = source("int f() { " + brokenLoop + " int x = 1 return 2; }");
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var graph = parser.parse(source);
            final var body = CppDeclarationTest.statements(graph);
            assertEquals(3, body.size());
            final var loop = assertInstanceOf(ErrorStatement.class, body.getFirst());
            assertErrorText(source, loop, "expectedToken", List.of("SEMICOLON", "PLUS"), brokenLoop);
            final var initializer = assertInstanceOf(ErrorStatement.class, body.get(1));
            assertErrorText(source, initializer, "expectedToken", List.of("SEMICOLON", "RETURN"), "int x = 1");
            final var returning = assertInstanceOf(Return.class, body.getLast());
            assertEquals(2, assertInstanceOf(IntegerLiteral.class, returning.expression().orElseThrow()).value());
            assertEquals(2, errors(graph).size());
        }
    }

    @Test
    void stickyEofDoesNotLoseAnEarlierReturnOrRepeatTerminalErrors() throws Exception {
        final var incomplete = source("int f() { { return 1; int x = 1 +");
        final var missingBraces = source("int f() { { return 1;");
        final var comment = source("int f() { return 1; /* open comment");
        try (var parser = CppDeclarationTest.syntaxParser()) {
            for (final var graph : roundTripAndClone(parser.parse(incomplete))) {
                final var nested = assertInstanceOf(Block.class, CppDeclarationTest.statements(graph).getFirst());
                assertInstanceOf(Return.class, nested.statements().getFirst());
                final var error = assertInstanceOf(ErrorStatement.class, nested.statements().getLast());
                assertErrorText(incomplete, error, "expectedToken", List.of("SEMICOLON", "EOF"), "int x = 1 +");
                assertEquals(List.of(error), errors(graph));
            }
            final var braceError = assertInstanceOf(ErrorStatement.class, errors(parser.parse(missingBraces)).getFirst());
            final int end = missingBraces.text().length();
            assertError(missingBraces, braceError, "expectedToken", List.of("RIGHT_BRACE", "EOF"), end, end);
            assertEquals(1, errors(parser.parse(missingBraces)).size());

            final var commentGraph = parser.parse(comment);
            final var commentError = assertInstanceOf(ErrorStatement.class, errors(commentGraph).getFirst());
            assertErrorText(comment, commentError, "lexicalError",
                List.of("UNTERMINATED_BLOCK_COMMENT"), "/* open comment");
            assertEquals(1, errors(commentGraph).size());
        }
    }

    @Test
    void errorParametersStayOrderedAndImmutableWithReplacementAndJson() throws Exception {
        final var source = source("0");
        final var parameters = new ArrayList<>(List.of("expected \"operand\"", "", "\u2603\n"));
        final var error = new ErrorExpression(source.fragment(0, 1), "testError", parameters);
        parameters.clear();
        final var addition = new Addition(source.fragment(0, 1), error, new IntegerLiteral(null, 2));
        final var changed = assertInstanceOf(Addition.class,
            NodeReplacer.replace(addition, Map.of(addition.right(), new IntegerLiteral(null, 3))).orElseThrow());
        assertSame(error, changed.left());

        final var graph = Graph.builder().setRoot(changed).create();
        for (final var candidate : roundTripAndClone(graph)) {
            final var actual = assertInstanceOf(ErrorExpression.class, ((Addition) candidate.root()).left());
            assertError(source, actual, "testError", List.of("expected \"operand\"", "", "\u2603\n"), 0, 1);
            assertThrows(UnsupportedOperationException.class, actual.parameters()::clear);
        }
    }

    private static StringSource source(final String text) {
        return new StringSource("recovery.cpp", text);
    }

    private static List<SyntaxError> errors(final Graph graph) {
        return graph.treeNodes().stream().filter(SyntaxError.class::isInstance).map(SyntaxError.class::cast).toList();
    }

    private static List<Graph> roundTripAndClone(final Graph graph) throws Exception {
        final var pair = CppDeclarationTest.roundTrip(graph);
        final Node cloned = TreeCloner.clone(graph.root());
        assertNotSame(graph.root(), cloned);
        final var clone = Graph.builder().setRoot(cloned).create();
        assertEquals(GraphSerializer.serialize(graph), GraphSerializer.serialize(clone));
        return List.of(pair.getFirst(), pair.getLast(), clone);
    }

    private static void assertErrorText(final StringSource source, final SyntaxError error,
                                        final String code, final List<String> parameters, final String text) {
        final int start = source.text().indexOf(text);
        assertTrue(start >= 0);
        assertError(source, error, code, parameters, start, start + text.length());
    }

    private static void assertError(final StringSource source, final SyntaxError error,
                                    final String code, final List<String> parameters, final int start, final int end) {
        assertEquals(code, error.code());
        assertEquals(parameters, error.parameters());
        final var fragment = error.fragment().orElseThrow();
        assertEquals(source.name(), fragment.source().name());
        assertEquals(source.positionAt(start), fragment.begin());
        assertEquals(source.positionAt(end), fragment.end());
    }
}
