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
import com.kniazkov.cpg.parser.TranslationUnitOptions;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.ErrorExpression;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Negation;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "2.13.1/1", title = "Integer Literal Forms")
class CppIntegerLiteralFormsStatementTest {
    @Test
    void exactIssueFixtureKeepsThreeSpellingsWithSameMagnitudeAndIntAnalysisAfterJson() throws Exception {
        final String text = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/literals/integer-forms.cpp"));
        assertEquals("int f() { return 12 + 014 + 0xC; }\n", text);
        final var source = new StringSource("integer-forms.cpp", text);
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                final var f = assertInstanceOf(TranslationUnit.class, graph.root()).functions().getFirst();
                final var sum = assertInstanceOf(Addition.class, assertInstanceOf(Return.class,
                    f.body().statements().getFirst()).expression().orElseThrow());
                final var prefix = assertInstanceOf(Addition.class, sum.left());
                final var nodes = List.of(assertInstanceOf(IntegerLiteral.class, prefix.left()),
                    assertInstanceOf(IntegerLiteral.class, prefix.right()), assertInstanceOf(IntegerLiteral.class, sum.right()));
                final var spellings = List.of("12", "014", "0xC");
                assertEquals(spellings, nodes.stream().map(IntegerLiteral::spelling).toList());
                assertEquals(List.of(12, 12, 12), nodes.stream().map(IntegerLiteral::value).toList());
                assertEquals(List.of(CppIntegerLiteralForm.Base.DECIMAL, CppIntegerLiteralForm.Base.OCTAL,
                    CppIntegerLiteralForm.Base.HEXADECIMAL), nodes.stream()
                    .map(node -> CppIntegerLiteralForm.parse(node.spelling()).base()).toList());
                assertTrue(nodes.getFirst().property(IntegerLiteral.SPELLING).isEmpty());
                for (int i = 0; i < nodes.size(); i++) {
                    final var node = nodes.get(i);
                    assertEquals(BigInteger.valueOf(12), node.exactValue());
                    final var range = node.fragment().orElseThrow();
                    assertEquals(source.name(), range.source().name());
                    assertEquals(spellings.get(i), text.substring(range.begin().offset(), range.end().offset()));
                    assertEquals(12, graph.property(node, Properties.CONSTANT_VALUE).orElseThrow());
                    assertInt(graph, node);
                }
                assertEquals(36, graph.property(sum, Properties.CONSTANT_VALUE).orElseThrow());
            }
        }
    }

    @Test
    void allCxx03BasesAndSuffixPermutationsDecodeBeforeTargetTypeSelection() throws Exception {
        verifyEveryIntegerForm();
    }

    static void verifyEveryIntegerForm() throws Exception {
        final var bases = List.of("12", "014", "0xC", "0Xc");
        final var suffixes = List.of("", "u", "U", "l", "L", "ul", "uL", "Ul", "UL", "lu", "lU", "Lu", "LU");
        final var text = new StringBuilder();
        final var expected = new java.util.ArrayList<String>();
        for (final String base : bases) {
            for (final String suffix : suffixes) {
                final String spelling = base + suffix;
                text.append("int f").append(expected.size()).append("() { return ").append(spelling).append("; }\n");
                expected.add(spelling);
                // Each accepted form must begin as one preprocessing number before literal conversion.
                final var tokenSource = new StringSource(spelling);
                final var tokens = PreprocessingLexer.lex(tokenSource);
                assertEquals(2, tokens.size());
                assertEquals(PreprocessingLexer.Kind.NUMBER, tokens.getFirst().kind());
                assertEquals(spelling, tokens.getFirst().spelling());
                assertEquals(tokenSource.fragment(0, spelling.length()), tokens.getFirst().fragment());
                final var form = CppIntegerLiteralForm.parse(spelling);
                assertEquals(BigInteger.valueOf(12), form.magnitude());
                assertEquals(suffix.isEmpty() ? CppIntegerLiteralForm.Suffix.NONE
                    : suffix.length() == 2 ? CppIntegerLiteralForm.Suffix.UNSIGNED_LONG
                    : suffix.equalsIgnoreCase("u") ? CppIntegerLiteralForm.Suffix.UNSIGNED
                    : CppIntegerLiteralForm.Suffix.LONG, form.suffix());
            }
        }
        assertEquals(CppIntegerLiteralForm.Base.OCTAL, CppIntegerLiteralForm.parse("0").base());
        assertEquals(BigInteger.ZERO, CppIntegerLiteralForm.parse("0").magnitude());
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("suffix.cpp", text.toString()));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                final var functions = assertInstanceOf(TranslationUnit.class, graph.root()).functions();
                assertEquals(expected.size(), functions.size());
                for (int i = 0; i < functions.size(); i++) {
                    final var node = assertInstanceOf(IntegerLiteral.class, assertInstanceOf(Return.class,
                        functions.get(i).body().statements().getFirst()).expression().orElseThrow());
                    assertEquals(expected.get(i), node.spelling());
                    assertEquals(BigInteger.valueOf(12), node.exactValue());
                    if (CppIntegerLiteralForm.parse(node.spelling()).suffix() == CppIntegerLiteralForm.Suffix.NONE) {
                        assertInt(graph, node);
                        assertEquals(12, graph.property(node, Properties.CONSTANT_VALUE).orElseThrow());
                    } else {
                        assertSelectedWithoutConstant(graph, node, switch (CppIntegerLiteralForm.parse(node.spelling()).suffix()) {
                            case UNSIGNED -> ComputedType.Kind.UNSIGNED_INT;
                            case LONG -> ComputedType.Kind.LONG;
                            case UNSIGNED_LONG -> ComputedType.Kind.UNSIGNED_LONG;
                            default -> throw new AssertionError("Expected suffixed literal");
                        });
                    }
                }
            }
        }
    }

    @Test
    void invalidDigitsMissingHexDigitsAndRepeatedOrLaterEditionSuffixesRecoverWholeToken() throws Exception {
        final List<String> invalid = List.of("08", "09", "0x", "0X", "0xG", "12LL", "12uU", "12LuL", "12f", "0b1", "1Ex");
        final List<String> reasons = List.of("octalDigit", "octalDigit", "hexadecimalDigits", "hexadecimalDigits",
            "hexadecimalDigits", "integerSuffix", "integerSuffix", "integerSuffix", "integerSuffix", "integerSuffix", "integerSuffix");
        final var text = new StringBuilder();
        for (int i = 0; i < invalid.size(); i++) {
            text.append("int f").append(i).append("() { return ").append(invalid.get(i)).append("; }\n");
        }
        text.append("#define BROKEN 08\nint macro() { return BROKEN; }\nint tail() { return 3; }\n");
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("bad.cpp", text.toString()));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var findings = DiagnosticCollector.collect(graph);
                assertEquals(invalid.size() + 1, findings.size());
                final var functions = assertInstanceOf(TranslationUnit.class, graph.root()).functions();
                for (int i = 0; i < findings.size(); i++) {
                    final var diagnostic = findings.get(i);
                    assertEquals("invalidInteger", diagnostic.code());
                    assertEquals(List.of(i == invalid.size() ? "octalDigit" : reasons.get(i)), diagnostic.parameters());
                    final var error = assertInstanceOf(ErrorExpression.class, assertInstanceOf(Return.class,
                        functions.get(i).body().statements().getFirst()).expression().orElseThrow());
                    final var range = error.fragment().orElseThrow();
                    assertEquals(i == invalid.size() ? "BROKEN" : invalid.get(i), text.substring(range.begin().offset(), range.end().offset()));
                    assertEquals(range.begin(), diagnostic.fragment().orElseThrow().begin());
                    assertEquals(range.end(), diagnostic.fragment().orElseThrow().end());
                    assertTrue(graph.property(error, Properties.CONSTANT_VALUE).isEmpty());
                    assertTrue(DirectiveLifecycleChecks.targets(graph, error, Relation.HAS_TYPE).isEmpty());
                }
                assertEquals(3, DirectiveLifecycleChecks.value(graph, "tail").value());
            }
        }
    }

    @Test
    void unaryMinusZeroAndWideMagnitudesStayExactWithoutInventedTargetType() throws Exception {
        final BigInteger huge = BigInteger.ONE.shiftLeft(100).add(BigInteger.valueOf(123));
        final String text = "int minus() { return -014; }\nint zero() { return 0; }\nint unknownZero() { return 0u; }\n"
            + "int wide() { return 2147483648; }\nint largeHex() { return 0xFFFFFFFFFFFFFFFFUL; }\n"
            + "int huge() { return " + huge + "; }\nint tail() { return 3; }\n";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("wide.cpp", text));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var reports = DiagnosticCollector.collect(graph);
                assertEquals(List.of(com.kniazkov.cpg.analysis.DiagnosticCodes.UNREPRESENTABLE_INTEGER_LITERAL),
                    reports.stream().map(com.kniazkov.cpg.tree.Diagnostic::code).toList());
                final var minus = assertInstanceOf(Negation.class, DirectiveLifecycleChecks.expression(graph, "minus"));
                final var magnitude = assertInstanceOf(IntegerLiteral.class, minus.operand());
                assertEquals(BigInteger.valueOf(12), magnitude.exactValue());
                assertEquals("014", magnitude.spelling());
                assertEquals(-12, graph.property(minus, Properties.CONSTANT_VALUE).orElseThrow());
                final var zero = DirectiveLifecycleChecks.value(graph, "zero");
                assertEquals(0, graph.property(zero, Properties.CONSTANT_VALUE).orElseThrow());
                final var unknown = DirectiveLifecycleChecks.value(graph, "unknownZero");
                assertEquals(BigInteger.ZERO, unknown.exactValue());
                assertSelectedWithoutConstant(graph, unknown, ComputedType.Kind.UNSIGNED_INT);
                for (final var name : List.of("wide", "largeHex", "huge")) {
                    final var literal = DirectiveLifecycleChecks.value(graph, name);
                    assertEquals(switch (name) {
                        case "wide" -> BigInteger.ONE.shiftLeft(31);
                        case "largeHex" -> BigInteger.ONE.shiftLeft(64).subtract(BigInteger.ONE);
                        default -> huge;
                    }, literal.exactValue());
                    assertTrue(literal.property(Properties.VALUE).isEmpty());
                    assertThrows(ArithmeticException.class, literal::value);
                    assertTrue(literal.property(IntegerLiteral.SPELLING).isPresent());
                    if (name.equals("huge")) {
                        assertUnproved(graph, literal);
                    } else {
                        assertSelectedWithoutConstant(graph, literal,
                            name.equals("wide") ? ComputedType.Kind.LONG : ComputedType.Kind.UNSIGNED_LONG);
                    }
                }
                assertEquals(3, DirectiveLifecycleChecks.value(graph, "tail").value());
            }
        }
    }

    @Test
    void provenIntFitsConfiguredTargetAndCplusplusKeepsLongSuffixAndOrigin() throws Exception {
        final String text = "#if __cplusplus == 199711L\nint version() { return __cplusplus; }\n#endif\n"
            + "int small() { return 0x7FFF; }\nint next() { return 0x8000; }\n";
        final var source = new StringSource("profile.cpp", text);
        final var model = new CppTargetDataModel(8, 16, 16, 32, 32, true);
        try (var parser = new Parser(Language.CPP03)) {
            for (final var options : List.of(TranslationUnitOptions.DEFAULT, TranslationUnitOptions.DEFAULT.withCppDataModel(model))) {
                final var original = parser.parse(source, options);
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                    final var version = DirectiveLifecycleChecks.value(graph, "version");
                    assertEquals(BigInteger.valueOf(199711), version.exactValue());
                    assertEquals("199711L", version.spelling());
                    assertEquals(CppIntegerLiteralForm.Suffix.LONG, CppIntegerLiteralForm.parse(version.spelling()).suffix());
                    final var expansion = CppFunctionMacroExpansionStatementTest.only(graph, version, Relation.HAS_MACRO_EXPANSION);
                    assertEquals("__cplusplus", DirectiveLifecycleChecks.name(graph, expansion));
                    assertSelectedWithoutConstant(graph, version, ComputedType.Kind.LONG);
                    assertInt(graph, DirectiveLifecycleChecks.value(graph, "small"));
                    final var next = DirectiveLifecycleChecks.value(graph, "next");
                    assertEquals(32768, next.value());
                    if (options.cppDataModel().intBits() == 16) {
                        assertSelectedWithoutConstant(graph, next, ComputedType.Kind.UNSIGNED_INT);
                    } else {
                        assertInt(graph, next);
                        assertEquals(32768, graph.property(next, Properties.CONSTANT_VALUE).orElseThrow());
                    }
                }
            }
        }
    }

    static void assertInt(final Graph graph, final IntegerLiteral literal) {
        assertEquals(ComputedType.Kind.INT, assertInstanceOf(ComputedType.class,
            CppFunctionMacroExpansionStatementTest.only(graph, literal, Relation.HAS_TYPE)).kind());
    }

    static void assertSelectedWithoutConstant(final Graph graph, final IntegerLiteral literal, final ComputedType.Kind kind) {
        assertEquals(kind, assertInstanceOf(ComputedType.class,
            CppFunctionMacroExpansionStatementTest.only(graph, literal, Relation.HAS_TYPE)).kind());
        assertTrue(graph.property(literal, Properties.CONSTANT_VALUE).isEmpty());
    }

    static void assertUnproved(final Graph graph, final IntegerLiteral literal) {
        assertTrue(DirectiveLifecycleChecks.targets(graph, literal, Relation.HAS_TYPE).isEmpty());
        assertTrue(graph.property(literal, Properties.CONSTANT_VALUE).isEmpty());
    }
}
