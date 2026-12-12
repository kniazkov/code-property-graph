/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.parser.PrecedenceParser.Associativity;
import com.kniazkov.cpg.parser.PrecedenceParser.Infix;
import com.kniazkov.cpg.parser.PrecedenceParser.Prefix;
import com.kniazkov.cpg.parser.cpp.CppToken.Kind;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.Dereference;
import com.kniazkov.cpg.tree.Expression;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.Multiplication;
import com.kniazkov.cpg.tree.Negation;
import com.kniazkov.cpg.tree.PreIncrement;
import com.kniazkov.cpg.tree.Subtraction;
import java.util.Map;
import java.util.function.BiFunction;

/** Binding powers and node factories for the supported C++03 operators. */
final class CppOperators {

    private static final int ADDITIVE = 10;
    private static final int MULTIPLICATIVE = 20;
    private static final int UNARY = 30;

    // A token can have independent prefix and infix meanings; its position chooses the table.
    static final Map<Kind, Prefix<CppToken, Expression>> PREFIXES = Map.of(
        Kind.MINUS, prefix(Negation::new),
        Kind.STAR, prefix(Dereference::new),
        Kind.INCREMENT, prefix(PreIncrement::new));

    static final Map<Kind, Infix<CppToken, Expression>> INFIXES = Map.of(
        Kind.PLUS, infix(ADDITIVE, Addition::new),
        Kind.MINUS, infix(ADDITIVE, Subtraction::new),
        Kind.STAR, infix(MULTIPLICATIVE, Multiplication::new));

    private CppOperators() {
    }

    private static Prefix<CppToken, Expression> prefix(
        final BiFunction<Fragment, Expression, Expression> factory) {
        return new Prefix<>(UNARY, (operator, operand) ->
            factory.apply(CppParser.span(operator.fragment(), operand.fragment().orElseThrow()), operand));
    }

    private static Infix<CppToken, Expression> infix(final int precedence, final BinaryFactory factory) {
        return new Infix<>(precedence, Associativity.LEFT, (operator, left, right) ->
            factory.create(CppParser.span(left.fragment().orElseThrow(), right.fragment().orElseThrow()), left, right));
    }

    @FunctionalInterface
    private interface BinaryFactory {

        Expression create(Fragment fragment, Expression left, Expression right);
    }
}
