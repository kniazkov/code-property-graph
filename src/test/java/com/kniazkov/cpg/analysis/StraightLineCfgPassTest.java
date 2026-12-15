/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Conditional;
import com.kniazkov.cpg.tree.Constructor;
import com.kniazkov.cpg.tree.Continue;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.For;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.FunctionEntry;
import com.kniazkov.cpg.tree.FunctionExit;
import com.kniazkov.cpg.tree.If;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.LogicalAnd;
import com.kniazkov.cpg.tree.LogicalOr;
import com.kniazkov.cpg.tree.MemberCall;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.PreIncrement;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.UnaryOperator;
import com.kniazkov.cpg.tree.UnorderedEvaluation;
import com.kniazkov.cpg.tree.Variable;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(10)
class StraightLineCfgPassTest {

    @Test
    void preparedReturnEvaluatesAllOperandsWithoutInventingTheirOrderOrContinuing() throws Exception {
        final var lhs = new IntegerLiteral(null, 1);
        final var rhs = new IntegerLiteral(null, 2);
        final var sum = new Addition(null, lhs, rhs);
        final var returned = new Return(null, sum);
        final var unreachable = new IntegerLiteral(null, 3);
        final var f = new Function(null, "f", "int",
            new Block(null, List.of(returned, new ExpressionStatement(null, unreachable))));
        final var root = new TranslationUnit(null, List.of(f));
        final var input = Graph.builder().setRoot(root).create();
        try (var workers = Executors.newSingleThreadExecutor()) {
            final var graph = GraphPassGroup.run(input, List.of(new StraightLineCfgPass()), workers);
            final var entry = assertInstanceOf(FunctionEntry.class, only(graph, f, Relation.HAS_ENTRY));
            final var exit = assertInstanceOf(FunctionExit.class, only(graph, f, Relation.HAS_EXIT));
            final var group = assertInstanceOf(UnorderedEvaluation.class, only(graph, entry, Relation.CFG_NEXT));
            assertEquals(Set.of(lhs, rhs), targets(graph, group, Relation.CFG_EVALUATES));
            assertTrue(targets(graph, lhs, Relation.CFG_NEXT).isEmpty());
            assertTrue(targets(graph, rhs, Relation.CFG_NEXT).isEmpty());
            assertSame(sum, only(graph, group, Relation.CFG_NEXT));
            assertSame(returned, only(graph, sum, Relation.CFG_NEXT));
            assertSame(exit, only(graph, returned, Relation.CFG_NEXT));
            assertTrue(targets(graph, exit, Relation.CFG_NEXT).isEmpty());
            assertTrue(graph.incoming(unreachable, Relation.CFG_NEXT).isEmpty());
            assertSame(root, graph.root());
            assertEquals(input.treeNodes(), graph.treeNodes());
        }
    }

    @Test
    void publicParserAndJsonSeparateCallableBoundariesAndDoNotEnterCallee() throws Exception {
        final String code = """
            class Counter {
                int value, extra;
            public:
                Counter() : extra(2), value(1) {}
                int get() const { return value; }
            };
            int prototype();
            void empty() {}
            int invalidFallthrough() {}
            int main() { Counter c; return c.get(); }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(code);
            final var restored = GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(original));
            for (final var graph : List.of(original, restored)) {
                final var unit = (TranslationUnit) graph.root();
                final var clazz = unit.classes().getFirst();
                final var ctor = clazz.members().stream().filter(Constructor.class::isInstance)
                    .map(Constructor.class::cast).findFirst().orElseThrow();
                final var get = assertInstanceOf(Function.class, clazz.members().getLast());
                final var entry = only(graph, ctor, Relation.HAS_ENTRY);
                final var extra = ctor.initializers().getFirst();
                final var value = ctor.initializers().getLast();
                assertSame(value.arguments().getFirst(), only(graph, entry, Relation.CFG_NEXT));
                assertSame(value, only(graph, value.arguments().getFirst(), Relation.CFG_NEXT));
                assertSame(extra.arguments().getFirst(), only(graph, value, Relation.CFG_NEXT));
                assertSame(extra, only(graph, extra.arguments().getFirst(), Relation.CFG_NEXT));
                assertSame(only(graph, ctor, Relation.HAS_EXIT), only(graph, extra, Relation.CFG_NEXT));
                assertTrue(targets(graph, unit.functions().getFirst(), Relation.HAS_ENTRY).isEmpty());
                assertTrue(targets(graph, unit.functions().getFirst(), Relation.HAS_EXIT).isEmpty());
                final var empty = unit.functions().get(1);
                assertSame(only(graph, empty, Relation.HAS_EXIT),
                    only(graph, only(graph, empty, Relation.HAS_ENTRY), Relation.CFG_NEXT));
                assertTrue(targets(graph, only(graph, unit.functions().get(2), Relation.HAS_ENTRY),
                    Relation.CFG_NEXT).isEmpty());
                final var main = unit.functions().getLast();
                final var returned = assertInstanceOf(Return.class, main.body().statements().getLast());
                final var call = assertInstanceOf(MemberCall.class, returned.expression().orElseThrow());
                assertSame(get, only(graph, call, Relation.CALLS));
                assertSame(call, only(graph, call.receiver(), Relation.CFG_NEXT));
                assertSame(returned, only(graph, call, Relation.CFG_NEXT));
                assertSame(only(graph, main, Relation.HAS_EXIT), only(graph, returned, Relation.CFG_NEXT));
                assertFalse(graph.treeNodes().contains(only(graph, get, Relation.HAS_ENTRY)));
                assertFalse(graph.treeNodes().contains(only(graph, main, Relation.HAS_EXIT)));
                assertEquals(5, graph.nodes().stream().filter(FunctionEntry.class::isInstance).count());
                assertEquals(5, graph.nodes().stream().filter(FunctionExit.class::isInstance).count());
            }
        }
    }

    @Test
    void selectiveCfgHasNoFallthroughFromAnUnconditionalReturningLoop() {
        final String code = "int main() { for (;;) return 1; return 2; }";
        try (var selected = new Parser(ParserConfiguration.builder(Language.CPP03)
                .analysis(AnalysisResult.CFG).build());
             var syntax = new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build())) {
            final var graph = selected.parse(code);
            final var main = ((TranslationUnit) graph.root()).functions().getFirst();
            final var loop = main.body().statements().getFirst();
            assertSame(loop, only(graph, only(graph, main, Relation.HAS_ENTRY), Relation.CFG_NEXT));
            assertTrue(targets(graph, loop, Relation.CFG_FALSE).isEmpty());
            final var unreachable = ((Return) main.body().statements().getLast()).expression().orElseThrow();
            assertTrue(graph.incoming(unreachable, Relation.CFG_NEXT).isEmpty());
            assertTrue(syntax.parse(code).nodes().stream().noneMatch(FunctionEntry.class::isInstance));
        }
    }

    @Test
    void emptyBranchesKeepBothLabelsToTheSameContinuationAfterJson() throws Exception {
        final var condition = new IntegerLiteral(null, 1);
        final var branch = new If(null, condition, new Block(null, List.of()), new Block(null, List.of()));
        final var returned = new Return(null, null);
        final var f = new Function(null, "f", "void", new Block(null, List.of(branch, returned)));
        final var input = Graph.builder().setRoot(new TranslationUnit(null, List.of(f))).create();
        try (var workers = Executors.newSingleThreadExecutor()) {
            final var graph = GraphPassGroup.run(input, List.of(new StraightLineCfgPass()), workers);
            final var restored = GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph));
            for (final var actual : List.of(graph, restored)) {
                final var function = ((TranslationUnit) actual.root()).functions().getFirst();
                final var stmts = function.body().statements();
                final var predicate = ((If) stmts.getFirst()).condition();
                assertSame(predicate, only(actual, only(actual, function, Relation.HAS_ENTRY), Relation.CFG_NEXT));
                assertSame(stmts.getLast(), only(actual, predicate, Relation.CFG_TRUE));
                assertSame(stmts.getLast(), only(actual, predicate, Relation.CFG_FALSE));
                assertTrue(targets(actual, predicate, Relation.CFG_NEXT).isEmpty());
            }
        }
    }

    @Test
    void ifWithoutElseSkipsTheWriteAndBothPathsContinue() {
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse("int f(int n) { int value = 0; if (n > 0) value += n; return value; }");
            final var f = ((TranslationUnit) graph.root()).functions().getFirst();
            final var branch = assertInstanceOf(If.class, f.body().statements().get(1));
            final var write = ((ExpressionStatement) branch.thenBranch()).expression().orElseThrow();
            final var returned = (Return) f.body().statements().getLast();
            final var read = returned.expression().orElseThrow();
            final var group = only(graph, branch.condition(), Relation.CFG_TRUE);
            assertInstanceOf(UnorderedEvaluation.class, group);
            assertSame(write, only(graph, group, Relation.CFG_NEXT));
            assertSame(read, only(graph, write, Relation.CFG_NEXT));
            assertSame(read, only(graph, branch.condition(), Relation.CFG_FALSE));
            assertSame(returned, only(graph, read, Relation.CFG_NEXT));
        }
    }

    @Test
    void shortCircuitCallsAndConditionalAlternativesStayOnTheirOwnPaths() {
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse("int f(); int g(); int h(int a) { a && f(); a || f(); return a ? f() : g(); }");
            final var h = ((TranslationUnit) graph.root()).functions().getLast();
            final var stmts = h.body().statements();
            final var and = (LogicalAnd) ((ExpressionStatement) stmts.getFirst()).expression().orElseThrow();
            final var or = (LogicalOr) ((ExpressionStatement) stmts.get(1)).expression().orElseThrow();
            final var returned = (Return) stmts.getLast();
            final var conditional = (Conditional) returned.expression().orElseThrow();
            assertSame(and.right(), only(graph, and.left(), Relation.CFG_TRUE));
            assertSame(and, only(graph, and.left(), Relation.CFG_FALSE));
            assertSame(or.right(), only(graph, or.left(), Relation.CFG_FALSE));
            assertSame(or, only(graph, or.left(), Relation.CFG_TRUE));
            // After either arm, execution goes to the value join, never to the other arm.
            assertSame(conditional.whenTrue(), only(graph, conditional.condition(), Relation.CFG_TRUE));
            assertSame(conditional.whenFalse(), only(graph, conditional.condition(), Relation.CFG_FALSE));
            for (final var arm : List.of(conditional.whenTrue(), conditional.whenFalse())) {
                assertInstanceOf(NamedCall.class, arm);
                assertSame(conditional, only(graph, arm, Relation.CFG_NEXT));
                assertTrue(targets(graph, arm, Relation.CFG_TRUE).isEmpty());
                assertTrue(targets(graph, arm, Relation.CFG_FALSE).isEmpty());
            }
            assertSame(returned, only(graph, conditional, Relation.CFG_NEXT));
        }
    }

    @Test
    void compoundPredicateDoesNotRetestFalsePathOrFallThroughTwoReturningBranches() {
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse("int f(); int h(int a) { if (a && f()) return 1; else return 2; return 3; }");
            final var h = ((TranslationUnit) graph.root()).functions().getLast();
            final var stmts = h.body().statements();
            final var branch = (If) stmts.getFirst();
            final var and = (LogicalAnd) branch.condition();
            final var positive = (Return) branch.thenBranch();
            final var negative = (Return) branch.elseBranch().orElseThrow();
            assertSame(and.right(), only(graph, and.left(), Relation.CFG_TRUE));
            assertSame(negative.expression().orElseThrow(), only(graph, and.left(), Relation.CFG_FALSE));
            assertSame(negative.expression().orElseThrow(), only(graph, and.right(), Relation.CFG_FALSE));
            assertSame(positive.expression().orElseThrow(), only(graph, and.right(), Relation.CFG_TRUE));
            assertEquals(Set.of(positive, negative), Set.copyOf(graph.incoming(only(graph, h, Relation.HAS_EXIT),
                Relation.CFG_NEXT)));
            assertTrue(graph.incoming(((Return) stmts.getLast()).expression().orElseThrow(),
                Relation.CFG_NEXT).isEmpty());
        }
    }

    @Test
    void counterInitializesOnceAndMaySkipTheBodyBeforeReturning() throws Exception {
        try (var fixture = getClass().getResourceAsStream("/fixtures/cpp/03/Counter.cpp");
             var parser = new Parser(ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.CFG)
                 .build())) {
            final var graph = parser.parse(new String(fixture.readAllBytes(), StandardCharsets.UTF_8));
            final var main = ((TranslationUnit) graph.root()).functions().getLast();
            final var statements = main.body().statements();
            final var counter = ((Declaration) statements.getFirst()).declarators().getFirst();
            final var loop = (For) statements.get(1);
            final var declarator = ((Declaration) loop.initializer().orElseThrow()).declarators().getFirst();
            final var initialValue = (UnaryOperator) declarator.initializer().orElseThrow();
            final var condition = loop.condition().orElseThrow();
            final var step = (PreIncrement) loop.step().orElseThrow();
            final var add = (MemberCall) ((ExpressionStatement) loop.body()).expression().orElseThrow();
            final var returned = (Return) statements.getLast();
            final var get = (MemberCall) returned.expression().orElseThrow();

            assertSame(initialValue.operand(), only(graph, counter, Relation.CFG_NEXT));
            assertSame(initialValue, only(graph, initialValue.operand(), Relation.CFG_NEXT));
            assertSame(declarator, only(graph, initialValue, Relation.CFG_NEXT));
            final var testEntry = only(graph, declarator, Relation.CFG_NEXT);
            assertInstanceOf(UnorderedEvaluation.class, testEntry);
            assertSame(condition, only(graph, testEntry, Relation.CFG_NEXT));
            final var bodyEntry = only(graph, condition, Relation.CFG_TRUE);
            assertSame(add, only(graph, bodyEntry, Relation.CFG_NEXT));
            assertSame(step.operand(), only(graph, add, Relation.CFG_NEXT));
            assertSame(step, only(graph, step.operand(), Relation.CFG_NEXT));
            assertEquals(Set.of(declarator, step), graph.incoming(testEntry, Relation.CFG_NEXT));
            assertEquals(Set.of(counter), graph.incoming(initialValue.operand(), Relation.CFG_NEXT));
            // The false edge leads to the return's evaluation without traversing the body or latch.
            assertSame(get.receiver(), only(graph, condition, Relation.CFG_FALSE));
            assertSame(get, only(graph, get.receiver(), Relation.CFG_NEXT));
            assertSame(returned, only(graph, get, Relation.CFG_NEXT));
        }
    }

    @Test
    void preparedNestedContinuesTargetOnlyTheirOwnLatchIncludingAnOmittedStep() throws Exception {
        final var innerTest = new Variable(null, "inner");
        final var innerJump = new Continue(null);
        final var inner = new For(null, null, innerTest, null, innerJump);
        final var outerTest = new Variable(null, "outer");
        final var outerJump = new Continue(null);
        final var outerStep = new PreIncrement(null, new Variable(null, "i"));
        final var loopBody = new Block(null, List.of(inner, outerJump));
        final var outer = new For(null, null, outerTest, outerStep, loopBody);
        final var f = new Function(null, "f", "void", new Block(null, List.of(outer)));
        final var input = Graph.builder().setRoot(new TranslationUnit(null, List.of(f))).create();
        try (var workers = Executors.newSingleThreadExecutor()) {
            final var graph = GraphPassGroup.run(input, List.of(new StraightLineCfgPass()), workers);
            assertSame(innerTest, only(graph, outerTest, Relation.CFG_TRUE));
            assertSame(innerJump, only(graph, innerTest, Relation.CFG_TRUE));
            assertSame(innerTest, only(graph, innerJump, Relation.CFG_NEXT));
            assertSame(outerJump, only(graph, innerTest, Relation.CFG_FALSE));
            assertSame(outerStep.operand(), only(graph, outerJump, Relation.CFG_NEXT));
            assertSame(outerTest, only(graph, outerStep, Relation.CFG_NEXT));
            assertSame(only(graph, f, Relation.HAS_EXIT), only(graph, outerTest, Relation.CFG_FALSE));
        }
    }

    @Test
    void preparedUnconditionalEmptyLoopRetainsItsBackEdgeInJsonAndHasNoExit() throws Exception {
        final var loop = new For(null, null, null, null, new Block(null, List.of()));
        final var unreachable = new Return(null, null);
        final var f = new Function(null, "f", "void", new Block(null, List.of(loop, unreachable)));
        final var input = Graph.builder().setRoot(new TranslationUnit(null, List.of(f))).create();
        try (var workers = Executors.newSingleThreadExecutor()) {
            final var graph = GraphPassGroup.run(input, List.of(new StraightLineCfgPass()), workers);
            final var restored = GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph));
            final var function = ((TranslationUnit) restored.root()).functions().getFirst();
            final var restoredLoop = function.body().statements().getFirst();
            assertSame(restoredLoop, only(restored, only(restored, function, Relation.HAS_ENTRY), Relation.CFG_NEXT));
            assertSame(restoredLoop, only(restored, restoredLoop, Relation.CFG_NEXT));
            assertTrue(targets(restored, restoredLoop, Relation.CFG_FALSE).isEmpty());
            assertTrue(restored.incoming(function.body().statements().getLast(), Relation.CFG_NEXT).isEmpty());
            assertTrue(restored.incoming(only(restored, function, Relation.HAS_EXIT), Relation.CFG_NEXT).isEmpty());
        }
    }

    private static Node only(final Graph graph, final Node source, final Relation relation) {
        final var targets = targets(graph, source, relation);
        assertEquals(1, targets.size());
        return targets.iterator().next();
    }

    private static Set<Node> targets(final Graph graph, final Node source, final Relation relation) {
        return graph.edges(source).stream().filter(edge -> edge.relation() == relation)
            .map(edge -> edge.node()).collect(Collectors.toSet());
    }
}
