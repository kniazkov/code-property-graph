/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser;

import java.util.Map;
import java.util.Objects;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Shared binding-power parser. The language provides the operators, primary expressions,
 * delimiters and error rules. Associativity here is syntax, not operand evaluation order.
 */
public final class PrecedenceParser<T, K, E> {

    private final TokenCursor<T> tokens;
    private final Function<T, K> kind;
    private final Supplier<E> primary;
    private final Map<K, Prefix<T, E>> prefixes;
    private final Map<K, Infix<T, E>> infixes;

    /** Creates a parser over the same cursor used by the language's primary parser. */
    public PrecedenceParser(final TokenCursor<T> tokens, final Function<T, K> kind,
                            final Supplier<E> primary, final Map<K, Prefix<T, E>> prefixes,
                            final Map<K, Infix<T, E>> infixes) {
        this.tokens = Objects.requireNonNull(tokens, "tokens");
        this.kind = Objects.requireNonNull(kind, "kind");
        this.primary = Objects.requireNonNull(primary, "primary");
        this.prefixes = Map.copyOf(prefixes);
        this.infixes = Map.copyOf(infixes);
    }

    /** Parses one expression and leaves the first token outside it unconsumed. */
    public E parse() {
        return parse(0);
    }

    private E parse(final int minimum) {
        final Prefix<T, E> prefix = prefixes.get(kind.apply(tokens.peek()));
        E left;
        if (prefix == null) {
            left = primary.get();
        } else {
            final T operator = tokens.advance();
            left = prefix.create().apply(operator, parse(prefix.precedence()));
        }

        while (true) {
            final Infix<T, E> infix = infixes.get(kind.apply(tokens.peek()));
            if (infix == null || infix.precedence() < minimum) {
                return left;
            }
            final T operator = tokens.advance();
            // The right side of a left-associative operator must stop before another
            // operator at the same level. The enclosing loop will then attach it on the left.
            final int rightMinimum = infix.associativity() == Associativity.LEFT
                ? infix.precedence() + 1 : infix.precedence();
            left = infix.create().apply(operator, left, parse(rightMinimum));
        }
    }

    /** Binding power and constructor for a prefix operator. */
    public record Prefix<T, E>(int precedence, BiFunction<T, E, E> create) {

        public Prefix {
            Objects.requireNonNull(create, "create");
            checkPrecedence(precedence);
        }
    }

    /** Binding power, syntactic associativity and constructor for an infix operator. */
    public record Infix<T, E>(int precedence, Associativity associativity, InfixFactory<T, E> create) {

        public Infix {
            Objects.requireNonNull(associativity, "associativity");
            Objects.requireNonNull(create, "create");
            checkPrecedence(precedence);
        }
    }

    /** Chooses the shape of a chain of operators at the same precedence. */
    public enum Associativity {
        LEFT, RIGHT
    }

    /** Builds an infix expression from its token and its two source-ordered operands. */
    @FunctionalInterface
    public interface InfixFactory<T, E> {

        E apply(T operator, E left, E right);
    }

    private static void checkPrecedence(final int precedence) {
        if (precedence < 0 || precedence == Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Operator precedence must be nonnegative and below Integer.MAX_VALUE");
        }
    }
}
