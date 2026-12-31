/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.AlternativeNode;
import com.kniazkov.cpg.tree.BinaryOperator;
import com.kniazkov.cpg.tree.BooleanLiteral;
import com.kniazkov.cpg.tree.CharacterLiteral;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Expression;
import com.kniazkov.cpg.tree.FloatingLiteral;
import com.kniazkov.cpg.tree.Grouping;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Multiplication;
import com.kniazkov.cpg.tree.Negation;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Subtraction;
import com.kniazkov.cpg.tree.StringLiteral;
import com.kniazkov.cpg.tree.Subscript;
import com.kniazkov.cpg.tree.cpp.Sizeof;
import java.math.BigInteger;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** Computes integer arithmetic constants and exact Boolean and rounded floating literal values. */
public final class IntegerConstantPass implements Pass {

    @Override
    public void run(final Graph graph, final Writer writer) {
        final Map<Expression, Value> values = new IdentityHashMap<>();
        final var sizeof = new SizeofProof(graph);
        final var pending = new ArrayDeque<Visit>();
        pending.push(new Visit(graph.root(), false));
        while (!pending.isEmpty()) {
            final var visit = pending.pop();
            final Node node = visit.node();
            if (visit.childrenReady()) {
                if (node instanceof BooleanLiteral literal) {
                    // False is a proven Boolean constant, never a numeric zero or an absent value.
                    writer.addProperty(literal, Properties.BOOLEAN_CONSTANT_VALUE, literal.value());
                } else if (node instanceof FloatingLiteral literal) {
                    final var selection = FloatingLiteralAnalysis.inspect(graph, literal);
                    if (selection.value() != null) {
                        writer.addProperty(literal, Properties.FLOATING_CONSTANT_COEFFICIENT, selection.value().coefficient());
                        writer.addProperty(literal, Properties.FLOATING_CONSTANT_EXPONENT, selection.value().exponent());
                    }
                } else if (node instanceof Expression expression) {
                    if (expression instanceof Subscript subscript) {
                        recordStringElement(graph, writer, subscript, values);
                    }
                    final Value value = fold(graph, expression, values, sizeof);
                    if (value != null) {
                        values.put(expression, value);
                        if (value.unsigned()) {
                            writer.addProperty(expression, Properties.UNSIGNED_CONSTANT_VALUE, value.number());
                        } else {
                            writer.addProperty(expression, Properties.CONSTANT_VALUE, value.number().intValueExact());
                        }
                    }
                }
                continue;
            }
            // Unrecognized parents stay unknown, but independent children may still be constant.
            pending.push(new Visit(node, true));
            final List<? extends Node> alternatives = node instanceof AlternativeNode choice
                ? choice.alternatives() : List.of();
            for (final var role : new ArrayList<>(node.type().children()).reversed()) {
                for (final Node child : node.children(role.tag()).reversed()) {
                    if (alternatives.stream().noneMatch(candidate -> candidate == child)) {
                        pending.push(new Visit(child, false));
                    }
                }
            }
        }
    }

    private static Value fold(final Graph graph, final Expression expression, final Map<Expression, Value> values,
                              final SizeofProof sizeof) {
        return switch (expression) {
            case IntegerLiteral literal -> literal(graph, literal);
            case Sizeof size -> sizeof(graph, size, sizeof);
            case Grouping group -> values.get(group.expression());
            case Negation negation -> {
                final Value operand = values.get(negation.operand());
                yield operand == null ? null : operand.withNumber(operand.number().negate());
            }
            case Addition addition -> binary(addition, values);
            case Subtraction subtraction -> binary(subtraction, values);
            case Multiplication multiplication -> binary(multiplication, values);
            default -> null; // Never evaluate a call, mutation, variable read, or error node.
        };
    }

    private static void recordStringElement(final Graph graph, final Writer writer, final Subscript subscript,
                                            final Map<Expression, Value> values) {
        final Expression left = AddressCompatibility.ungroup(subscript.left());
        final Expression right = AddressCompatibility.ungroup(subscript.right());
        final StringLiteral literal;
        final Expression index;
        if (left instanceof StringLiteral string) {
            literal = string;
            index = subscript.right();
        } else if (right instanceof StringLiteral string) {
            literal = string;
            index = subscript.left();
        } else {
            return;
        }
        final var codes = literal.executionCodes().orElse(null);
        final ComputedType array = SizeofProof.nodeType(graph, literal);
        final ComputedType element = SizeofProof.nodeType(graph, subscript);
        if (codes == null || array == null || array.kind() != ComputedType.Kind.ARRAY || element == null
            || AddressCompatibility.related(graph, array, com.kniazkov.cpg.graph.Relation.TYPE_ELEMENT) != element
            || element.kind() != (literal.wide() ? ComputedType.Kind.WCHAR_T : ComputedType.Kind.CHAR)) {
            return;
        }
        final Value folded = values.get(index);
        final BigInteger number = folded != null ? folded.number() : switch (AddressCompatibility.ungroup(index)) {
            case IntegerLiteral integer -> IntegerLiteralAnalysis.inspect(graph, integer).selected() == null ? null : integer.exactValue();
            case BooleanLiteral bool -> bool.value() ? BigInteger.ONE : BigInteger.ZERO;
            case CharacterLiteral character -> character.exactValue();
            default -> null;
        };
        if (number != null && number.signum() >= 0 && number.compareTo(BigInteger.valueOf(codes.size())) < 0) {
            // This is the raw known unit of the literal object, not a generic int
            // constant, a runtime read or an inferred value of mutable storage.
            writer.addProperty(subscript, Properties.STRING_ELEMENT_CODE, codes.get(number.intValueExact()));
        }
    }

    private static Value sizeof(final Graph graph, final Sizeof expression, final SizeofProof sizeof) {
        final var proof = sizeof.inspect(expression, operand -> SizeofProof.nodeType(graph, operand));
        if (proof.resultType() == null || proof.size() == null) {
            return null;
        }
        return new Value(proof.resultType(), proof.resultType().layout(TypePool.model(graph, expression)).orElseThrow().bits(),
            proof.size());
    }

    private static Value literal(final Graph graph, final IntegerLiteral literal) {
        final var selection = IntegerLiteralAnalysis.inspect(graph, literal);
        final var type = selection.selected();
        if (type == CppIntegralType.INT && literal.property(Properties.VALUE).isPresent()
            || type == CppIntegralType.UNSIGNED_INT || type == CppIntegralType.UNSIGNED_LONG) {
            return new Value(type, type.layout(selection.model()).orElseThrow().bits(), literal.exactValue());
        }
        // A signed long or an unrepresentable/unknown literal is not a signed-int constant.
        return null;
    }

    private static Value binary(final BinaryOperator operator, final Map<Expression, Value> values) {
        final Value left = values.get(operator.left());
        final Value right = values.get(operator.right());
        if (left == null || right == null || left.type() != right.type() || left.bits() != right.bits()) {
            return null;
        }
        final BigInteger result = switch (operator) {
            case Addition ignored -> left.number().add(right.number());
            case Subtraction ignored -> left.number().subtract(right.number());
            case Multiplication ignored -> left.number().multiply(right.number());
            default -> throw new IllegalArgumentException("Unsupported constant operator");
        };
        return left.withNumber(result);
    }

    private record Value(CppIntegralType type, int bits, BigInteger number) {
        boolean unsigned() {
            return type.signedness().orElseThrow() == CppIntegralType.Signedness.UNSIGNED;
        }

        Value withNumber(final BigInteger result) {
            if (unsigned()) {
                // Use the ordinary language target width, not the host or preprocessor width.
                final BigInteger reduced = result.signum() >= 0 && result.bitLength() <= bits
                    ? result : result.mod(BigInteger.ONE.shiftLeft(bits));
                return new Value(type, bits, reduced);
            }
            // Signed overflow at any intermediate node invalidates the enclosing fold. Preserve
            // the legacy Java Integer representation even when the configured target int is wider.
            return result.bitLength() < Math.min(bits, Integer.SIZE) ? new Value(type, bits, result) : null;
        }
    }

    private record Visit(Node node, boolean childrenReady) {
    }
}
