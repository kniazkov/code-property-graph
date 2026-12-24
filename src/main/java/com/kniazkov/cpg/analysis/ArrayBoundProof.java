/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.AdditionAssignment;
import com.kniazkov.cpg.tree.Assignment;
import com.kniazkov.cpg.tree.BinaryOperator;
import com.kniazkov.cpg.tree.BooleanLiteral;
import com.kniazkov.cpg.tree.CharacterLiteral;
import com.kniazkov.cpg.tree.ErrorExpression;
import com.kniazkov.cpg.tree.Expression;
import com.kniazkov.cpg.tree.FloatingLiteral;
import com.kniazkov.cpg.tree.Grouping;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Multiplication;
import com.kniazkov.cpg.tree.Negation;
import com.kniazkov.cpg.tree.PreIncrement;
import com.kniazkov.cpg.tree.StringLiteral;
import com.kniazkov.cpg.tree.Subtraction;
import java.math.BigInteger;
import java.util.ArrayDeque;
import java.util.IdentityHashMap;
import java.util.Map;

/** Pure target-language proof of a bounded literal-only integral array dimension. */
final class ArrayBoundProof {
    enum Status { PROVEN, UNKNOWN, CHILD_ERROR, OVERFLOW, NON_INTEGRAL, NON_CONSTANT }

    // Explicit effort limit for adversarial custom target widths. Never narrow or
    // allocate a huge modulo merely to classify an unsupported proof.
    private static final int MAX_PROOF_BITS = 1 << 20;

    record Proof(Status status, CppIntegralType type, int bits, boolean unsigned, BigInteger number) {
        static Proof unknown(final Status status) { return new Proof(status, null, 0, false, null); }

        Proof withNumber(final BigInteger value) {
            if (unsigned) {
                if (value.signum() >= 0 && value.bitLength() <= bits) {
                    if (value.bitLength() > MAX_PROOF_BITS) {
                        return unknown(Status.UNKNOWN);
                    }
                    return new Proof(Status.PROVEN, type, bits, true, value);
                }
                if (bits > MAX_PROOF_BITS) {
                    return unknown(Status.UNKNOWN);
                }
                return new Proof(Status.PROVEN, type, bits, true, value.mod(BigInteger.ONE.shiftLeft(bits)));
            }
            if (value.bitLength() >= bits) {
                return unknown(Status.OVERFLOW);
            }
            return value.bitLength() <= MAX_PROOF_BITS ? new Proof(Status.PROVEN, type, bits, false, value) : unknown(Status.UNKNOWN);
        }

        boolean arithmetic() {
            return status == Status.PROVEN && (type == CppIntegralType.INT || type == CppIntegralType.LONG
                || type == CppIntegralType.UNSIGNED_INT || type == CppIntegralType.UNSIGNED_LONG);
        }
    }

    private record Visit(Expression expression, boolean childrenReady) { }

    private ArrayBoundProof() { }

    static Proof prove(final Graph graph, final Expression bound) {
        final Map<Expression, Proof> values = new IdentityHashMap<>();
        final var pending = new ArrayDeque<Visit>();
        pending.push(new Visit(bound, false));
        while (!pending.isEmpty()) {
            final Visit visit = pending.pop();
            final Expression expression = visit.expression();
            if (visit.childrenReady()) {
                values.put(expression, fold(graph, expression, values));
            } else {
                pending.push(new Visit(expression, true));
                for (final var role : expression.type().children()) {
                    for (final var child : expression.children(role.tag())) {
                        if (child instanceof Expression value) {
                            pending.push(new Visit(value, false));
                        }
                    }
                }
            }
        }
        return values.get(bound);
    }

    private static Proof fold(final Graph graph, final Expression expression, final Map<Expression, Proof> values) {
        // Do not duplicate a syntax or literal diagnostic already owned by a child occurrence.
        for (final var role : expression.type().children()) {
            for (final var child : expression.children(role.tag())) {
                if (child instanceof Expression item && values.get(item).status() == Status.CHILD_ERROR) {
                    return Proof.unknown(Status.CHILD_ERROR);
                }
            }
        }
        return switch (expression) {
            case ErrorExpression ignored -> Proof.unknown(Status.CHILD_ERROR);
            case IntegerLiteral literal -> integer(graph, literal);
            case BooleanLiteral literal -> new Proof(Status.PROVEN, CppIntegralType.BOOL, 0, false,
                literal.value() ? BigInteger.ONE : BigInteger.ZERO);
            case CharacterLiteral literal -> character(graph, literal);
            case FloatingLiteral literal -> Proof.unknown(FloatingLiteralAnalysis.inspect(graph, literal).outOfRange()
                ? Status.CHILD_ERROR : Status.NON_INTEGRAL);
            case StringLiteral ignored -> Proof.unknown(Status.NON_INTEGRAL);
            case Grouping group -> values.get(group.expression());
            case Negation negation -> {
                final Proof operand = values.get(negation.operand());
                yield operand.arithmetic() ? operand.withNumber(operand.number().negate())
                    : operand.status() == Status.PROVEN ? Proof.unknown(Status.UNKNOWN) : operand;
            }
            case Addition addition -> binary(addition, values);
            case Subtraction subtraction -> binary(subtraction, values);
            case Multiplication multiplication -> binary(multiplication, values);
            case Assignment ignored -> Proof.unknown(Status.NON_CONSTANT);
            case AdditionAssignment ignored -> Proof.unknown(Status.NON_CONSTANT);
            case PreIncrement ignored -> Proof.unknown(Status.NON_CONSTANT);
            default -> Proof.unknown(Status.UNKNOWN); // Named constants, mixed promotions, sizeof and other proof rules are later work.
        };
    }

    private static Proof integer(final Graph graph, final IntegerLiteral literal) {
        final var selection = IntegerLiteralAnalysis.inspect(graph, literal);
        if (selection.selected() == null) {
            return Proof.unknown(selection.unrepresentable() ? Status.CHILD_ERROR : Status.UNKNOWN);
        }
        final var layout = selection.selected().layout(selection.model()).orElseThrow();
        return known(selection.selected(), layout, literal.exactValue());
    }

    private static Proof character(final Graph graph, final CharacterLiteral literal) {
        final CppIntegralType type = literal.wide() ? CppIntegralType.WCHAR_T
            : literal.characterCount() == 1 ? CppIntegralType.CHAR : CppIntegralType.INT;
        final var layout = type.layout(TypePool.model(graph, literal)).orElseThrow();
        return known(type, layout, literal.exactValue());
    }

    private static Proof known(final CppIntegralType type, final CppIntegralType.Layout layout, final BigInteger number) {
        return number.bitLength() > MAX_PROOF_BITS ? Proof.unknown(Status.UNKNOWN)
            : new Proof(Status.PROVEN, type, layout.bits(), layout.signedness() == CppIntegralType.Signedness.UNSIGNED, number);
    }

    private static Proof binary(final BinaryOperator operator, final Map<Expression, Proof> values) {
        final Proof left = values.get(operator.left());
        final Proof right = values.get(operator.right());
        if (left.status() != Status.PROVEN) {
            return left;
        }
        if (right.status() != Status.PROVEN) {
            return right;
        }
        if (!left.arithmetic() || !right.arithmetic() || left.type() != right.type() || left.bits() != right.bits()) {
            return Proof.unknown(Status.UNKNOWN);
        }
        if (operator instanceof Multiplication && (long) left.number().bitLength() + right.number().bitLength() > MAX_PROOF_BITS) {
            return Proof.unknown(Status.UNKNOWN);
        }
        final BigInteger number = switch (operator) {
            case Addition ignored -> left.number().add(right.number());
            case Subtraction ignored -> left.number().subtract(right.number());
            case Multiplication ignored -> left.number().multiply(right.number());
            default -> throw new IllegalStateException("Unknown constant operator");
        };
        return left.withNumber(number);
    }
}
