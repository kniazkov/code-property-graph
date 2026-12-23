/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.ErrorStatement;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "2.11/1", title = "Keywords")
class CppKeywordStatementTest {

    // The original table is intentionally independent of the lexer's enum inventory.
    private static final List<String> KEYWORDS = List.of(
        "asm", "auto", "bool", "break", "case", "catch", "char", "class", "const", "const_cast", "continue",
        "default", "delete", "do", "double", "dynamic_cast", "else", "enum", "explicit", "export", "extern",
        "false", "float", "for", "friend", "goto", "if", "inline", "int", "long", "mutable", "namespace", "new",
        "operator", "private", "protected", "public", "register", "reinterpret_cast", "return", "short", "signed",
        "sizeof", "static", "static_cast", "struct", "switch", "template", "this", "throw", "true", "try", "typedef",
        "typeid", "typename", "union", "unsigned", "using", "virtual", "void", "volatile", "wchar_t", "while");

    @Test
    void all63KeywordsRemainPreprocessingIdentifiersAndBecomeDistinctPhaseSevenKinds() {
        assertEquals(63, KEYWORDS.size());
        final var source = new StringSource("words.cpp", String.join(" ", KEYWORDS));
        final var raw = PreprocessingLexer.lex(source);
        final var lexed = CppLexer.lex(source);
        assertTrue(lexed.diagnostics().isEmpty());
        assertEquals(KEYWORDS.size() + 1, lexed.tokens().size());
        assertEquals(KEYWORDS.size() + 1, raw.size());
        for (int index = 0; index < KEYWORDS.size(); index++) {
            final String spelling = KEYWORDS.get(index);
            final var token = lexed.tokens().get(index);
            assertEquals(CppToken.Kind.valueOf(spelling.toUpperCase(Locale.ROOT)), token.kind(), spelling);
            assertEquals(spelling, token.spelling());
            assertEquals(PreprocessingLexer.Kind.IDENTIFIER, raw.get(index).kind());
            assertEquals(raw.get(index).fragment(), token.fragment());
            assertEquals(spelling, source.text(token.fragment()));
        }
        // Every word survives a replacement token boundary before phase-seven classification.
        final var generatedText = new StringBuilder();
        for (int index = 0; index < KEYWORDS.size(); index++) {
            generatedText.append("#define K").append(index).append(' ').append(KEYWORDS.get(index)).append('\n');
        }
        for (int index = 0; index < KEYWORDS.size(); index++) {
            generatedText.append("K").append(index).append(' ');
        }
        generatedText.append('\n');
        final var generatedSource = new StringSource("generated-words.cpp", generatedText.toString());
        final var scan = CppPreprocessor.scan(generatedSource);
        assertTrue(scan.reports().isEmpty());
        assertEquals(KEYWORDS.size(), scan.expansions().size());
        for (int index = 0; index < KEYWORDS.size(); index++) {
            final var expansion = scan.expansions().get(index);
            final var token = expansion.tokens().getFirst();
            assertEquals(lexed.tokens().get(index).kind(), token.kind());
            assertEquals(KEYWORDS.get(index), token.spelling());
            assertEquals("K" + index, generatedSource.text(token.fragment()));
            assertEquals(KEYWORDS.get(index), expansion.emissions().getFirst().written().spelling());
        }
    }

    @Test
    void laterEditionWordsAreOrdinaryIdentifiersIncludingInTheGraph() throws Exception {
        final var future = List.of("constexpr", "nullptr", "override", "static_assert", "noexcept", "alignas", "alignof",
            "thread_local", "decltype", "char16_t", "char32_t", "final", "concept", "requires", "co_await",
            "If", "returnValue", "andvalue");
        assertTrue(CppLexer.lex(new StringSource(String.join(" ", future))).tokens().stream()
            .filter(token -> token.kind() != CppToken.Kind.EOF).allMatch(token -> token.kind() == CppToken.Kind.IDENTIFIER));
        final var source = new StringSource("future.cpp",
            "int f() { int constexpr = 1; int nullptr = 2; int override = 3; constexpr; nullptr; return override; }\n");
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            for (final var result : List.of(graph, DirectiveLifecycleChecks.roundTrip(graph))) {
                final var f = assertInstanceOf(TranslationUnit.class, result.root()).functions().getFirst();
                final var statements = f.body().statements();
                final var use = assertInstanceOf(Variable.class,
                    assertInstanceOf(Return.class, statements.getLast()).expression().orElseThrow());
                final var declared = assertInstanceOf(Declaration.class, statements.get(2)).declarators().getFirst();
                assertEquals("override", use.name());
                assertEquals(List.of(declared), DirectiveLifecycleChecks.targets(result, use, Relation.REFERS_TO));
                assertTrue(DiagnosticCollector.collect(result).isEmpty());
            }
        }
    }

    @Test
    void keywordAsMacroNameIsResolvedBeforePhaseSevenReservation() throws Exception {
        final var source = new StringSource("directive-keywords.cpp",
            "#define if value\n#ifdef if\nint f() { int value = 2; return if; }\n#endif\n"
            + "#if defined(if)\n#undef if\n#endif\nint g() { int if; return 3; }\n");
        final var scan = CppPreprocessor.scan(source);
        assertTrue(scan.reports().isEmpty());
        assertFalse(scan.macros().containsKey("if"));
        assertEquals(1, scan.expansions().size());
        assertTrue(scan.expansions().stream().allMatch(expansion -> expansion.tokens().getFirst().kind() == CppToken.Kind.IDENTIFIER));
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            for (final var result : List.of(graph, DirectiveLifecycleChecks.roundTrip(graph))) {
                final var functions = assertInstanceOf(TranslationUnit.class, result.root()).functions();
                assertEquals(List.of("f", "g"), functions.stream().map(function -> function.name()).toList());
                final var body = functions.getFirst().body().statements();
                final var decl = assertInstanceOf(Declaration.class, body.getFirst()).declarators().getFirst();
                final var use = assertInstanceOf(Variable.class,
                    assertInstanceOf(Return.class, body.getLast()).expression().orElseThrow());
                assertEquals("value", use.name());
                assertEquals(List.of(decl), DirectiveLifecycleChecks.targets(result, use, Relation.REFERS_TO));
                final var failure = DiagnosticCollector.collect(result).getFirst();
                assertEquals("syntax.reservedIdentifier", failure.code());
                assertEquals(List.of("if"), failure.parameters());
                assertEquals(Diagnostic.Phase.SYNTAX, failure.phase());
                final int offset = source.text().lastIndexOf("if;");
                assertEquals(source.positionAt(offset), failure.fragment().orElseThrow().begin());
                assertEquals(source.positionAt(offset + 2), failure.fragment().orElseThrow().end());
                assertEquals(1, DiagnosticCollector.collect(result).size());
                assertEquals(3, assertInstanceOf(IntegerLiteral.class, assertInstanceOf(Return.class,
                    functions.getLast().body().statements().getLast()).expression().orElseThrow()).value());
            }
        }
    }

    @Test
    void corpusLegalNameAndReservedKeywordNameAreDistinguished() throws Exception {
        for (final String prefix : List.of("", "#define WORD if\n")) {
            final String name = prefix.isEmpty() ? "if" : "WORD";
            final var bad = new StringSource("bad.cpp", prefix + "int f() { int " + name + "; return 3; }\n");
            try (var parser = new Parser(Language.CPP03)) {
                final var graph = parser.parse(bad);
                for (final var result : List.of(graph, DirectiveLifecycleChecks.roundTrip(graph))) {
                    final var f = assertInstanceOf(TranslationUnit.class, result.root()).functions().getFirst();
                    final var error = assertInstanceOf(ErrorStatement.class, f.body().statements().getFirst());
                    assertEquals("syntax.reservedIdentifier", error.code());
                    assertEquals(List.of("if"), error.parameters());
                    final int offset = bad.text().indexOf(name + ";");
                    assertEquals(bad.positionAt(offset), error.fragment().orElseThrow().begin());
                    assertEquals(bad.positionAt(offset + name.length()), error.fragment().orElseThrow().end());
                    assertEquals(1, DiagnosticCollector.collect(result).size());
                    assertEquals(3, assertInstanceOf(IntegerLiteral.class, assertInstanceOf(Return.class,
                        f.body().statements().getLast()).expression().orElseThrow()).value());
                }
                final var good = parser.parse(new StringSource("int f() { int value; return 3; }\n"));
                assertTrue(DiagnosticCollector.collect(good).isEmpty());
                assertInstanceOf(Declaration.class, assertInstanceOf(TranslationUnit.class, good.root())
                    .functions().getFirst().body().statements().getFirst());
            }
        }
    }

    @Test
    void existingSingleWordWrittenTypeSyntaxIsNotLostByKeywordClassification() {
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(new StringSource("types.cpp",
                "long f(short x) { unsigned a; float b; wchar_t c; signed d; return 0; }\n"));
            final var f = assertInstanceOf(TranslationUnit.class, graph.root()).functions().getFirst();
            assertEquals("long", f.returnTypeName());
            assertEquals("short", f.parameters().getFirst().typeName());
            final var statements = f.body().statements();
            final List<String> types = List.of("unsigned", "float", "wchar_t", "signed");
            final List<String> normalized = List.of("unsigned int", "float", "wchar_t", "int");
            for (int index = 0; index < types.size(); index++) {
                final var declaration = assertInstanceOf(Declaration.class, statements.get(index));
                assertEquals(types.get(index), declaration.typeSpelling());
                assertEquals(normalized.get(index), declaration.typeName());
            }
        }
    }
}
