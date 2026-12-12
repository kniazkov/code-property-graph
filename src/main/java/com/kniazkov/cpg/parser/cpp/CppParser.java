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
import com.kniazkov.cpg.tree.Continue;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Expression;
import com.kniazkov.cpg.tree.ExpressionCall;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.For;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Grouping;
import com.kniazkov.cpg.tree.If;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.MemberAccess;
import com.kniazkov.cpg.tree.MemberAccessKind;
import com.kniazkov.cpg.tree.MemberCall;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.PointerSpecifier;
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
 * simple declarations, expressions and control statements. It builds the shared tree directly.
 */
public final class CppParser {

    private final TokenCursor<CppToken> tokens;
    private final PrecedenceParser<CppToken, Kind, Expression> expressions;

    CppParser(final TokenCursor<CppToken> tokens) {
        this.tokens = tokens;
        this.expressions = new PrecedenceParser<>(this.tokens, CppToken::kind, this::postfix,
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
        while (tokens.peek().kind() != Kind.RIGHT_BRACE && tokens.peek().kind() != Kind.EOF) {
            statements.add(statement());
        }
        // A missing brace is an error even at sticky EOF; the loop consumes only full statements.
        final CppToken end = require(Kind.RIGHT_BRACE);
        return new Block(span(start.fragment(), end.fragment()), statements);
    }

    private Statement statement() {
        return switch (tokens.peek().kind()) {
            case LEFT_BRACE -> block();
            case RETURN -> returnStatement();
            case IF -> ifStatement();
            case FOR -> forStatement();
            case CONTINUE -> continueStatement();
            default -> startsDeclaration() ? declaration() : expressionStatement();
        };
    }

    private ExpressionStatement expressionStatement() {
        final CppToken start = tokens.peek();
        final Expression value = start.kind() == Kind.SEMICOLON ? null : expression();
        final CppToken end = require(Kind.SEMICOLON);
        return new ExpressionStatement(span(start.fragment(), end.fragment()), value);
    }

    private If ifStatement() {
        final CppToken start = require(Kind.IF);
        require(Kind.LEFT_PAREN);
        final Expression condition = expression();
        require(Kind.RIGHT_PAREN);
        // A nested if parses its own else before returning as this branch.
        // This attaches an else to the nearest unmatched if without moving tokens back.
        final Statement thenBranch = statement();
        final Statement elseBranch;
        if (tokens.peek().kind() == Kind.ELSE) {
            tokens.advance();
            elseBranch = statement();
        } else {
            elseBranch = null;
        }
        final Statement lastBranch = elseBranch == null ? thenBranch : elseBranch;
        return new If(span(start.fragment(), lastBranch.fragment().orElseThrow()), condition, thenBranch, elseBranch);
    }

    private For forStatement() {
        final CppToken start = require(Kind.FOR);
        require(Kind.LEFT_PAREN);
        final Statement initializer;
        if (tokens.peek().kind() == Kind.SEMICOLON) {
            tokens.advance();
            initializer = null;
        } else {
            // The initializer owns the first semicolon, unlike the condition or step.
            initializer = startsDeclaration() ? declaration() : expressionStatement();
        }
        final Expression condition = tokens.peek().kind() == Kind.SEMICOLON ? null : expression();
        require(Kind.SEMICOLON);
        final Expression step = tokens.peek().kind() == Kind.RIGHT_PAREN ? null : expression();
        require(Kind.RIGHT_PAREN);
        final Statement body = statement();
        return new For(span(start.fragment(), body.fragment().orElseThrow()), initializer, condition, step, body);
    }

    private Continue continueStatement() {
        final CppToken start = require(Kind.CONTINUE);
        final CppToken end = require(Kind.SEMICOLON);
        return new Continue(span(start.fragment(), end.fragment()));
    }

    private boolean startsDeclaration() {
        final Kind first = tokens.peek().kind();
        if (isBuiltinType(first) || first == Kind.CONST) {
            return true;
        }
        if (first != Kind.IDENTIFIER) {
            return false;
        }
        final Kind next = tokens.peek(1).kind();
        if (next == Kind.IDENTIFIER || next == Kind.CONST) {
            return true;
        }
        // In this prototype an ambiguous bare "T * x;" takes the declaration shape.
        // Do not consult the symbol table or confuse "a * b + c;" with a declarator.
        int lookahead = 1;
        while (tokens.peek(lookahead).kind() == Kind.STAR) {
            lookahead++;
            if (tokens.peek(lookahead).kind() == Kind.CONST) {
                lookahead++;
            }
        }
        if (lookahead == 1 || tokens.peek(lookahead).kind() != Kind.IDENTIFIER) {
            return false;
        }
        return switch (tokens.peek(lookahead + 1).kind()) {
            case ASSIGN, COMMA, SEMICOLON -> true;
            default -> false;
        };
    }

    private Declaration declaration() {
        final CppToken first = tokens.peek();
        final boolean leadingConst = first.kind() == Kind.CONST;
        if (leadingConst) {
            tokens.advance();
        }
        final CppToken name = tokens.peek();
        if (name.kind() != Kind.IDENTIFIER && !isBuiltinType(name.kind())) {
            throw unexpected("type name");
        }
        tokens.advance();
        final boolean trailingConst = !leadingConst && tokens.peek().kind() == Kind.CONST;
        final CppToken last = trailingConst ? tokens.advance() : name;
        final Fragment specifiers = span(first.fragment(), last.fragment());
        final String spelling = specifiers.source().text(specifiers);

        final var declarators = new ArrayList<Declarator>();
        declarators.add(declarator());
        while (tokens.peek().kind() == Kind.COMMA) {
            tokens.advance();
            declarators.add(declarator());
        }
        final CppToken end = require(Kind.SEMICOLON);
        return new Declaration(span(first.fragment(), end.fragment()), name.spelling(), spelling,
            leadingConst || trailingConst, declarators);
    }

    private Declarator declarator() {
        final CppToken start = tokens.peek();
        final var pointers = new ArrayList<PointerSpecifier>();
        while (tokens.peek().kind() == Kind.STAR) {
            final CppToken star = tokens.advance();
            // A const after a star belongs to this pointer level, not the base or its siblings.
            final boolean qualified = tokens.peek().kind() == Kind.CONST;
            final CppToken end = qualified ? tokens.advance() : star;
            pointers.add(new PointerSpecifier(span(star.fragment(), end.fragment()), qualified));
        }
        final CppToken name = require(Kind.IDENTIFIER);
        final Expression initializer;
        if (tokens.peek().kind() == Kind.ASSIGN) {
            // This '=' introduces a child, not an assignment expression targeting the declarator.
            tokens.advance();
            initializer = expression();
        } else {
            initializer = null;
        }
        final Fragment end = initializer == null ? name.fragment() : initializer.fragment().orElseThrow();
        return new Declarator(span(start.fragment(), end), name.spelling(), pointers, initializer);
    }

    private static boolean isBuiltinType(final Kind kind) {
        return switch (kind) {
            case BOOL, CHAR, INT, VOID -> true;
            default -> false;
        };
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

    private Expression postfix() {
        Expression operand = primary();
        while (true) {
            // Finish the entire postfix chain before applying a prefix or infix operator.
            final Kind kind = tokens.peek().kind();
            switch (kind) {
                case LEFT_PAREN -> operand = call(operand);
                case DOT, ARROW -> {
                    tokens.advance();
                    final CppToken member = require(Kind.IDENTIFIER);
                    final Fragment fragment = span(operand.fragment().orElseThrow(), member.fragment());
                    final var access = kind == Kind.DOT ? MemberAccessKind.DOT : MemberAccessKind.ARROW;
                    operand = new MemberAccess(fragment, operand, member.spelling(), access);
                }
                default -> {
                    return operand;
                }
            }
        }
    }

    private Expression call(final Expression callee) {
        require(Kind.LEFT_PAREN);
        final var arguments = new ArrayList<Expression>();
        if (tokens.peek().kind() != Kind.RIGHT_PAREN) {
            do {
                arguments.add(expression());
                if (tokens.peek().kind() != Kind.COMMA) {
                    break;
                }
                tokens.advance();
            } while (true);
        }
        final CppToken close = require(Kind.RIGHT_PAREN);
        final Fragment fragment = span(callee.fragment().orElseThrow(), close.fragment());
        // Preserve the written call shape even if no target can be resolved.
        // A Grouping stays a callee expression; never unwrap it into a named or member call.
        return switch (callee) {
            case Variable variable -> new NamedCall(fragment, variable.name(), arguments);
            case MemberAccess member -> new MemberCall(fragment, member.receiver(), member.name(),
                member.access(), arguments);
            default -> new ExpressionCall(fragment, callee, arguments);
        };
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
