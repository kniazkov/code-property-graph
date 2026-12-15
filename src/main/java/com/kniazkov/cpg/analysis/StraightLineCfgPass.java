/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Call;
import com.kniazkov.cpg.tree.Constructor;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Expression;
import com.kniazkov.cpg.tree.ExpressionCall;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.FunctionEntry;
import com.kniazkov.cpg.tree.FunctionExit;
import com.kniazkov.cpg.tree.Conditional;
import com.kniazkov.cpg.tree.LogicalAnd;
import com.kniazkov.cpg.tree.LogicalOr;
import com.kniazkov.cpg.tree.MemberCall;
import com.kniazkov.cpg.tree.MemberInitializer;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.Statement;
import com.kniazkov.cpg.tree.SyntaxError;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.UnorderedEvaluation;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Publishes guaranteed straight-line transitions without following call-graph edges. */
public final class StraightLineCfgPass implements Pass {

    @Override
    public void run(final Graph graph, final Writer writer) {
        final var pending = new ArrayDeque<Node>();
        pending.push(graph.root());
        while (!pending.isEmpty()) {
            final Node node = pending.pop();
            switch (node) {
                case Function function -> function.bodyOptional().ifPresent(body ->
                    build(writer, function, body, List.of(), function.returnTypeName().equals("void")
                        || function.name().equals("main") && function.returnTypeName().equals("int")
                            && graph.parent(function).orElse(null) instanceof TranslationUnit));
                case Constructor ctor -> build(writer, ctor, ctor.body(), orderedInitializers(graph, ctor), true);
                default -> {
                    for (final var role : new ArrayList<>(node.type().children()).reversed()) {
                        for (final Node child : node.children(role.tag()).reversed()) {
                            pending.push(child);
                        }
                    }
                }
            }
        }
    }

    private static List<MemberInitializer> orderedInitializers(final Graph graph, final Constructor ctor) {
        if (ctor.initializers().isEmpty()) {
            return List.of();
        }
        if (!(graph.parent(ctor).orElse(null) instanceof CppClass clazz)) {
            return ctor.initializers().size() == 1 ? ctor.initializers() : null;
        }
        final Map<String, MemberInitializer> pending = new HashMap<>();
        for (final var initializer : ctor.initializers()) {
            if (pending.put(initializer.name(), initializer) != null) {
                return null;
            }
        }
        final var ordered = new ArrayList<MemberInitializer>();
        // C++03 initializes fields in declaration order, not in the written initializer-list order.
        for (final Node member : clazz.members()) {
            if (member instanceof Declaration group && !group.isTypedef()) {
                for (final var field : group.declarators()) {
                    final var initializer = pending.remove(field.name());
                    if (initializer != null) {
                        ordered.add(initializer);
                    }
                }
            }
        }
        return pending.isEmpty() ? ordered : null;
    }

    private static void build(final Writer writer, final Node definition, final Block body,
                              final List<MemberInitializer> initializers, final boolean mayFallThrough) {
        final var entry = new FunctionEntry(null);
        final var exit = new FunctionExit(null);
        writer.addEdge(definition, entry, Relation.HAS_ENTRY);
        writer.addEdge(definition, exit, Relation.HAS_EXIT);
        if (initializers == null) {
            return;
        }
        Node tail = entry;
        for (final MemberInitializer init : initializers) {
            tail = evaluate(writer, tail, init, init.arguments());
        }
        tail = statements(writer, tail, body, exit);
        if (tail != null && mayFallThrough) {
            next(writer, tail, exit);
        }
    }

    private static Node statements(final Writer writer, Node tail, final Block block, final Node exit) {
        for (final Statement statement : block.statements()) {
            if (tail == null) {
                break;
            }
            switch (statement) {
                case Block inner -> tail = statements(writer, tail, inner, exit);
                case Declaration declaration -> {
                    if (!declaration.isTypedef()) {
                        for (final var declarator : declaration.declarators()) {
                            tail = evaluate(writer, tail, declarator, declarator.initializer().stream().toList());
                        }
                    }
                }
                case ExpressionStatement expression -> {
                    if (expression.expression().isPresent()) {
                        final var value = expression.expression().orElseThrow();
                        tail = evaluate(writer, tail, value, children(value));
                    }
                }
                case Return returned -> {
                    final Node last = evaluate(writer, tail, returned, returned.expression().stream().toList());
                    if (last != null) {
                        next(writer, last, exit);
                    }
                    tail = null;
                }
                default -> tail = null; // No invented fallthrough through unsupported control flow.
            }
        }
        return tail;
    }

    private static Node evaluate(final Writer writer, final Node preceding, final Node site,
                                 final List<Expression> operands) {
        if (preceding == null || operands.stream().anyMatch(operand -> !supported(operand))
            || site instanceof Expression expression && !supported(expression)) {
            return null;
        }
        next(writer, preceding, region(writer, site, operands));
        return site;
    }

    private static Node region(final Writer writer, final Node site, final List<Expression> operands) {
        if (operands.isEmpty()) {
            return site;
        }
        if (operands.size() == 1) {
            final Expression operand = operands.getFirst();
            final Node start = region(writer, operand, children(operand));
            next(writer, operand, site);
            return start;
        }
        // Membership means evaluate all regions; it is not an alternative branch or an arbitrary order.
        final var group = new UnorderedEvaluation(null);
        for (final Expression operand : operands) {
            writer.addEdge(group, region(writer, operand, children(operand)), Relation.CFG_EVALUATES);
        }
        next(writer, group, site);
        return group;
    }

    private static boolean supported(final Expression expression) {
        return !(expression instanceof SyntaxError || expression instanceof LogicalAnd
            || expression instanceof LogicalOr || expression instanceof Conditional)
            && children(expression).stream().allMatch(StraightLineCfgPass::supported);
    }

    private static List<Expression> children(final Expression expression) {
        if (expression instanceof Call call) {
            final var children = new ArrayList<Expression>();
            if (call instanceof MemberCall member) {
                children.add(member.receiver());
            } else if (call instanceof ExpressionCall indirect) {
                children.add(indirect.callee());
            }
            children.addAll(call.arguments());
            return children;
        }
        return expression.type().children().stream().flatMap(role -> expression.children(role.tag()).stream())
            .filter(Expression.class::isInstance).map(Expression.class::cast).toList();
    }

    private static void next(final Writer writer, final Node source, final Node target) {
        writer.addEdge(source, target, Relation.CFG_NEXT);
    }
}
