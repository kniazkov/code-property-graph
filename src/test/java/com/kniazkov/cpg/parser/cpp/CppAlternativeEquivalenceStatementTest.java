/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.tree.BinaryOperator;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.LogicalAnd;
import com.kniazkov.cpg.tree.LogicalOr;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringLiteral;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "2.5/2", title = "Alternative Tokens Behave Like Primary Tokens", missing = {
    "Ordinary-expression nodes and results for ! and ~ (task #526)",
    "Ordinary-expression nodes and results for &, |, ^ and != (task #527)",
    "Ordinary-expression nodes, type and assignment effects for &=, |= and ^= (after task #445)",
    "Ordinary Boolean literal semantics for the corpus vector true and not false (task #335)"
})
class CppAlternativeEquivalenceStatementTest {
    @Test
    void exactIssueFixtureMatchesPrimaryLogicalAndTreeWithWrittenRanges() throws Exception {
        final String text = Files.readString(Path.of(
            "src/test/resources/fixtures/cpp/03/lexical/keywords/alternative-example.cpp"));
        assertEquals("int f(int x) <% return x and x; %>\n", text);
        final var alternative = new StringSource("alternative.cpp", text);
        final var primary = new StringSource("primary.cpp", "int f(int x) { return x && x; }\n");
        try (var parser = new Parser(Language.CPP03)) {
            for (final var source : List.of(alternative, primary)) {
                final var graph = parser.parse(source);
                final String open = source == alternative ? "<%" : "{";
                final String close = source == alternative ? "%>" : "}";
                final String operator = source == alternative ? "and" : "&&";
                final String expression = "x " + operator + " x";
                for (final var result : List.of(graph, DirectiveLifecycleChecks.roundTrip(graph))) {
                    final var f = assertInstanceOf(TranslationUnit.class, result.root()).functions().getFirst();
                    final var parameter = f.parameters().getFirst();
                    final var body = f.body();
                    final var returned = assertInstanceOf(Return.class, body.statements().getFirst());
                    final var and = assertInstanceOf(LogicalAnd.class, returned.expression().orElseThrow());
                    final var left = assertInstanceOf(Variable.class, and.left());
                    final var right = assertInstanceOf(Variable.class, and.right());
                    assertEquals("x", left.name());
                    assertEquals("x", right.name());
                    assertSame(parameter, only(result, left, Relation.REFERS_TO));
                    assertSame(parameter, only(result, right, Relation.REFERS_TO));
                    assertEquals(ComputedType.Kind.BOOL,
                        assertInstanceOf(ComputedType.class, only(result, and, Relation.HAS_TYPE)).kind());
                    assertEquals(1, body.statements().size());
                    assertTrue(DiagnosticCollector.collect(result).isEmpty());
                    assertRange(source, and, expression);
                    assertRange(source, body, open + " return " + expression + "; " + close);
                    assertRange(source, returned, "return " + expression + ";");
                    if (result == graph) {
                        assertEquals(expression, and.fragment().orElseThrow().source().text(and.fragment().orElseThrow()));
                        assertEquals(open + " return " + expression + "; " + close,
                            body.fragment().orElseThrow().source().text(body.fragment().orElseThrow()));
                    }
                }
            }
        }
    }

    @Test
    void directAndGeneratedLogicalOperatorsAndDigraphBlockHaveSameSemanticNodes() throws Exception {
        final var sources = List.of(
            new StringSource("or.cpp", "int f(int x) <% return x or x; %>\n"),
            new StringSource("or-primary.cpp", "int f(int x) { return x || x; }\n"),
            new StringSource("generated.cpp", "#define OPEN <%\n#define OP or\n#define CLOSE %>\n"
                + "int f(int x) OPEN return x OP x; CLOSE\n"));
        try (var parser = new Parser(Language.CPP03)) {
            for (final var source : sources) {
                final var original = parser.parse(source);
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var f = assertInstanceOf(TranslationUnit.class, graph.root()).functions().getFirst();
                    final var expression = assertInstanceOf(LogicalOr.class,
                        assertInstanceOf(Return.class, f.body().statements().getFirst()).expression().orElseThrow());
                    final BinaryOperator operator = expression;
                    assertSame(f.parameters().getFirst(), only(graph, operator.left(), Relation.REFERS_TO));
                    assertSame(f.parameters().getFirst(), only(graph, operator.right(), Relation.REFERS_TO));
                    assertEquals(ComputedType.Kind.BOOL,
                        assertInstanceOf(ComputedType.class, only(graph, expression, Relation.HAS_TYPE)).kind());
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                    if (source.name().equals("generated.cpp")) {
                        assertRange(source, expression, "x OP x");
                        assertRange(source, f.body(), "OPEN return x OP x; CLOSE");
                        final var expansions = DirectiveLifecycleChecks.targets(graph, expression, Relation.HAS_MACRO_EXPANSION);
                        assertTrue(expansions.stream().anyMatch(node ->
                            DirectiveLifecycleChecks.name(graph, node).equals("OP")));
                        final var expansion = expansions.stream().filter(node ->
                            DirectiveLifecycleChecks.name(graph, node).equals("OP")).findFirst().orElseThrow();
                        assertEquals("or", DirectiveLifecycleChecks.name(graph, only(graph, expansion, Relation.HAS_MACRO_TOKEN)));
                    }
                }
            }
        }
    }

    @Test
    void thePreprocessorPreservesRawStringizedSpellingAndDigraphPaste() throws Exception {
        final var source = new StringSource("raw.cpp", "%:define STR(x) %: x\n%:define CAT(a,b) a %:%: b\n"
            + "int f() <% STR(<:); STR([); STR(and); STR(&&); CAT(an,d); return 3; %>\n");
        final var scan = CppPreprocessor.scan(source);
        assertTrue(scan.reports().isEmpty());
        assertEquals(List.of("\"<:\"", "\"[\"", "\"and\"", "\"&&\"", "and"), scan.expansions().stream()
            .map(expansion -> expansion.tokens().getFirst().spelling()).toList());
        assertEquals(CppToken.Kind.AND_AND, scan.expansions().getLast().tokens().getFirst().kind());
        // The final bare && has no operand. That later grammar failure does not invalidate the pasted token.
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var result : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var f = assertInstanceOf(TranslationUnit.class, result.root()).functions().getFirst();
                final var statements = f.body().statements();
                for (int index = 0; index < 4; index++) {
                    final var literal = assertInstanceOf(StringLiteral.class,
                        assertInstanceOf(com.kniazkov.cpg.tree.ExpressionStatement.class,
                            statements.get(index)).expression().orElseThrow());
                    assertEquals(List.of("<:", "[", "and", "&&").get(index), literal.value());
                    final var trace = only(result, literal, Relation.HAS_MACRO_EXPANSION);
                    assertEquals(scan.expansions().get(index).tokens().getFirst().spelling(),
                        DirectiveLifecycleChecks.name(result, only(result, trace, Relation.HAS_MACRO_TOKEN)));
                }
                assertEquals(1, DiagnosticCollector.collect(result).size());
                final var diagnostic = DiagnosticCollector.collect(result).getFirst();
                assertEquals(Diagnostic.Phase.SYNTAX, diagnostic.phase());
                assertEquals("expectedToken", diagnostic.code());
                assertEquals(3, assertInstanceOf(IntegerLiteral.class,
                    assertInstanceOf(Return.class, statements.getLast()).expression().orElseThrow()).value());
            }
        }
    }

    @Test
    void corpusBooleanVectorAndAllSupportedAlternativeArithmeticInIfUseExistingSemantics() throws Exception {
        final var source = new StringSource("condition.cpp",
            "#if true and not false and (6 bitand 3) == 2 and (4 bitor 1) == 5 and (5 xor 3) == 6 "
            + "and compl 0 not_eq 0 or false\nint f() { return 7; }\n#endif\n");
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            for (final var result : List.of(graph, DirectiveLifecycleChecks.roundTrip(graph))) {
                assertTrue(DiagnosticCollector.collect(result).isEmpty());
                final var functions = assertInstanceOf(TranslationUnit.class, result.root()).functions();
                assertEquals(1, functions.size());
                assertEquals(7, assertInstanceOf(IntegerLiteral.class,
                    assertInstanceOf(Return.class, functions.getFirst().body().statements().getFirst())
                        .expression().orElseThrow()).value());
            }
        }
    }

    @Test
    void unsupportedPrimaryOperatorsHaveSameGrammarBoundaryNotFalseLexicalErrors() {
        try (var parser = new Parser(Language.CPP03)) {
            for (final var pair : CppAlternativeTokenCases.PAIRS.stream()
                .filter(pair -> List.of("not", "compl", "bitand", "bitor", "xor", "not_eq", "and_eq", "or_eq", "xor_eq")
                    .contains(pair.alternative())).toList()) {
                for (final String spelling : List.of(pair.alternative(), pair.primary())) {
                    final String expression = List.of("not", "compl").contains(pair.alternative())
                        ? spelling + " x" : "x " + spelling + " x";
                    final var source = new StringSource("unsupported.cpp",
                        "int f(int x) { " + expression + "; return 3; }\n");
                    final var lexed = CppLexer.lex(source);
                    assertTrue(lexed.diagnostics().isEmpty());
                    assertTrue(lexed.tokens().stream().anyMatch(token ->
                        token.kind() == pair.kind() && token.spelling().equals(spelling)));
                    final var graph = parser.parse(source);
                    final var diagnostic = DiagnosticCollector.collect(graph).getFirst();
                    assertEquals(Diagnostic.Phase.SYNTAX, diagnostic.phase());
                    assertEquals("expectedToken", diagnostic.code());
                    final var f = assertInstanceOf(TranslationUnit.class, graph.root()).functions().getFirst();
                    assertEquals(3, assertInstanceOf(IntegerLiteral.class,
                        assertInstanceOf(Return.class, f.body().statements().getLast()).expression().orElseThrow()).value());
                }
            }
        }
    }

    private static void assertRange(final StringSource source, final Node node, final String written) {
        final int begin = source.text().indexOf(written);
        assertTrue(begin >= 0, written);
        final var range = node.fragment().orElseThrow();
        assertEquals(source.positionAt(begin), range.begin());
        assertEquals(source.positionAt(begin + written.length()), range.end());
        assertEquals(source.name(), range.source().name());
    }

    private static Node only(final Graph graph, final Node node, final Relation relation) {
        final var targets = DirectiveLifecycleChecks.targets(graph, node, relation);
        assertEquals(1, targets.size(), relation.name());
        return targets.getFirst();
    }
    @Test
    void directArraySuffixAndIndependentType() throws Exception {
        new CppArrayDeclaratorTest().sharedSpecifiersAndDigraphSuffixesPreserveIndependentDeclarators();
    }

    @Test
    void subscriptPreservesExactElementTypeAndWrittenContext() throws Exception {
        new CppSubscriptTest().digraphConstAndPointerElementsRetainTypeButNoFabricatedIndexedWrite();
    }

}
