/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.NodeReplacer;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.BooleanLiteral;
import com.kniazkov.cpg.tree.Call;
import com.kniazkov.cpg.tree.CharacterLiteral;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.FloatingLiteral;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringLiteral;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "2.13/1", title = "Literal Kinds")
class CppLiteralKindsStatementTest {
    private static final String ISSUE = "#define V 3.14\nint f() { log(42,'A',V,\"ok\",true); return 0; }\n";

    @Test
    void fiveKindsInOnePublicParseHaveOrderedValuesTypesAndOrigins() throws Exception {
        final String input = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/literals/literal-kinds.cpp"));
        assertEquals(ISSUE, input);
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("literal-kinds.cpp", input));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var call = call(graph.root());
                final var args = call.arguments();
                assertEquals(5, args.size());
                final var integer = assertInstanceOf(IntegerLiteral.class, args.get(0));
                final var character = assertInstanceOf(CharacterLiteral.class, args.get(1));
                final var floating = assertInstanceOf(FloatingLiteral.class, args.get(2));
                final var string = assertInstanceOf(StringLiteral.class, args.get(3));
                final var bool = assertInstanceOf(BooleanLiteral.class, args.get(4));
                assertEquals(BigInteger.valueOf(42), integer.exactValue());
                assertEquals(42, graph.property(integer, Properties.CONSTANT_VALUE).orElseThrow());
                assertEquals("A", character.decoded());
                assertEquals(BigInteger.valueOf(65), character.exactValue());
                assertEquals("ok", string.value());
                assertTrue(bool.value());
                assertTrue(graph.property(bool, Properties.BOOLEAN_CONSTANT_VALUE).orElseThrow());
                assertEquals(ComputedType.Kind.INT, kind(graph, integer));
                assertEquals(ComputedType.Kind.CHAR, kind(graph, character));
                assertEquals(ComputedType.Kind.DOUBLE, kind(graph, floating));
                assertEquals(ComputedType.Kind.BOOL, kind(graph, bool));
                CppPreprocessingNumberValueStatementTest.checkFloating(graph, floating);
                // The string is an array, never a numeric constant.
                CppStringArrayTest.array(graph, string, ComputedType.Kind.CHAR, 3);
                assertEquals(List.of(BigInteger.valueOf(111), BigInteger.valueOf(107), BigInteger.ZERO),
                    string.executionCodes().orElseThrow());
                assertTrue(graph.property(string, Properties.CONSTANT_VALUE).isEmpty());
                assertEquals(List.of("42", "'A'", "V", "\"ok\"", "true"),
                    args.stream().map(arg -> CppMacroArgumentCountStatementTest.text(input, arg)).toList());
                final var expansion = CppFunctionMacroExpansionStatementTest.only(graph, floating, Relation.HAS_MACRO_EXPANSION);
                final var emitted = CppFunctionMacroExpansionStatementTest.only(graph, expansion, Relation.HAS_MACRO_TOKEN);
                assertEquals("3.14", DirectiveLifecycleChecks.name(graph, emitted));
                final var origin = CppFunctionMacroExpansionStatementTest.only(graph, emitted, Relation.MACRO_TOKEN_ORIGIN);
                assertEquals("3.14", CppMacroArgumentCountStatementTest.text(input, origin));
                assertTrue(DirectiveLifecycleChecks.targets(graph, call, Relation.HAS_TYPE).isEmpty());
                assertTrue(graph.property(call, Properties.CONSTANT_VALUE).isEmpty());
                final var tail = returned(graph.root());
                assertEquals(0, tail.value());
                assertEquals(0, graph.property(tail, Properties.CONSTANT_VALUE).orElseThrow());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void exactCorpusVectorsRemainDistinctBeforeSemanticAnalysis() throws Exception {
        final String text = "int f() { log(42,'a',3.14,\"text\",true); return 0; }";
        final var config = ParserConfiguration.builder(Language.CPP03).syntaxOnly().build();
        try (var parser = new Parser(config)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(text));
            final var args = call(graph.root()).arguments();
            assertEquals(5, args.size());
            assertEquals(42, assertInstanceOf(IntegerLiteral.class, args.get(0)).value());
            assertEquals("a", assertInstanceOf(CharacterLiteral.class, args.get(1)).decoded());
            assertEquals("3.14", assertInstanceOf(FloatingLiteral.class, args.get(2)).spelling());
            assertEquals("text", assertInstanceOf(StringLiteral.class, args.get(3)).value());
            assertTrue(assertInstanceOf(BooleanLiteral.class, args.get(4)).value());
            for (final var arg : args) {
                assertTrue(DirectiveLifecycleChecks.targets(graph, arg, Relation.HAS_TYPE).isEmpty());
                assertTrue(graph.property(arg, Properties.CONSTANT_VALUE).isEmpty());
                assertTrue(graph.property(arg, Properties.FLOATING_CONSTANT_COEFFICIENT).isEmpty());
                assertTrue(graph.property(arg, Properties.BOOLEAN_CONSTANT_VALUE).isEmpty());
            }
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        }
    }

    @Test
    void replaceOneArgumentRebuildsOnlyItsAncestorsWithoutChangingOriginalGraph() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(ISSUE);
            final var old = graph.root();
            final var oldCall = call(old);
            final var arguments = oldCall.arguments();
            final var original = assertInstanceOf(BooleanLiteral.class, arguments.getLast());
            final var replacement = new BooleanLiteral(original.fragment().orElseThrow(), false);
            final var rebuilt = NodeReplacer.replace(old, Map.of(original, replacement)).orElseThrow();
            assertNotSame(old, rebuilt);
            final var newCall = call(rebuilt);
            assertNotSame(oldCall, newCall);
            assertEquals(5, newCall.arguments().size());
            for (int i = 0; i < 4; i++) {
                assertSame(arguments.get(i), newCall.arguments().get(i));
            }
            assertSame(replacement, newCall.arguments().getLast());
            assertFalse(replacement.value());
            assertSame(original, oldCall.arguments().getLast());
            assertTrue(original.value());
            assertTrue(graph.property(original, Properties.BOOLEAN_CONSTANT_VALUE).orElseThrow());
            assertSame(returned(old), returned(rebuilt));
            assertEquals(ComputedType.Kind.BOOL, kind(graph, original));
            assertThrows(UnsupportedOperationException.class, () -> oldCall.arguments().set(4, replacement));
        }
    }

    static ComputedType.Kind kind(final Graph graph, final Node node) {
        return assertInstanceOf(ComputedType.class,
            CppFunctionMacroExpansionStatementTest.only(graph, node, Relation.HAS_TYPE)).kind();
    }

    private static Call call(final Node root) {
        final var fn = assertInstanceOf(TranslationUnit.class, root).functions().getFirst();
        return assertInstanceOf(Call.class, assertInstanceOf(ExpressionStatement.class,
            fn.body().statements().getFirst()).expression().orElseThrow());
    }

    private static IntegerLiteral returned(final Node root) {
        final var fn = assertInstanceOf(TranslationUnit.class, root).functions().getFirst();
        return assertInstanceOf(IntegerLiteral.class, assertInstanceOf(Return.class,
            fn.body().statements().getLast()).expression().orElseThrow());
    }
}
