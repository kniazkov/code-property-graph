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
import java.util.function.IntFunction;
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
    private final Map<K, Trailing<T, E>> trailing;
    private final IntFunction<E> operands = this::parse;

    /** Creates a parser over the same cursor used by the language's primary parser. */
    public PrecedenceParser(final TokenCursor<T> tokens, final Function<T, K> kind,
                            final Supplier<E> primary, final Map<K, Prefix<T, E>> prefixes,
                            final Map<K, ? extends Trailing<T, E>> trailing) {
        this.tokens = Objects.requireNonNull(tokens, "tokens");
        this.kind = Objects.requireNonNull(kind, "kind");
        this.primary = Objects.requireNonNull(primary, "primary");
        this.prefixes = Map.copyOf(prefixes);
        this.trailing = Map.copyOf(trailing);
    }

    /** Parses one expression and leaves the first token outside it unconsumed. */
    public E parse() {
        return parse(0);
    }

    /** Parses an operand at a supplied binding power, for language-specific unary forms. */
    public E parseAtLeast(final int minimum) {
        if (minimum < 0) {
            throw new IllegalArgumentException("Minimum binding power must be nonnegative");
        }
        return parse(minimum);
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
            final Trailing<T, E> next = trailing.get(kind.apply(tokens.peek()));
            if (next == null || next.precedence() < minimum) {
                return left;
            }
            final T operator = tokens.advance();
            left = next.continueAfter(operator, left, operands);
        }
    }

    /** Binding power and constructor for a prefix operator. */
    public record Prefix<T, E>(int precedence, BiFunction<T, E, E> create) {

        public Prefix {
            Objects.requireNonNull(create, "create");
            checkPrecedence(precedence);
        }
    }

    /** A table entry for an operator that follows an already parsed expression. */
    public sealed interface Trailing<T, E> permits Infix, Split {

        int precedence();

        E continueAfter(T operator, E left, IntFunction<E> operand);
    }

    /** Binding power, syntactic associativity and constructor for an infix operator. */
    public record Infix<T, E>(int precedence, Associativity associativity, InfixFactory<T, E> create)
        implements Trailing<T, E> {

        public Infix {
            Objects.requireNonNull(associativity, "associativity");
            Objects.requireNonNull(create, "create");
            checkPrecedence(precedence);
        }

        @Override
        public E continueAfter(final T operator, final E left, final IntFunction<E> operand) {
            // Higher minimum on the right leaves another same-level operator to the
            // enclosing loop, which attaches it on the left.
            final int rightMinimum = associativity == Associativity.LEFT ? precedence + 1 : precedence;
            return create.apply(operator, left, operand.apply(rightMinimum));
        }
    }

    /** An infix operator split by a required separator, with two independently bound operands. */
    public record Split<T, E>(int precedence, int middleMinimum, int rightMinimum, Runnable separator,
                              SplitFactory<T, E> create) implements Trailing<T, E> {

        public Split {
            Objects.requireNonNull(separator, "separator");
            Objects.requireNonNull(create, "create");
            checkPrecedence(precedence);
            checkPrecedence(middleMinimum);
            checkPrecedence(rightMinimum);
        }

        @Override
        public E continueAfter(final T operator, final E left, final IntFunction<E> operand) {
            final E middle = operand.apply(middleMinimum);
            separator.run();
            return create.apply(operator, left, middle, operand.apply(rightMinimum));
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

    /** Builds a split infix expression from its opening token and three source-ordered operands. */
    @FunctionalInterface
    public interface SplitFactory<T, E> {

        E apply(T operator, E left, E middle, E right);
    }

    private static void checkPrecedence(final int precedence) {
        if (precedence < 0 || precedence == Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Operator precedence must be nonnegative and below Integer.MAX_VALUE");
        }
    }
}
