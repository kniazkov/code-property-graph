/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.parser.PrecedenceParser;
import com.kniazkov.cpg.parser.TokenCursor;
import com.kniazkov.cpg.parser.cpp.CppToken.Kind;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Expression;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Grouping;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Position;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.Statement;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * The initial C++03 syntax parser for parameterless int and void functions, with
 * blocks of return statements. It builds the shared syntax tree directly.
 */
public final class CppParser {

    private final TokenCursor<CppToken> tokens;
    private final PrecedenceParser<CppToken, Kind, Expression> expressions;

    CppParser(final TokenCursor<CppToken> tokens) {
        this.tokens = tokens;
        this.expressions = new PrecedenceParser<>(this.tokens, CppToken::kind, this::primary,
            CppOperators.PREFIXES, CppOperators.trailing(() -> require(Kind.COLON)));
    }

    /**
     * Parses a fresh cursor over a lexer snapshot, which may be shared or cached.
     *
     * @param input the complete result from {@link CppLexer}
     * @return the complete translation unit
     * @throws SyntaxException if lexing or parsing fails; no partial unit is returned
     */
    public static TranslationUnit parse(final CppLexer.Result input) {
        Objects.requireNonNull(input, "input");
        if (!input.diagnostics().isEmpty()) {
            // Lexical errors can have no corresponding token (for example, an open comment).
            final CppLexer.Diagnostic diagnostic = input.diagnostics().getFirst();
            throw new SyntaxException("Lexical error: " + diagnostic.kind(), diagnostic.fragment());
        }
        final List<CppToken> sequence = input.tokens();
        if (sequence.isEmpty() || sequence.getLast().kind() != Kind.EOF) {
            throw new IllegalArgumentException("C++ token sequence must end in EOF");
        }
        return new CppParser(new TokenCursor<>(sequence)).translationUnit();
    }

    private TranslationUnit translationUnit() {
        final var functions = new ArrayList<Function>();
        while (tokens.peek().kind() != Kind.EOF) {
            functions.add(function());
        }
        // The unit covers all physical input, including leading and trailing trivia.
        final Fragment eof = tokens.peek().fragment();
        return new TranslationUnit(new Fragment(eof.source(), new Position(1, 1, 0), eof.end()), functions);
    }

    private Function function() {
        final CppToken type = tokens.peek();
        if (type.kind() != Kind.INT && type.kind() != Kind.VOID) {
            throw unexpected("int or void");
        }
        tokens.advance();
        final CppToken name = require(Kind.IDENTIFIER);
        require(Kind.LEFT_PAREN);
        require(Kind.RIGHT_PAREN);
        final Block body = block();
        return new Function(span(type.fragment(), body.fragment().orElseThrow()),
            name.spelling(), type.spelling(), body);
    }

    private Block block() {
        final CppToken start = require(Kind.LEFT_BRACE);
        final var statements = new ArrayList<Statement>();
        while (tokens.peek().kind() == Kind.RETURN) {
            statements.add(returnStatement());
        }
        // A missing brace is an error even at sticky EOF; the loop consumes only full statements.
        final CppToken end = require(Kind.RIGHT_BRACE);
        return new Block(span(start.fragment(), end.fragment()), statements);
    }

    private Return returnStatement() {
        final CppToken start = require(Kind.RETURN);
        final Expression expression = tokens.peek().kind() == Kind.SEMICOLON ? null : expression();
        final CppToken end = require(Kind.SEMICOLON);
        return new Return(span(start.fragment(), end.fragment()), expression);
    }

    /** Parses a supported expression, leaving its enclosing delimiter for the caller. */
    Expression expression() {
        return expressions.parse();
    }

    private Expression primary() {
        return switch (tokens.peek().kind()) {
            case DECIMAL_INTEGER -> integer();
            case IDENTIFIER -> {
                final CppToken identifier = tokens.advance();
                yield new Variable(identifier.fragment(), identifier.spelling());
            }
            case LEFT_PAREN -> {
                final CppToken open = tokens.advance();
                // A parenthesized expression starts a fresh precedence scope.
                final Expression inner = expression();
                final CppToken close = require(Kind.RIGHT_PAREN);
                yield new Grouping(span(open.fragment(), close.fragment()), inner);
            }
            default -> throw unexpected("expression");
        };
    }

    private IntegerLiteral integer() {
        final CppToken literal = require(Kind.DECIMAL_INTEGER);
        final String spelling = literal.spelling();
        // The lexer recognizes digit runs, but this parser does not implement octal literals.
        if (spelling.length() > 1 && spelling.charAt(0) == '0') {
            throw new SyntaxException("Only decimal integer literals and zero are supported", literal.fragment());
        }
        try {
            return new IntegerLiteral(literal.fragment(), Integer.parseInt(spelling));
        } catch (final NumberFormatException exception) {
            throw new SyntaxException("Integer literal does not fit the tree's int value", literal.fragment());
        }
    }

    private CppToken require(final Kind kind) {
        if (tokens.peek().kind() != kind) {
            throw unexpected(kind.name());
        }
        return tokens.advance();
    }

    private SyntaxException unexpected(final String expected) {
        final CppToken next = tokens.peek();
        return new SyntaxException("Expected " + expected + ", found " + next.kind(), next.fragment());
    }

    static Fragment span(final Fragment begin, final Fragment end) {
        return new Fragment(begin.source(), begin.begin(), end.end());
    }

    /** The first error, with its range in the original physical input. */
    public static final class SyntaxException extends IllegalArgumentException {

        private final Fragment fragment;

        private SyntaxException(final String message, final Fragment fragment) {
            super(message);
            this.fragment = fragment;
        }

        /** Returns the offending token or an empty range at unexpected EOF. */
        public Fragment fragment() {
            return fragment;
        }
    }
}
