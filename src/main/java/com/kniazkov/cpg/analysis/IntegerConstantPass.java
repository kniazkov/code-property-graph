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
import com.kniazkov.cpg.tree.Expression;
import com.kniazkov.cpg.tree.Grouping;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Multiplication;
import com.kniazkov.cpg.tree.Negation;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Subtraction;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** Computes constants for the parser's signed 32-bit int literals and pure arithmetic. */
public final class IntegerConstantPass implements Pass {

    @Override
    public void run(final Graph graph, final Writer writer) {
        final Map<Expression, Integer> values = new IdentityHashMap<>();
        final var pending = new ArrayDeque<Visit>();
        pending.push(new Visit(graph.root(), false));
        while (!pending.isEmpty()) {
            final var visit = pending.pop();
            final Node node = visit.node();
            if (visit.childrenReady()) {
                if (node instanceof Expression expression) {
                    final Integer value = fold(graph, expression, values);
                    if (value != null) {
                        values.put(expression, value);
                        writer.addProperty(expression, Properties.CONSTANT_VALUE, value);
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

    private static Integer fold(final Graph graph, final Expression expression, final Map<Expression, Integer> values) {
        try {
            return switch (expression) {
                // No signed-int constant or enclosing fold for an unsupported magnitude.
                case IntegerLiteral literal -> IntegerLiteralAnalysis.definiteInt(graph, literal) ? literal.value() : null;
                case Grouping group -> values.get(group.expression());
                case Negation negation -> {
                    final Integer operand = values.get(negation.operand());
                    yield operand == null ? null : Math.negateExact(operand);
                }
                case Addition addition -> binary(addition, values);
                case Subtraction subtraction -> binary(subtraction, values);
                case Multiplication multiplication -> binary(multiplication, values);
                default -> null; // Never evaluate a call, mutation, variable read, or error node.
            };
        } catch (final ArithmeticException overflow) {
            // Signed overflow at any intermediate node invalidates the enclosing fold.
            return null;
        }
    }

    private static Integer binary(final BinaryOperator operator, final Map<Expression, Integer> values) {
        final Integer left = values.get(operator.left());
        final Integer right = values.get(operator.right());
        if (left == null || right == null) {
            return null;
        }
        return switch (operator) {
            case Addition ignored -> Math.addExact(left, right);
            case Subtraction ignored -> Math.subtractExact(left, right);
            case Multiplication ignored -> Math.multiplyExact(left, right);
            default -> throw new IllegalArgumentException("Unsupported constant operator");
        };
    }

    private record Visit(Node node, boolean childrenReady) {
    }
}
