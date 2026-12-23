/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.parser.BaseLexer;
import com.kniazkov.cpg.parser.SourceCursor;
import com.kniazkov.cpg.parser.cpp.CppToken.Kind;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.StringSource;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Lexes the C++03 prototype subset: identifiers, the frozen word inventory,
 * preprocessing-number boundaries, comments and punctuators. It does not execute
 * preprocessor directives, expand macros, or implement other literal forms.
 */
public final class CppLexer extends BaseLexer<CppToken> {

    private static final Map<String, Kind> PUNCTUATORS = fixedPunctuators();
    private static final int MAX_PUNCTUATOR_LENGTH =
        PUNCTUATORS.keySet().stream().mapToInt(String::length).max().orElseThrow();

    private final SplicedSource input;
    private final List<Fragment> skipped;
    private int nextSkipped;
    private final List<Diagnostic> diagnostics = new ArrayList<>();

    private CppLexer(final StringSource source) {
        this(new SplicedSource(source), List.of());
    }

    private CppLexer(final SplicedSource input, final List<Fragment> skipped) {
        super(input);
        this.input = input;
        this.skipped = skipped;
    }

    /** Returns immutable tokens (including EOF) and any lexical diagnostics. */
    public static Result lex(final StringSource source) {
        return new CppLexer(source).scan();
    }

    static Result lex(final StringSource source, final List<Fragment> skipped) {
        return new CppLexer(new SplicedSource(source), skipped).scan();
    }

    static CppToken replacementToken(final String spelling, final boolean identifier, final Fragment invocation) {
        final Kind kind;
        if (Cpp03Words.isAlternativeOperator(spelling)) {
            // The phase-three category of a word operator is punctuation, even when generated.
            kind = Cpp03Words.classify(spelling);
        } else if (identifier) {
            kind = identifierKind(spelling);
        } else if (!spelling.isEmpty() && spelling.charAt(0) == '"'
            || spelling.length() > 1 && spelling.charAt(0) == 'L' && spelling.charAt(1) == '"') {
            kind = spelling.charAt(0) == 'L' ? Kind.WIDE_STRING_LITERAL : Kind.STRING_LITERAL;
        } else if (!spelling.isEmpty() && isDigit(spelling.charAt(0))
            && spelling.chars().allMatch(CppLexer::isIntegerCandidateCharacter)) {
            kind = Kind.DECIMAL_INTEGER;
        } else if (!spelling.isEmpty() && CppPreprocessingNumber.starts(spelling.charAt(0),
            spelling.length() > 1 ? spelling.charAt(1) : EOF)) {
            // Retain the complete pp-number for later conversion; do not split an invalid suffix
            // or mistake a potentially valid floating literal for an unknown punctuator.
            kind = Kind.PP_NUMBER;
        } else {
            // No re-lexing or token pasting: a replacement token keeps its original token boundary.
            kind = PUNCTUATORS.getOrDefault(spelling, Kind.INVALID);
        }
        return new CppToken(kind, spelling, invocation);
    }

    private static Kind identifierKind(final String spelling) {
        try {
            CppIdentifier.canonical(spelling);
            return Cpp03Words.classify(spelling);
        } catch (final UniversalCharacterName.Invalid error) {
            return Kind.INVALID_IDENTIFIER;
        }
    }

    private Result scan() {
        return new Result(scanTokens(), diagnostics);
    }

    @Override
    protected CppToken endToken() {
        final SourceCursor.Mark end = mark();
        return new CppToken(Kind.EOF, "", fragmentFrom(end));
    }

    @Override
    protected void skipTrivia() {
        while (true) {
            if (nextSkipped < skipped.size()) {
                // A physical splice before the introducer is not part of its directive range.
                input.skipSplices();
                final Fragment candidate = skipped.get(nextSkipped);
                final int offset = input.physicalOffset();
                if (offset >= candidate.begin().offset()) {
                    if (offset < candidate.end().offset()) {
                        input.skipPhysicalTo(candidate.end().offset());
                    }
                    nextSkipped++;
                    continue;
                }
            }
            final int unit = peek();
            if (isWhitespace(unit)) {
                // A skipped body can start with whitespace; stop to check each pending range boundary.
                if (nextSkipped < skipped.size()) {
                    advance();
                } else {
                    skipWhile(CppLexer::isWhitespace);
                }
            } else if (unit == '/' && peek(1) == '/') {
                skipLineComment();
            } else if (unit == '/' && peek(1) == '*') {
                skipBlockComment();
            } else {
                return;
            }
        }
    }

    private void skipLineComment() {
        advance();
        advance();
        // A spliced physical newline does not end the logical comment.
        skipWhile(unit -> unit != '\r' && unit != '\n');
    }

    private void skipBlockComment() {
        final SourceCursor.Mark start = mark();
        advance();
        advance();
        if (!skipThrough("*/")) {
            // This diagnostic covers the remainder of the physical source, even a trailing splice.
            input.skipSplices();
            diagnostics.add(new Diagnostic(ErrorKind.UNTERMINATED_BLOCK_COMMENT, fragmentFrom(start)));
        }
    }

    @Override
    protected CppToken readToken() {
        final SourceCursor.Mark start = mark();
        final int unit = peek();
        if (unit == '"' || unit == 'L' && peek(1) == '"') {
            return stringToken(start, unit == 'L');
        }
        if (isIdentifierStart(unit) || universalPrefix()) {
            return identifierToken(start);
        }
        if (CppPreprocessingNumber.starts(unit, peek(1))) {
            // Direct and generated numbers follow the same phase-three boundary rule.
            final String spelling = CppPreprocessingNumber.read(this::peek, this::advance);
            return replacementToken(spelling, false, fragmentFrom(start));
        }

        final String punctuator = readLongest(PUNCTUATORS.keySet(), MAX_PUNCTUATOR_LENGTH);
        if (!punctuator.isEmpty()) {
            return new CppToken(PUNCTUATORS.get(punctuator), punctuator, fragmentFrom(start));
        }

        final String spelling = readCharacter();
        final Fragment invalid = fragmentFrom(start);
        diagnostics.add(new Diagnostic(ErrorKind.UNKNOWN_SYMBOL, invalid));
        return new CppToken(Kind.INVALID, spelling, invalid);
    }

    private boolean universalPrefix() {
        return peek() == '\\' && (peek(1) == 'u' || peek(1) == 'U');
    }

    private CppToken identifierToken(final SourceCursor.Mark start) {
        final var name = new StringBuilder();
        while (isIdentifierStart(peek()) || isDigit(peek()) || universalPrefix()) {
            if (universalPrefix()) {
                final int length = UniversalCharacterName.writtenLength(this::peek);
                // An incomplete escape belongs to this candidate, but not its following punctuation.
                final int count = length == 0 ? 2 : length;
                for (int index = 0; index < count; index++) {
                    name.append(readCharacter());
                }
            } else {
                name.append(readCharacter());
            }
        }
        final String spelling = name.toString();
        final Kind kind = identifierKind(spelling);
        final var token = new CppToken(kind, spelling, fragmentFrom(start));
        if (kind == Kind.INVALID_IDENTIFIER) {
            try {
                CppIdentifier.canonical(spelling);
            } catch (final UniversalCharacterName.Invalid error) {
                diagnostics.add(new Diagnostic(ErrorKind.INVALID_IDENTIFIER,
                    token.physicalSubrange(error.start(), error.end()), List.of(error.spelling(), error.reason())));
            }
        }
        return token;
    }

    private CppToken stringToken(final SourceCursor.Mark start, final boolean wide) {
        final var spelling = new StringBuilder();
        if (wide) {
            spelling.append(readCharacter());
        }
        spelling.append(readCharacter());
        boolean escaped = false;
        while (peek() >= 0 && peek() != '\r' && peek() != '\n') {
            final int unit = peek();
            spelling.append(readCharacter());
            if (!escaped && unit == '"') {
                return new CppToken(wide ? Kind.WIDE_STRING_LITERAL : Kind.STRING_LITERAL,
                    spelling.toString(), fragmentFrom(start));
            }
            // Only an unescaped quote ends this token; the cursor already removes physical splices.
            escaped = !escaped && unit == '\\';
        }
        final Fragment range = fragmentFrom(start);
        diagnostics.add(new Diagnostic(ErrorKind.UNTERMINATED_STRING_LITERAL, range));
        return new CppToken(Kind.INVALID, spelling.toString(), range);
    }

    static boolean isWhitespace(final int unit) {
        // CR is a physical newline spelling, not a member of the basic source set.
        return CppSourceCharacters.isBasicWhitespace(unit) || unit == '\r';
    }

    static boolean isIdentifierStart(final int unit) {
        return CppSourceCharacters.isIdentifierStart(unit);
    }

    private static boolean isIntegerCandidateCharacter(final int unit) {
        return isDigit(unit) || isIdentifierStart(unit);
    }

    static boolean isDigit(final int unit) {
        return CppSourceCharacters.isDigit(unit);
    }

    private static Map<String, Kind> fixedPunctuators() {
        final Map<String, Kind> result = new HashMap<>();
        for (final Kind kind : Kind.values()) {
            final String spelling = kind.fixedSpelling();
            if (!spelling.isEmpty() && !isIdentifierStart(spelling.charAt(0))) {
                result.put(spelling, kind);
            }
        }
        // Include the alternative punctuators in longest-match recognition (notably four-unit %:%:).
        result.putAll(CppAlternativeTokens.digraphs());
        return Map.copyOf(result);
    }

    /** The lexical errors recoverable by this lexer. */
    public enum ErrorKind {
        UNKNOWN_SYMBOL, UNTERMINATED_BLOCK_COMMENT, UNTERMINATED_STRING_LITERAL, INVALID_IDENTIFIER
    }

    /** A classified error in a physical source range. */
    public record Diagnostic(ErrorKind kind, Fragment fragment, List<String> parameters) {
        public Diagnostic(final ErrorKind kind, final Fragment fragment) {
            this(kind, fragment, List.of(kind.name()));
        }

        public Diagnostic {
            parameters = List.copyOf(parameters);
        }
    }

    /** An immutable snapshot of a lexical run. */
    public record Result(List<CppToken> tokens, List<Diagnostic> diagnostics) {
        public Result {
            tokens = List.copyOf(tokens);
            diagnostics = List.copyOf(diagnostics);
        }
    }
}
