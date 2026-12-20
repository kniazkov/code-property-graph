/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.tree.cpp.ConditionOperand;
import java.math.BigInteger;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** Pure evaluation of checked C++03 preprocessing syntax, with no directive side effects. */
final class ConditionArithmetic {
    private static final BigInteger MODULUS = BigInteger.ONE.shiftLeft(64);
    private static final BigInteger SIGN = MODULUS.shiftRight(1);
    private static final BigInteger MIN = SIGN.negate();
    private static final BigInteger MAX = SIGN.subtract(BigInteger.ONE);

    private ConditionArithmetic() {
    }

    static Value evaluate(final ConditionSyntax.Expression root, final List<String> tokens,
                          final List<ConditionOperand> operands) {
        final Map<String, Value> constants = new HashMap<>();
        constants.put("0", truth(false));
        constants.put("1", truth(true));
        for (final var operand : operands) {
            constants.put(tokens.get(operand.index()), new Value(operand.value(), operand.unsigned()));
        }
        final var types = types(root, constants);
        final var values = new IdentityHashMap<ConditionSyntax.Expression, Value>();
        final var pending = new ArrayDeque<ConditionSyntax.Expression>();
        pending.push(root);
        while (!pending.isEmpty()) {
            final var node = pending.peek();
            final Value result;
            switch (node) {
                case ConditionSyntax.Atom atom -> result = constants.get(atom.spelling());
                case ConditionSyntax.Group group -> {
                    if (enqueue(pending, values, group.expression())) {
                        continue;
                    }
                    result = values.get(group.expression());
                }
                case ConditionSyntax.Unary unary -> {
                    if (enqueue(pending, values, unary.operand())) {
                        continue;
                    }
                    result = unary(unary.operator(), values.get(unary.operand()));
                }
                case ConditionSyntax.Binary binary -> {
                    if (enqueue(pending, values, binary.left())) {
                        continue;
                    }
                    final var left = values.get(binary.left());
                    final var op = binary.operator();
                    if (op.equals("&&") && !left.nonzero() || op.equals("||") && left.nonzero()) {
                        result = truth(left.nonzero());
                    } else {
                        if (enqueue(pending, values, binary.right())) {
                            continue;
                        }
                        result = binary(op, left, values.get(binary.right()));
                    }
                }
                case ConditionSyntax.Choice choice -> {
                    if (enqueue(pending, values, choice.test())) {
                        continue;
                    }
                    final var selected = values.get(choice.test()).nonzero() ? choice.yes() : choice.no();
                    if (enqueue(pending, values, selected)) {
                        continue;
                    }
                    // The other arm influences the common result type, but its value is never requested.
                    final var value = values.get(selected);
                    result = checked(value.number(), types.get(choice));
                }
            }
            values.put(pending.pop(), result);
        }
        return values.get(root);
    }

    private static boolean enqueue(final ArrayDeque<ConditionSyntax.Expression> pending,
                                   final Map<ConditionSyntax.Expression, ?> known, final ConditionSyntax.Expression child) {
        if (known.containsKey(child)) {
            return false;
        }
        pending.push(child);
        return true;
    }

    private static Map<ConditionSyntax.Expression, Boolean> types(final ConditionSyntax.Expression root,
                                                                 final Map<String, Value> constants) {
        final var types = new IdentityHashMap<ConditionSyntax.Expression, Boolean>();
        final var pending = new ArrayDeque<ConditionSyntax.Expression>();
        pending.push(root);
        // Work stacks avoid overflowing the Java stack on a long parsed left-associative chain.
        while (!pending.isEmpty()) {
            final var node = pending.peek();
            final boolean unsigned;
            switch (node) {
                case ConditionSyntax.Atom atom -> {
                    final var value = constants.get(atom.spelling());
                    if (value == null) {
                        throw new Fault("missingOperandValue");
                    }
                    unsigned = value.unsigned();
                }
                case ConditionSyntax.Group group -> {
                    if (enqueue(pending, types, group.expression())) {
                        continue;
                    }
                    unsigned = types.get(group.expression());
                }
                case ConditionSyntax.Unary unary -> {
                    if (enqueue(pending, types, unary.operand())) {
                        continue;
                    }
                    unsigned = !unary.operator().equals("!") && types.get(unary.operand());
                }
                case ConditionSyntax.Binary binary -> {
                    if (enqueue(pending, types, binary.left()) || enqueue(pending, types, binary.right())) {
                        continue;
                    }
                    unsigned = switch (binary.operator()) {
                        case "&&", "||", "==", "!=", "<", "<=", ">", ">=" -> false;
                        case "<<", ">>" -> types.get(binary.left());
                        default -> types.get(binary.left()) || types.get(binary.right());
                    };
                }
                case ConditionSyntax.Choice choice -> {
                    if (enqueue(pending, types, choice.test()) || enqueue(pending, types, choice.yes())
                        || enqueue(pending, types, choice.no())) {
                        continue;
                    }
                    unsigned = types.get(choice.yes()) || types.get(choice.no());
                }
            }
            types.put(pending.pop(), unsigned);
        }
        return types;
    }

    private static Value unary(final String operator, final Value operand) {
        return switch (operator) {
            case "+" -> operand;
            case "-" -> checked(operand.number().negate(), operand.unsigned());
            case "~" -> checked(operand.number().not(), operand.unsigned());
            case "!" -> truth(!operand.nonzero());
            default -> throw new IllegalArgumentException(operator);
        };
    }

    private static Value binary(final String operator, final Value left, final Value right) {
        if (operator.equals("&&") || operator.equals("||")) {
            return truth(right.nonzero());
        }
        if (operator.equals("<<") || operator.equals(">>")) {
            if (right.number().signum() < 0 || right.number().compareTo(BigInteger.valueOf(64)) >= 0) {
                throw new Fault("invalidShiftCount");
            }
            final int shift = right.number().intValueExact();
            // This target uses arithmetic right shift for a negative signed operand.
            return checked(operator.equals("<<") ? left.number().shiftLeft(shift) : left.number().shiftRight(shift),
                left.unsigned());
        }
        final boolean unsigned = left.unsigned() || right.unsigned();
        final BigInteger a = checked(left.number(), unsigned).number();
        final BigInteger b = checked(right.number(), unsigned).number();
        if ((operator.equals("/") || operator.equals("%")) && b.signum() == 0) {
            throw new Fault("divisionByZero");
        }
        if (!unsigned && (operator.equals("/") || operator.equals("%")) && a.equals(MIN) && b.equals(BigInteger.ONE.negate())) {
            throw new Fault("signedOverflow");
        }
        return switch (operator) {
            case "==" -> truth(a.equals(b));
            case "!=" -> truth(!a.equals(b));
            case "<" -> truth(a.compareTo(b) < 0);
            case "<=" -> truth(a.compareTo(b) <= 0);
            case ">" -> truth(a.compareTo(b) > 0);
            case ">=" -> truth(a.compareTo(b) >= 0);
            case "+" -> checked(a.add(b), unsigned);
            case "-" -> checked(a.subtract(b), unsigned);
            case "*" -> checked(a.multiply(b), unsigned);
            case "/" -> checked(a.divide(b), unsigned);
            case "%" -> checked(a.remainder(b), unsigned);
            case "&" -> checked(a.and(b), unsigned);
            case "|" -> checked(a.or(b), unsigned);
            case "^" -> checked(a.xor(b), unsigned);
            default -> throw new IllegalArgumentException(operator);
        };
    }

    private static Value truth(final boolean nonzero) {
        return new Value(nonzero ? BigInteger.ONE : BigInteger.ZERO, false);
    }

    private static Value checked(final BigInteger number, final boolean unsigned) {
        if (unsigned) {
            return new Value(number.mod(MODULUS), true);
        }
        if (number.compareTo(MIN) < 0 || number.compareTo(MAX) > 0) {
            throw new Fault("signedOverflow");
        }
        return new Value(number, false);
    }

    record Value(BigInteger number, boolean unsigned) {
        boolean nonzero() {
            return number.signum() != 0;
        }
    }

    static final class Fault extends RuntimeException {
        private static final long serialVersionUID = 1L;

        Fault(final String code) {
            super(code);
        }
    }
}
