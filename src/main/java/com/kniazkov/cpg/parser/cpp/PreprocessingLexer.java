/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.parser.BaseLexer;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.StringSource;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Reads the phase-three token view without applying directives or expanding macros. */
final class PreprocessingLexer extends BaseLexer<PreprocessingLexer.Token> {
    private static final Set<String> PUNCTUATORS = punctuators();

    private final SplicedSource input;
    private final List<Integer> lineEnds = new ArrayList<>();
    private final List<Fragment> forbiddenWhitespace = new ArrayList<>();
    private Fragment unterminatedBlockComment;
    private boolean separated;
    private boolean lineStart = true;
    private Directive directive = Directive.NONE;

    private PreprocessingLexer(final SplicedSource input) {
        super(input);
        this.input = input;
    }

    static List<Token> lex(final StringSource source) {
        return scan(source).tokens();
    }

    static Scan scan(final StringSource source) {
        final var lexer = new PreprocessingLexer(new SplicedSource(source));
        final var tokens = lexer.scanTokens();
        return new Scan(tokens, lexer.lineEnds, lexer.forbiddenWhitespace, Optional.ofNullable(lexer.unterminatedBlockComment));
    }

    @Override
    protected void skipTrivia() {
        separated = false;
        while (true) {
            final int unit = peek();
            if (CppLexer.isWhitespace(unit)) {
                separated = true;
                triviaUnit();
            } else if (unit == '/' && peek(1) == '/') {
                separated = true;
                skipWhile(next -> !isNewline(next));
            } else if (unit == '/' && peek(1) == '*') {
                separated = true;
                final var start = mark();
                advance();
                advance();
                while (peek() != EOF && !(peek() == '*' && peek(1) == '/')) {
                    // The entire block comment has the effect of one separating space.
                    advance();
                }
                if (peek() != EOF) {
                    advance();
                    advance();
                } else {
                    // Phase three observes this physical failure even if a later directive
                    // excludes the whole remaining source range from ordinary lexing.
                    input.skipSplices();
                    unterminatedBlockComment = fragmentFrom(start);
                }
            } else {
                return;
            }
        }
    }

    private void triviaUnit() {
        final var start = mark();
        final int unit = advance();
        if (isNewline(unit)) {
            lineEnds.add(fragmentFrom(start).begin().offset());
            if (unit == '\r' && input.physicalUnit() == '\n') {
                advance();
            }
            // Physical splices are absent; only a retained newline resets directive context.
            lineStart = true;
            directive = Directive.NONE;
        } else if (unit != ' ' && unit != '\t') {
            forbiddenWhitespace.add(fragmentFrom(start));
        }
    }

    @Override
    protected Token readToken() {
        final var start = mark();
        final int unit = peek();
        final String header = directive == Directive.INCLUDE ? readHeader() : "";
        final Kind kind;
        final String spelling;
        if (!header.isEmpty()) {
            kind = Kind.HEADER_NAME;
            spelling = header;
        } else if (unit == '\'' || unit == '"' || unit == 'L' && (peek(1) == '\'' || peek(1) == '"')) {
            kind = Kind.LITERAL;
            spelling = readLiteral();
        } else if (CppLexer.isIdentifierStart(unit) || universalNameLength() != 0) {
            kind = Kind.IDENTIFIER;
            spelling = readIdentifier();
        } else if (CppLexer.isDigit(unit) || unit == '.' && CppLexer.isDigit(peek(1))) {
            kind = Kind.NUMBER;
            spelling = readNumber();
        } else {
            final String punctuator = readLongest(PUNCTUATORS, 4);
            kind = punctuator.isEmpty() ? Kind.OTHER : Kind.PUNCTUATOR;
            spelling = punctuator.isEmpty() ? readCharacter() : punctuator;
        }
        final Token token = new Token(kind, spelling, separated, lineStart, lineEnds.size(), fragmentFrom(start));
        if (lineStart && kind == Kind.PUNCTUATOR && (spelling.equals("#") || spelling.equals("%:"))) {
            directive = Directive.HASH;
        } else if (directive == Directive.HASH && kind == Kind.IDENTIFIER && spelling.equals("include")) {
            directive = Directive.INCLUDE;
        } else {
            directive = Directive.NONE;
        }
        lineStart = false;
        return token;
    }

    @Override
    protected Token endToken() {
        final Fragment eof = fragmentFrom(mark());
        lineEnds.add(eof.end().offset());
        return new Token(Kind.EOF, "", separated, lineStart, lineEnds.size() - 1, eof);
    }

    private String readHeader() {
        final int opener = peek();
        if (opener != '<' && opener != '"') {
            return "";
        }
        final int closer = opener == '<' ? '>' : '"';
        // An incomplete header falls back to ordinary tokens, without losing consumed characters.
        try (var trial = input.trial()) {
            final var spelling = new StringBuilder().append((char) advance());
            while (peek() != EOF && !isNewline(peek()) && peek() != closer) {
                spelling.append((char) advance());
            }
            if (spelling.length() == 1 || peek() != closer) {
                return "";
            }
            spelling.append((char) advance());
            trial.commit();
            return spelling.toString();
        }
    }

    private String readLiteral() {
        final var spelling = new StringBuilder();
        if (peek() == 'L') {
            spelling.append((char) advance());
        }
        final int quote = advance();
        spelling.append((char) quote);
        while (peek() != EOF && !isNewline(peek())) {
            final int unit = advance();
            spelling.append((char) unit);
            if (unit == quote) {
                break;
            }
            if (unit == '\\' && peek() != EOF && !isNewline(peek())) {
                spelling.append((char) advance());
            }
        }
        return spelling.toString();
    }

    private String readIdentifier() {
        final var spelling = new StringBuilder();
        while (true) {
            if (CppLexer.isIdentifierStart(peek()) || CppLexer.isDigit(peek())) {
                spelling.append((char) advance());
            } else if (!appendUniversalName(spelling)) {
                return spelling.toString();
            }
        }
    }

    private String readNumber() {
        final var spelling = new StringBuilder();
        while (true) {
            final int unit = peek();
            if (unit == '.' || CppLexer.isDigit(unit) || CppLexer.isIdentifierStart(unit)) {
                spelling.append((char) advance());
                // The sign is part of a preprocessing number only after e/E in C++03.
                if ((unit == 'e' || unit == 'E') && (peek() == '+' || peek() == '-')) {
                    spelling.append((char) advance());
                }
            } else if (!appendUniversalName(spelling)) {
                return spelling.toString();
            }
        }
    }

    private boolean appendUniversalName(final StringBuilder spelling) {
        final int length = universalNameLength();
        for (int index = 0; index < length; index++) {
            spelling.append((char) advance());
        }
        return length != 0;
    }

    private int universalNameLength() {
        if (peek() != '\\') {
            return 0;
        }
        final int digits = switch (peek(1)) {
            case 'u' -> 4;
            case 'U' -> 8;
            default -> 0;
        };
        if (digits == 0) {
            return 0;
        }
        for (int offset = 2; offset < digits + 2; offset++) {
            final int unit = peek(offset);
            if (!(CppLexer.isDigit(unit) || unit >= 'a' && unit <= 'f' || unit >= 'A' && unit <= 'F')) {
                return 0;
            }
        }
        return digits + 2;
    }

    private static boolean isNewline(final int unit) {
        return unit == '\r' || unit == '\n';
    }

    private static Set<String> punctuators() {
        final Set<String> spellings = new HashSet<>(List.of("<:", ":>", "<%", "%>", "%:", "%:%:"));
        for (final CppToken.Kind kind : CppToken.Kind.values()) {
            final String spelling = kind.fixedSpelling();
            if (!spelling.isEmpty() && !CppLexer.isIdentifierStart(spelling.charAt(0))) {
                spellings.add(spelling);
            }
        }
        return Set.copyOf(spellings);
    }

    enum Kind {
        IDENTIFIER, NUMBER, LITERAL, HEADER_NAME, PUNCTUATOR, OTHER, EOF
    }

    record Token(Kind kind, String spelling, boolean separated, boolean lineStart, int logicalLine, Fragment fragment) {
    }

    record Scan(List<Token> tokens, List<Integer> lineEnds, List<Fragment> forbiddenWhitespace,
                Optional<Fragment> unterminatedBlockComment) {
        // A bounded directive operand is not an independent physical source scan.
        Scan(final List<Token> tokens, final List<Integer> lineEnds, final List<Fragment> forbiddenWhitespace) {
            this(tokens, lineEnds, forbiddenWhitespace, Optional.empty());
        }

        Scan {
            tokens = List.copyOf(tokens);
            lineEnds = List.copyOf(lineEnds);
            forbiddenWhitespace = List.copyOf(forbiddenWhitespace);
        }
    }

    private enum Directive {
        NONE, HASH, INCLUDE
    }
}
