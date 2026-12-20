/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.Variable;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppSyntaxInputTest {

    @Test
    void repeatedPhysicalTokensAndEqualOffsetsKeepTheirOwnOrderedOccurrences() {
        final var source = new StringSource("shared.cpp", "int same();");
        final var other = new StringSource("other.cpp", "int next();");
        final var tokens = CppLexer.lex(source).tokens();
        final var builder = new CppSyntaxInput.Builder();
        final var first = new CppSyntaxInput.Occurrence(source);
        final var second = new CppSyntaxInput.Occurrence(source);
        final var middle = new CppSyntaxInput.Occurrence(other);
        appendBody(builder, first, source);
        appendBody(builder, middle, other);
        appendBody(builder, second, source);
        builder.append(tokens.getLast(), List.of());

        final var root = CppParser.parseSyntaxInput(builder.build());
        final var functions = root.functions();
        assertEquals(List.of("same", "next", "same"), functions.stream().map(function -> function.name()).toList());
        assertSame(first, functions.getFirst().fragment().orElseThrow().source());
        assertSame(middle, functions.get(1).fragment().orElseThrow().source());
        assertSame(second, functions.getLast().fragment().orElseThrow().source());
        assertSame(source, root.fragment().orElseThrow().source());
        final var a = functions.getFirst().fragment().orElseThrow();
        final var b = functions.getLast().fragment().orElseThrow();
        assertEquals(a.begin(), b.begin());
        assertEquals(a.end(), b.end());
        assertEquals("int same();", a.source().text(a));
        assertEquals("int same();", b.source().text(b));
        assertNotSame(a.source(), b.source());
    }

    @Test
    void crossOccurrenceSyntaxUsesAnAnchorAndKeepsPhysicalChildRanges() {
        final var source = new StringSource("main.cpp", "int mix() { return ");
        final var suffix = new StringSource("part.cpp", "7; }");
        final var main = new CppSyntaxInput.Occurrence(source);
        final var part = new CppSyntaxInput.Occurrence(suffix);
        final var builder = new CppSyntaxInput.Builder();
        appendBody(builder, main, source);
        appendBody(builder, part, suffix);
        builder.append(CppLexer.lex(source).tokens().getLast(), List.of());

        final var unit = CppParser.parseSyntaxInput(builder.build());
        final var function = unit.functions().getFirst();
        final var body = function.body();
        final var returning = (Return) body.statements().getFirst();
        final var value = (IntegerLiteral) returning.expression().orElseThrow();
        final var anchor = returning.fragment().orElseThrow();
        assertSame(main, anchor.source());
        assertEquals("return", anchor.source().text(anchor));
        final var actual = value.fragment().orElseThrow();
        assertSame(part, actual.source());
        assertEquals("7", actual.source().text(actual));
        assertEquals(7, value.value());
        assertSame(source, unit.fragment().orElseThrow().source());
    }

    @Test
    void recoveryIsBoundToTokenIdentityInsteadOfPhysicalSpan() {
        final var source = new StringSource("shared.cpp", "int same() { return placeholder; }");
        final var original = CppLexer.lex(source).tokens();
        final var builder = new CppSyntaxInput.Builder();
        final var first = new CppSyntaxInput.Occurrence(source);
        final var second = new CppSyntaxInput.Occurrence(source);
        for (final var occurrence : List.of(first, second)) {
            for (final var token : original.subList(0, original.size() - 1)) {
                if (token.spelling().equals("placeholder")) {
                    final var range = token.fragment();
                    final var malformed = new CppToken(CppToken.Kind.MACRO_ERROR, "macroArgumentCount", range);
                    builder.append(occurrence, malformed, occurrence == first ? List.of(range) : List.of());
                } else {
                    builder.append(occurrence, token, List.of());
                }
            }
        }
        builder.append(original.getLast(), List.of());

        final var input = builder.build();
        final var errors = input.tokens().stream().filter(token -> token.kind() == CppToken.Kind.MACRO_ERROR).toList();
        final var wrongIdentity = new CppToken(errors.getFirst().kind(), errors.getFirst().spelling(), errors.getFirst().fragment());
        assertEquals(errors.getFirst(), wrongIdentity);
        assertEquals(List.of(), input.recoveredFor(wrongIdentity));

        final var root = CppParser.parseSyntaxInput(input);
        final var firstError = ((Return) root.functions().getFirst().body().statements().getFirst()).expression().orElseThrow();
        final var secondError = ((Return) root.functions().getLast().body().statements().getFirst()).expression().orElseThrow();
        final var argument = (Variable) firstError.children("recoveredArgument").getFirst();
        assertEquals("placeholder", argument.name());
        assertSame(first, argument.fragment().orElseThrow().source());
        assertEquals(List.of(), secondError.children("recoveredArgument"));
        assertSame(second, secondError.fragment().orElseThrow().source());
    }

    @Test
    void syntaxInputRejectsInteriorEof() {
        final var builder = new CppSyntaxInput.Builder();
        final var eof = CppLexer.lex(new StringSource("")).tokens().getLast();
        builder.append(eof, List.of());
        builder.append(eof, List.of());
        assertThrows(IllegalArgumentException.class, builder::build);
    }

    private static void appendBody(final CppSyntaxInput.Builder builder, final CppSyntaxInput.Occurrence occurrence,
                                   final StringSource source) {
        final var tokens = CppLexer.lex(source).tokens();
        for (final var token : tokens.subList(0, tokens.size() - 1)) {
            builder.append(occurrence, token, List.of());
        }
    }
}
