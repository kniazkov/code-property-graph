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
import com.kniazkov.cpg.tree.Conditional;
import com.kniazkov.cpg.tree.Constructor;
import com.kniazkov.cpg.tree.Continue;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Expression;
import com.kniazkov.cpg.tree.ExpressionCall;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.For;
import com.kniazkov.cpg.tree.While;
import com.kniazkov.cpg.tree.Switch;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.FunctionEntry;
import com.kniazkov.cpg.tree.FunctionExit;
import com.kniazkov.cpg.tree.If;
import com.kniazkov.cpg.tree.LogicalAnd;
import com.kniazkov.cpg.tree.LogicalOr;
import com.kniazkov.cpg.tree.MemberCall;
import com.kniazkov.cpg.tree.MemberInitializer;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.DefaultEvaluation;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.Statement;
import com.kniazkov.cpg.tree.SyntaxError;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.UnorderedEvaluation;
import com.kniazkov.cpg.tree.cpp.CppClass;
import com.kniazkov.cpg.tree.cpp.AsmDeclaration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Publishes intraprocedural sequencing and branches without following call-graph edges. */
public final class StraightLineCfgPass implements Pass {

    private final boolean contextualDefaults;

    public StraightLineCfgPass() {
        this(false);
    }

    StraightLineCfgPass(final boolean contextualDefaults) {
        this.contextualDefaults = contextualDefaults;
    }

    @Override
    public void run(final Graph graph, final Writer writer) {
        final var builder = new Builder(graph, writer, contextualDefaults);
        final var pending = new ArrayDeque<Node>();
        pending.push(graph.root());
        while (!pending.isEmpty()) {
            final Node node = pending.pop();
            switch (node) {
                case Function function -> function.bodyOptional().ifPresent(body ->
                    builder.build(function, body, List.of(), "void".equals(function.normalizedReturnType())
                        || function.name().equals("main") && "int".equals(function.normalizedReturnType())
                            && graph.parent(function).orElse(null) instanceof TranslationUnit));
                case Constructor ctor -> builder.build(ctor, ctor.body(), orderedInitializers(graph, ctor), true);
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

    private static boolean supported(final Expression expression) {
        return !(expression instanceof SyntaxError || expression instanceof com.kniazkov.cpg.tree.cpp.AmbiguousSizeof
            || expression instanceof com.kniazkov.cpg.tree.cpp.DivergentSizeof
            || expression instanceof com.kniazkov.cpg.tree.cpp.NewExpression
            || expression instanceof com.kniazkov.cpg.tree.cpp.AmbiguousNew
            || expression instanceof com.kniazkov.cpg.tree.cpp.OpaquePlacementNew
            || expression instanceof com.kniazkov.cpg.tree.cpp.Typeid
            || expression instanceof com.kniazkov.cpg.tree.cpp.AmbiguousTypeid)
            && children(expression).stream().allMatch(StraightLineCfgPass::supported);
    }

    private static List<Expression> children(final Expression expression) {
        if (expression instanceof com.kniazkov.cpg.tree.cpp.Sizeof) {
            // A sizeof node may be evaluated, but neither operand role is.
            return List.of();
        }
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

    private static final class Builder {
        private final Graph graph;
        private final Writer writer;
        private final boolean contextualDefaults;
        private final EffectiveCallSelection contexts;

        Builder(final Graph graph, final Writer writer, final boolean contextualDefaults) {
            this.graph = graph;
            this.writer = writer;
            this.contextualDefaults = contextualDefaults;
            this.contexts = contextualDefaults ? new EffectiveCallSelection(graph, writer) : null;
        }

        private void build(final Node definition, final Block body,
                                  final List<MemberInitializer> initializers, final boolean mayFallThrough) {
            final boolean fresh = graph.edges(definition).stream().noneMatch(edge ->
                edge.relation() == Relation.HAS_ENTRY || edge.relation() == Relation.HAS_EXIT);
            // Do not append occurrences or a second graph to an imported existing CFG.
            if (contextualDefaults && !fresh) return;
            final var entry = new FunctionEntry(null);
            final var exit = new FunctionExit(null);
            writer.addEdge(definition, entry, Relation.HAS_ENTRY);
            writer.addEdge(definition, exit, Relation.HAS_EXIT);
            if (initializers == null) {
                return;
            }
            List<Flow> tails = after(entry);
            for (final MemberInitializer init : initializers) {
                tails = evaluate(tails, init, init.arguments());
            }
            tails = statements(tails, body, exit, null);
            if (mayFallThrough) {
                connect(tails, exit);
            }
        }

        private List<Flow> statements(List<Flow> tails, final Block block,
                                             final Node exit, final List<Flow> continues) {
            for (final Statement statement : block.statements()) {
                if (tails.isEmpty()) {
                    break;
                }
                tails = statement(tails, statement, exit, continues);
            }
            return tails;
        }

        private List<Flow> statement(final List<Flow> incoming,
                                            final Statement statement, final Node exit, final List<Flow> continues) {
            if (incoming.isEmpty()) {
                return incoming;
            }
            return switch (statement) {
                case Block block -> statements(incoming, block, exit, continues);
                case If branch -> branch(incoming, branch, exit, continues);
                case For loop -> loop(incoming, loop, exit);
                case While ignored -> List.of(); // Syntax and scope are known; loop execution is not yet modeled.
                case Switch ignored -> List.of(); // No invented dispatch, jump, or fallthrough.
                case Continue jump -> {
                    if (continues != null) {
                        connect(incoming, jump);
                        continues.addAll(after(jump));
                    }
                    yield List.of();
                }
                case AsmDeclaration asm -> {
                    // Reach the opaque boundary, but do not prove fallthrough or purity.
                    connect(incoming, asm);
                    yield List.of();
                }
                // A block-scope prototype does not execute its parameter clauses.
                case Function ignored -> incoming;
                case com.kniazkov.cpg.tree.cpp.CppClass ignored -> incoming; // A type declaration never executes.
                case Declaration declaration -> {
                    List<Flow> tails = incoming;
                    if (!declaration.isTypedef()) {
                        for (final var declarator : declaration.declarators()) {
                            tails = evaluate(tails, declarator, declarator.initializer().stream().toList());
                        }
                    }
                    yield tails;
                }
                case ExpressionStatement expression -> expression.expression().map(value ->
                    evaluate(incoming, value, children(value))).orElse(incoming);
                case Return returned -> {
                    connect(evaluate(incoming, returned, returned.expression().stream().toList()),
                        exit);
                    yield List.of();
                }
                default -> List.of(); // No invented fallthrough through unsupported control flow.
            };
        }

        private List<Flow> branch(final List<Flow> incoming,
                                         final If branch, final Node exit, final List<Flow> continues) {
            // An initialized declaration-condition is not yet a modeled test region.
            if (branch.conditionDeclaration().isPresent() || branch.conditionAmbiguity().isPresent() || !supported(branch.condition())) {
                return List.of();
            }
            final Test condition = test(branch.condition());
            connect(incoming, condition.start());
            final var positive = statement(condition.positive(), branch.thenBranch(), exit, continues);
            final var negative = branch.elseBranch().map(other ->
                statement(condition.negative(), other, exit, continues)).orElse(condition.negative());
            // Defer wiring the join until a continuation is known. Empty branches retain their edge labels.
            return combine(positive, negative);
        }

        private List<Flow> loop(final List<Flow> incoming, final For loop, final Node exit) {
            final var initial = loop.initializer().map(init -> statement(incoming, init, exit, null))
                .orElse(incoming);
            if (initial.isEmpty() || loop.conditionDeclaration().isPresent() || loop.conditionAmbiguity().isPresent()
                || loop.condition().filter(value -> !supported(value)).isPresent()) {
                return List.of();
            }
            // An omitted test has a real back-edge target but no false outcome (even for an empty body).
            final var condition = loop.condition().map(value -> test(value))
                .orElseGet(() -> new Test(loop, after(loop), List.of()));
            connect(initial, condition.start());

            // Only this body's jumps join this latch. A nested loop collects its own continue paths.
            final var continues = new ArrayList<Flow>();
            final var body = statement(condition.positive(), loop.body(), exit, continues);
            final var latch = combine(body, continues);
            final var repeated = loop.step().map(step -> evaluate(latch, step, children(step))).orElse(latch);
            connect(repeated, condition.start());
            return condition.negative();
        }

        private List<Flow> evaluate(final List<Flow> incoming, final Node site,
                                           final List<Expression> operands) {
            if (incoming.isEmpty() || operands.stream().anyMatch(operand -> !supported(operand))
                || site instanceof Expression expression && !supported(expression)) {
                return List.of();
            }
            connect(incoming, region(site, operands));
            return after(site);
        }

        private Test test(final Expression expression) {
            // A composite predicate keeps true and false exits separate instead of re-testing a merged value.
            return switch (expression) {
                case LogicalAnd and -> {
                    final var left = test(and.left());
                    final var right = test(and.right());
                    connect(left.positive(), right.start());
                    yield new Test(left.start(), right.positive(), combine(left.negative(), right.negative()));
                }
                case LogicalOr or -> {
                    final var left = test(or.left());
                    final var right = test(or.right());
                    connect(left.negative(), right.start());
                    yield new Test(left.start(), combine(left.positive(), right.positive()), right.negative());
                }
                case Conditional conditional -> {
                    final var condition = test(conditional.condition());
                    final var positive = test(conditional.whenTrue());
                    final var negative = test(conditional.whenFalse());
                    connect(condition.positive(), positive.start());
                    connect(condition.negative(), negative.start());
                    yield new Test(condition.start(), combine(positive.positive(), negative.positive()),
                        combine(positive.negative(), negative.negative()));
                }
                default -> new Test(region(expression, children(expression)),
                    List.of(new Flow(expression, Relation.CFG_TRUE)), List.of(new Flow(expression, Relation.CFG_FALSE)));
            };
        }

        private Node region(final Node site, final List<Expression> operands) {
            if (site instanceof Conditional conditional) {
                final var condition = test(conditional.condition());
                final var positive = conditional.whenTrue();
                final var negative = conditional.whenFalse();
                connect(condition.positive(), region(positive, children(positive)));
                connect(condition.negative(), region(negative, children(negative)));
                next(positive, site);
                next(negative, site);
                return condition.start();
            }
            if (site instanceof LogicalAnd || site instanceof LogicalOr) {
                final var condition = test((Expression) site);
                connect(condition.positive(), site);
                connect(condition.negative(), site);
                return condition.start();
            }
            if (site instanceof NamedCall call && contexts != null) {
                final var defaults = contexts.validatedApplications(call);
                if (!defaults.isEmpty()) {
                    final var evaluations = new ArrayList<Node>();
                    for (final var slot : defaults) {
                        final var occurrence = new DefaultEvaluation(slot.source().fragment().orElse(null));
                        writer.addEdge(occurrence, slot.source(), Relation.CFG_DEFAULT_ORIGIN);
                        writer.addEdge(occurrence, call, Relation.CFG_DEFAULT_CALL);
                        writer.addEdge(occurrence, slot.application(), Relation.CFG_DEFAULT_APPLICATION);
                        // Proof inspection independently confirmed the named root target.
                        // A composite source remains one opaque evaluation, not an invented AST walk.
                        if (slot.source() instanceof NamedCall named) {
                            final Node target = ExactCallResolver.singleTarget(graph, named, Relation.DEFAULT_CALL_TARGET);
                            if (target != null) writer.addEdge(occurrence, target, Relation.CFG_DEFAULT_CALL_TARGET);
                        }
                        evaluations.add(occurrence);
                    }
                    if (evaluations.size() == 1 && operands.isEmpty()) {
                        next(evaluations.getFirst(), site);
                        return evaluations.getFirst();
                    }
                    final var group = new UnorderedEvaluation(null);
                    for (final Expression operand : operands) {
                        writer.addEdge(group, region(operand, children(operand)), Relation.CFG_EVALUATES);
                    }
                    for (final Node evaluation : evaluations) {
                        writer.addEdge(group, evaluation, Relation.CFG_EVALUATES);
                    }
                    next(group, site);
                    return group;
                }
            }
            if (operands.isEmpty()) {
                return site;
            }
            if (operands.size() == 1) {
                final Expression operand = operands.getFirst();
                final Node start = region(operand, children(operand));
                next(operand, site);
                return start;
            }
            // Membership means evaluate all regions; it is not an alternative branch or an arbitrary order.
            final var group = new UnorderedEvaluation(null);
            for (final Expression operand : operands) {
                writer.addEdge(group, region(operand, children(operand)), Relation.CFG_EVALUATES);
            }
            next(group, site);
            return group;
        }

        private static List<Flow> after(final Node source) {
            return List.of(new Flow(source, Relation.CFG_NEXT));
        }

        private static List<Flow> combine(final List<Flow> first, final List<Flow> second) {
            if (first.isEmpty()) {
                return second;
            }
            final var result = new ArrayList<>(first);
            result.addAll(second);
            return result;
        }

        private void connect(final List<Flow> incoming, final Node target) {
            for (final var edge : incoming) {
                writer.addEdge(edge.source(), target, edge.relation());
            }
        }

        private record Flow(Node source, Relation relation) {
        }

        private record Test(Node start, List<Flow> positive, List<Flow> negative) {
        }

        private void next(final Node source, final Node target) {
            writer.addEdge(source, target, Relation.CFG_NEXT);
        }
    }
}
