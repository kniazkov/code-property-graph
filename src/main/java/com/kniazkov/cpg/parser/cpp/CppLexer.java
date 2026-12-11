/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.parser.SourceCursor;
import com.kniazkov.cpg.parser.cpp.CppToken.Kind;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.StringSource;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Lexes the C++03 prototype subset: basic identifiers, selected keywords,
 * decimal digit sequences, comments and punctuators. It does not execute
 * preprocessor directives, expand macros, or implement other literal forms.
 */
public final class CppLexer {

    private static final Map<String, Kind> KEYWORDS = fixedKinds(true);
    private static final Map<String, Kind> PUNCTUATORS = fixedKinds(false);
    private static final int MAX_PUNCTUATOR_LENGTH =
        PUNCTUATORS.keySet().stream().mapToInt(String::length).max().orElseThrow();

    private final SplicedSource input;
    private final List<CppToken> tokens = new ArrayList<>();
    private final List<Diagnostic> diagnostics = new ArrayList<>();

    private CppLexer(final StringSource source) {
        input = new SplicedSource(source);
    }

    /** Returns immutable tokens (including EOF) and any lexical diagnostics. */
    public static Result lex(final StringSource source) {
        return new CppLexer(source).scan();
    }

    private Result scan() {
        skipTrivia();
        while (input.peek() != SourceCursor.EOF) {
            tokens.add(token());
            skipTrivia();
        }
        final SourceCursor.Mark end = input.mark();
        tokens.add(new CppToken(Kind.EOF, "", input.fragmentFrom(end)));
        return new Result(tokens, diagnostics);
    }

    private void skipTrivia() {
        while (true) {
            final int unit = input.peek();
            if (isWhitespace(unit)) {
                input.advance();
            } else if (unit == '/' && input.peek(1) == '/') {
                skipLineComment();
            } else if (unit == '/' && input.peek(1) == '*') {
                skipBlockComment();
            } else {
                return;
            }
        }
    }

    private void skipLineComment() {
        input.advance();
        input.advance();
        int unit;
        // Look through splices first: a spliced physical newline does not end the comment.
        while ((unit = input.peek()) != SourceCursor.EOF && unit != '\r' && unit != '\n') {
            input.advance();
        }
    }

    private void skipBlockComment() {
        final SourceCursor.Mark start = input.mark();
        input.advance();
        input.advance();
        while (input.peek() != SourceCursor.EOF) {
            if (input.advance() == '*' && input.peek() == '/') {
                input.advance();
                return;
            }
        }
        // This diagnostic covers the remainder of the physical source, even a trailing splice.
        input.skipSplices();
        diagnostics.add(new Diagnostic(ErrorKind.UNTERMINATED_BLOCK_COMMENT, input.fragmentFrom(start)));
    }

    private CppToken token() {
        final SourceCursor.Mark start = input.mark();
        final int unit = input.peek();
        if (isIdentifierStart(unit) || isDigit(unit)) {
            final boolean identifier = isIdentifierStart(unit);
            final StringBuilder text = new StringBuilder();
            do {
                text.append((char) input.advance());
            } while (isDigit(input.peek()) || (identifier && isIdentifierStart(input.peek())));
            final String spelling = text.toString();
            final Kind kind = identifier ? KEYWORDS.getOrDefault(spelling, Kind.IDENTIFIER) : Kind.DECIMAL_INTEGER;
            return new CppToken(kind, spelling, input.fragmentFrom(start));
        }

        final StringBuilder prefix = new StringBuilder();
        for (int index = 0; index < MAX_PUNCTUATOR_LENGTH; index++) {
            final int next = input.peek(index);
            if (next == SourceCursor.EOF) {
                break;
            }
            prefix.append((char) next);
        }
        // Find the longest accepted punctuator before advancing the physical cursor.
        for (int length = prefix.length(); length > 0; length--) {
            final String spelling = prefix.substring(0, length);
            final Kind kind = PUNCTUATORS.get(spelling);
            if (kind != null) {
                for (int index = 0; index < length; index++) {
                    input.advance();
                }
                return new CppToken(kind, spelling, input.fragmentFrom(start));
            }
        }

        // Consume a supplementary character as one invalid token so recovery always advances.
        final char first = (char) input.advance();
        final String spelling = Character.isHighSurrogate(first) && Character.isLowSurrogate((char) input.peek())
            ? new String(new char[]{first, (char) input.advance()})
            : String.valueOf(first);
        final Fragment invalid = input.fragmentFrom(start);
        diagnostics.add(new Diagnostic(ErrorKind.UNKNOWN_SYMBOL, invalid));
        return new CppToken(Kind.INVALID, spelling, invalid);
    }

    private static boolean isWhitespace(final int unit) {
        return unit == ' ' || (unit >= '\t' && unit <= '\r');
    }

    private static boolean isIdentifierStart(final int unit) {
        return unit == '_' || (unit >= 'a' && unit <= 'z') || (unit >= 'A' && unit <= 'Z');
    }

    private static boolean isDigit(final int unit) {
        return unit >= '0' && unit <= '9';
    }

    private static Map<String, Kind> fixedKinds(final boolean keywords) {
        final Map<String, Kind> result = new HashMap<>();
        for (final Kind kind : Kind.values()) {
            final String spelling = kind.fixedSpelling();
            if (!spelling.isEmpty() && isIdentifierStart(spelling.charAt(0)) == keywords) {
                result.put(spelling, kind);
            }
        }
        return Map.copyOf(result);
    }

    /** The lexical errors recoverable by this lexer. */
    public enum ErrorKind {
        UNKNOWN_SYMBOL, UNTERMINATED_BLOCK_COMMENT
    }

    /** A classified error in a physical source range. */
    public record Diagnostic(ErrorKind kind, Fragment fragment) {
    }

    /** An immutable snapshot of a lexical run. */
    public record Result(List<CppToken> tokens, List<Diagnostic> diagnostics) {
        public Result {
            tokens = List.copyOf(tokens);
            diagnostics = List.copyOf(diagnostics);
        }
    }
}
