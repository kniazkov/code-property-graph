/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** Preprocessor expression syntax. Nodes have no numeric or short-circuit evaluation behavior. */
public final class ConditionSyntax {
    private static final Set<String> UNARY = Set.of("+", "-", "!", "~");
    private static final Map<String, String> ALTERNATE = Map.of("not", "!", "compl", "~",
        "bitand", "&", "bitor", "|", "xor", "^", "and", "&&", "or", "||", "not_eq", "!=");
    private static final Map<String, Integer> PRECEDENCE = Map.ofEntries(
        Map.entry("||", 1), Map.entry("&&", 2), Map.entry("|", 3), Map.entry("^", 4), Map.entry("&", 5),
        Map.entry("==", 6), Map.entry("!=", 6), Map.entry("<", 7), Map.entry("<=", 7),
        Map.entry(">", 7), Map.entry(">=", 7), Map.entry("<<", 8), Map.entry(">>", 8),
        Map.entry("+", 9), Map.entry("-", 9), Map.entry("*", 10), Map.entry("/", 10), Map.entry("%", 10));
    private static final Set<String> TYPE_WORDS = Set.of("bool", "char", "wchar_t", "short", "int", "long",
        "signed", "unsigned", "float", "double", "void", "const", "volatile");
    private static final int MAX_DEPTH = 256;

    private final List<String> tokens;
    private int index;

    private ConditionSyntax(final List<String> tokens) {
        this.tokens = tokens;
    }

    static Expression parse(final List<String> tokens) {
        final var parser = new ConditionSyntax(tokens);
        final var result = parser.conditional(0);
        if (parser.index != tokens.size()) {
            throw new InvalidCondition();
        }
        return result;
    }

    static boolean typeWord(final String spelling) {
        return TYPE_WORDS.contains(spelling);
    }

    private Expression conditional(final int depth) {
        final var test = binary(1, depth);
        if (!accept("?")) {
            return test;
        }
        // Both arms are syntax, even when evaluation will not need one of them.
        final var yes = conditional(depth + 1);
        require(":");
        return new Choice(test, yes, conditional(depth + 1));
    }

    private Expression binary(final int minimum, final int depth) {
        Expression left = unary(depth);
        while (true) {
            final String operator = peek();
            final int precedence = PRECEDENCE.getOrDefault(operator, 0);
            if (precedence < minimum) {
                return left;
            }
            index++;
            // Increasing the right operand threshold makes all of these binary operators left associative.
            left = new Binary(operator, left, binary(precedence + 1, depth));
        }
    }

    private Expression unary(final int depth) {
        if (depth > MAX_DEPTH) {
            throw new InvalidCondition();
        }
        final String token = peek();
        if (UNARY.contains(token)) {
            index++;
            return new Unary(token, unary(depth + 1));
        }
        if (accept("(")) {
            if (looksLikeCast()) {
                throw new InvalidCondition();
            }
            final var inner = conditional(depth + 1);
            require(")");
            return new Group(inner);
        }
        if (!token.isEmpty() && (Character.isDigit(token.charAt(0)) || token.startsWith("'")
            || token.startsWith("L'") || typeWord(token))) {
            index++;
            return new Atom(typeWord(token) ? "0" : token);
        }
        throw new InvalidCondition();
    }

    private boolean looksLikeCast() {
        if (!typeWord(peek())) {
            return false;
        }
        int cursor = index;
        while (cursor < tokens.size() && (typeWord(tokens.get(cursor)) || tokens.get(cursor).equals("*")
            || tokens.get(cursor).equals("&"))) {
            cursor++;
        }
        if (cursor + 1 >= tokens.size() || !tokens.get(cursor).equals(")")) {
            return false;
        }
        final String following = canonical(tokens.get(cursor + 1));
        return !following.isEmpty() && (UNARY.contains(following) || following.equals("(")
            || Character.isDigit(following.charAt(0)) || following.startsWith("'") || following.startsWith("L'"));
    }

    private String peek() {
        return index < tokens.size() ? canonical(tokens.get(index)) : "";
    }

    private static String canonical(final String token) {
        return ALTERNATE.getOrDefault(token, token);
    }

    private boolean accept(final String token) {
        if (!peek().equals(token)) {
            return false;
        }
        index++;
        return true;
    }

    private void require(final String token) {
        if (!accept(token)) {
            throw new InvalidCondition();
        }
    }

    public sealed interface Expression permits Atom, Unary, Binary, Group, Choice {
    }
    public record Atom(String spelling) implements Expression {
    }
    public record Unary(String operator, Expression operand) implements Expression {
    }
    public record Binary(String operator, Expression left, Expression right) implements Expression {
    }
    public record Group(Expression expression) implements Expression {
    }
    public record Choice(Expression test, Expression yes, Expression no) implements Expression {
    }

    static final class InvalidCondition extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }
}
