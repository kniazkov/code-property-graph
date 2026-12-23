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
        // Replacement pieces have already been bounded by preprocessing. Recover their category
        // from the spelling/identifier flag without replaying source-file transformations.
        final PreprocessingLexer.Kind category;
        if (identifier) {
            category = PreprocessingLexer.Kind.IDENTIFIER;
        } else if (Cpp03Words.isAlternativeOperator(spelling) || PUNCTUATORS.containsKey(spelling)) {
            category = PreprocessingLexer.Kind.PUNCTUATOR;
        } else if (spelling.length() > 1 && CppQuotedToken.character(spelling)) {
            category = PreprocessingLexer.Kind.CHARACTER_LITERAL;
        } else if (spelling.length() > 1 && (spelling.startsWith("\"") || spelling.startsWith("L\""))) {
            category = PreprocessingLexer.Kind.STRING_LITERAL;
        } else if (!spelling.isEmpty() && CppPreprocessingNumber.starts(spelling.charAt(0),
            spelling.length() > 1 ? spelling.charAt(1) : EOF)) {
            category = PreprocessingLexer.Kind.NUMBER;
        } else {
            category = PreprocessingLexer.Kind.OTHER;
        }
        return convert(category, spelling, invocation);
    }

    /** Both written and emitted phase-three boundaries enter the same conversion table. */
    private static CppToken convert(final PreprocessingLexer.Kind category, final String spelling, final Fragment range) {
        final Kind kind = switch (category) {
            case IDENTIFIER -> identifierKind(spelling);
            case PUNCTUATOR -> Cpp03Words.isAlternativeOperator(spelling) ? Cpp03Words.classify(spelling)
                : PUNCTUATORS.getOrDefault(spelling, Kind.INVALID);
            case NUMBER -> numberKind(spelling);
            case STRING_LITERAL -> spelling.charAt(0) == 'L' ? Kind.WIDE_STRING_LITERAL : Kind.STRING_LITERAL;
            case CHARACTER_LITERAL -> spelling.charAt(0) == 'L' ? Kind.WIDE_CHARACTER_LITERAL : Kind.CHARACTER_LITERAL;
            case HEADER_NAME, OTHER -> Kind.INVALID;
            case EOF -> Kind.EOF;
        };
        return new CppToken(kind, spelling, range);
    }

    private static Kind numberKind(final String spelling) {
        if (CppFloatingLiteralForm.attemptsFloating(spelling)) {
            // Keep malformed candidates whole for precise parser diagnostics and recovery.
            return CppFloatingLiteralForm.matches(spelling) ? Kind.FLOATING_LITERAL : Kind.PP_NUMBER;
        }
        return isDigit(spelling.charAt(0)) && spelling.chars().allMatch(CppLexer::isIntegerCandidateCharacter)
            ? Kind.DECIMAL_INTEGER : Kind.PP_NUMBER;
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
        return convert(PreprocessingLexer.Kind.EOF, "", fragmentFrom(end));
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
        if (CppQuotedToken.starts(unit, peek(1))) {
            try (var trial = input.trial()) {
                final String spelling = CppQuotedToken.read(this::peek, this::advance);
                if (spelling != null) {
                    trial.commit();
                    return convert(CppQuotedToken.character(spelling) ? PreprocessingLexer.Kind.CHARACTER_LITERAL
                        : PreprocessingLexer.Kind.STRING_LITERAL, spelling, fragmentFrom(start));
                }
            }
        }
        if (isIdentifierStart(unit) || universalPrefix()) {
            return identifierToken(start);
        }
        if (CppPreprocessingNumber.starts(unit, peek(1))) {
            // Direct and generated numbers follow the same phase-three boundary rule.
            final String spelling = CppPreprocessingNumber.read(this::peek, this::advance);
            return convert(PreprocessingLexer.Kind.NUMBER, spelling, fragmentFrom(start));
        }

        final String punctuator = readLongest(PUNCTUATORS.keySet(), MAX_PUNCTUATOR_LENGTH);
        if (!punctuator.isEmpty()) {
            return convert(PreprocessingLexer.Kind.PUNCTUATOR, punctuator, fragmentFrom(start));
        }

        final String spelling = readCharacter();
        final Fragment invalid = fragmentFrom(start);
        final var token = convert(PreprocessingLexer.Kind.OTHER, spelling, invalid);
        appendConversionDiagnostic(token, diagnostics);
        return token;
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
        final var token = convert(Cpp03Words.isAlternativeOperator(spelling) ? PreprocessingLexer.Kind.PUNCTUATOR
            : PreprocessingLexer.Kind.IDENTIFIER, spelling, fragmentFrom(start));
        appendConversionDiagnostic(token, diagnostics);
        return token;
    }

    /** The ordinary lexer and substituted syntax input report the same primary conversion failure. */
    static void appendConversionDiagnostic(final CppToken token, final List<Diagnostic> output) {
        if (token.kind() == Kind.INVALID) {
            output.add(new Diagnostic(invalidKind(token.spelling()), token.fragment()));
        } else if (token.kind() == Kind.INVALID_IDENTIFIER) {
            try {
                CppIdentifier.canonical(token.spelling());
            } catch (final UniversalCharacterName.Invalid error) {
                output.add(new Diagnostic(ErrorKind.INVALID_IDENTIFIER,
                    token.physicalSubrange(error.start(), error.end()), List.of(error.spelling(), error.reason())));
            }
        }
    }

    static ErrorKind invalidKind(final String spelling) {
        return switch (spelling) {
            case "" -> ErrorKind.UNTERMINATED_BLOCK_COMMENT;
            case "\"" -> ErrorKind.UNTERMINATED_STRING_LITERAL;
            case "'" -> ErrorKind.UNTERMINATED_CHARACTER_LITERAL;
            default -> ErrorKind.UNKNOWN_SYMBOL;
        };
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
        UNKNOWN_SYMBOL, UNTERMINATED_BLOCK_COMMENT, UNTERMINATED_STRING_LITERAL, UNTERMINATED_CHARACTER_LITERAL, INVALID_IDENTIFIER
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
