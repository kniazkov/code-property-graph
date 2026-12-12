/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.parser.PrecedenceParser.Associativity;
import com.kniazkov.cpg.parser.PrecedenceParser.Infix;
import com.kniazkov.cpg.parser.PrecedenceParser.Prefix;
import com.kniazkov.cpg.parser.PrecedenceParser.Split;
import com.kniazkov.cpg.parser.PrecedenceParser.Trailing;
import com.kniazkov.cpg.parser.cpp.CppToken.Kind;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.AdditionAssignment;
import com.kniazkov.cpg.tree.Assignment;
import com.kniazkov.cpg.tree.Conditional;
import com.kniazkov.cpg.tree.Dereference;
import com.kniazkov.cpg.tree.EqualTo;
import com.kniazkov.cpg.tree.Expression;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.GreaterThan;
import com.kniazkov.cpg.tree.LessThan;
import com.kniazkov.cpg.tree.LessThanOrEqual;
import com.kniazkov.cpg.tree.LogicalAnd;
import com.kniazkov.cpg.tree.LogicalOr;
import com.kniazkov.cpg.tree.Multiplication;
import com.kniazkov.cpg.tree.Negation;
import com.kniazkov.cpg.tree.PreIncrement;
import com.kniazkov.cpg.tree.Subtraction;
import java.util.EnumMap;
import java.util.Map;
import java.util.function.BiFunction;

/** Binding powers and node factories for the supported C++03 operators. */
final class CppOperators {

    private static final int ASSIGNMENT = 1;
    private static final int CONDITIONAL = 2;
    private static final int LOGICAL_OR = 3;
    private static final int LOGICAL_AND = 4;
    private static final int EQUALITY = 5;
    private static final int RELATIONAL = 6;
    private static final int ADDITIVE = 10;
    private static final int MULTIPLICATIVE = 20;
    private static final int UNARY = 30;

    // A token can have independent prefix and infix meanings; its position chooses the table.
    static final Map<Kind, Prefix<CppToken, Expression>> PREFIXES = Map.of(
        Kind.MINUS, prefix(Negation::new),
        Kind.STAR, prefix(Dereference::new),
        Kind.INCREMENT, prefix(PreIncrement::new));

    private static final Map<Kind, Infix<CppToken, Expression>> INFIXES = Map.ofEntries(
        Map.entry(Kind.PLUS, infix(ADDITIVE, Associativity.LEFT, Addition::new)),
        Map.entry(Kind.MINUS, infix(ADDITIVE, Associativity.LEFT, Subtraction::new)),
        Map.entry(Kind.STAR, infix(MULTIPLICATIVE, Associativity.LEFT, Multiplication::new)),
        Map.entry(Kind.GREATER, infix(RELATIONAL, Associativity.LEFT, GreaterThan::new)),
        Map.entry(Kind.LESS, infix(RELATIONAL, Associativity.LEFT, LessThan::new)),
        Map.entry(Kind.LESS_EQUAL, infix(RELATIONAL, Associativity.LEFT, LessThanOrEqual::new)),
        Map.entry(Kind.EQUAL, infix(EQUALITY, Associativity.LEFT, EqualTo::new)),
        Map.entry(Kind.AND_AND, infix(LOGICAL_AND, Associativity.LEFT, LogicalAnd::new)),
        Map.entry(Kind.OR_OR, infix(LOGICAL_OR, Associativity.LEFT, LogicalOr::new)),
        Map.entry(Kind.ASSIGN, infix(ASSIGNMENT, Associativity.RIGHT, Assignment::new)),
        Map.entry(Kind.PLUS_ASSIGN, infix(ASSIGNMENT, Associativity.RIGHT, AdditionAssignment::new)));

    private CppOperators() {
    }

    static Map<Kind, Trailing<CppToken, Expression>> trailing(final Runnable colon) {
        final var operators = new EnumMap<Kind, Trailing<CppToken, Expression>>(Kind.class);
        operators.putAll(INFIXES);
        // C++03 parses a full expression between '?' and ':', but an assignment-expression
        // after ':'. Thus the last arm can itself be an assignment or a conditional.
        operators.put(Kind.QUESTION, new Split<>(CONDITIONAL, 0, ASSIGNMENT, colon,
            (operator, condition, whenTrue, whenFalse) ->
                new Conditional(span(condition, whenFalse), condition, whenTrue, whenFalse)));
        return operators;
    }

    private static Prefix<CppToken, Expression> prefix(
        final BiFunction<Fragment, Expression, Expression> factory) {
        return new Prefix<>(UNARY, (operator, operand) ->
            factory.apply(CppParser.span(operator.fragment(), operand.fragment().orElseThrow()), operand));
    }

    private static Infix<CppToken, Expression> infix(final int precedence, final Associativity associativity,
                                                    final BinaryFactory factory) {
        return new Infix<>(precedence, associativity,
            (operator, left, right) -> factory.create(span(left, right), left, right));
    }

    private static Fragment span(final Expression first, final Expression last) {
        return CppParser.span(first.fragment().orElseThrow(), last.fragment().orElseThrow());
    }

    @FunctionalInterface
    private interface BinaryFactory {

        Expression create(Fragment fragment, Expression left, Expression right);
    }
}
