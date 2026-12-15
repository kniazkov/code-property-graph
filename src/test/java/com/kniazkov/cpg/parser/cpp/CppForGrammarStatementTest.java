/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Continue;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.For;
import com.kniazkov.cpg.tree.If;
import com.kniazkov.cpg.tree.LessThan;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.PreIncrement;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "6.5.3/1", title = "The for Statement", missing = {
    "A declaration in the condition and the declarative region it shares with the init-statement.",
    "T1: Runtime evaluation of the accumulator to 8, beyond the control-flow and name-resolution assertions."
})
class CppForGrammarStatementTest {

    @Test
    void keepsInitConditionStepAndContinueInTheWrittenTree() {
        final var source = CppControlStatementTest.source("for (int i = 0; i < 5; ++i) { if (i == 2) continue; }");
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var loop = assertInstanceOf(For.class, CppDeclarationTest.statements(parser.parse(source)).getFirst());
            assertInstanceOf(Declaration.class, loop.initializer().orElseThrow());
            assertTrue(loop.condition().isPresent());
            assertInstanceOf(PreIncrement.class, loop.step().orElseThrow());
            final var block = assertInstanceOf(Block.class, loop.body());
            assertInstanceOf(Continue.class, assertInstanceOf(If.class, block.statements().getFirst()).thenBranch());
        }
    }

    @Test
    void initializationPrecedesTheFirstTestAndIsNotPartOfTheCycle() {
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse("""
                int sum() {
                    int result = 0;
                    for (int i = 0; i < 5; ++i) {
                        if (i == 2) continue;
                        result += i;
                    }
                    return result;
                }
                """);
            final var function = assertInstanceOf(TranslationUnit.class, graph.root()).functions().getFirst();
            final var statements = function.body().statements();
            final var result = assertInstanceOf(Declaration.class, statements.getFirst()).declarators().getFirst();
            final var loop = assertInstanceOf(For.class, statements.get(1));
            final var counter = assertInstanceOf(Declaration.class, loop.initializer().orElseThrow())
                .declarators().getFirst();
            final var initialValue = counter.initializer().orElseThrow();
            final var predicate = loop.condition().orElseThrow();
            final var step = assertInstanceOf(PreIncrement.class, loop.step().orElseThrow());
            final var returned = assertInstanceOf(Return.class, statements.getLast());
            final var resultRead = returned.expression().orElseThrow();

            assertEquals(Set.of(result), graph.incoming(initialValue, Relation.CFG_NEXT));
            assertSame(counter, only(graph, initialValue, Relation.CFG_NEXT));
            final var testEntry = only(graph, counter, Relation.CFG_NEXT);
            assertSame(predicate, only(graph, testEntry, Relation.CFG_NEXT));
            // The initializer is entered once; each back edge arrives after the step.
            assertEquals(Set.of(counter, step), graph.incoming(testEntry, Relation.CFG_NEXT));
            assertSame(testEntry, only(graph, step, Relation.CFG_NEXT));
            assertSame(resultRead, only(graph, predicate, Relation.CFG_FALSE));
            assertSame(returned, only(graph, resultRead, Relation.CFG_NEXT));
            assertSame(only(graph, function, Relation.HAS_EXIT), only(graph, returned, Relation.CFG_NEXT));

            final var body = assertInstanceOf(Block.class, loop.body());
            final var branch = assertInstanceOf(If.class, body.statements().getFirst());
            final var jump = assertInstanceOf(Continue.class, branch.thenBranch());
            assertSame(jump, only(graph, branch.condition(), Relation.CFG_TRUE));
            assertSame(step.operand(), only(graph, jump, Relation.CFG_NEXT));
            assertSame(step, only(graph, step.operand(), Relation.CFG_NEXT));
        }
    }

    @Test
    void nestedContinuesReachTheirOwnStepsBeforeTheirOwnTests() {
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse("""
                void f(bool runOuter, bool runInner) {
                    for (int i = 0; runOuter; ++i) {
                        for (int j = 0; runInner; ++j) continue;
                        continue;
                    }
                }
                """);
            final var function = assertInstanceOf(TranslationUnit.class, graph.root()).functions().getFirst();
            final var outer = assertInstanceOf(For.class, function.body().statements().getFirst());
            final var body = assertInstanceOf(Block.class, outer.body());
            final var inner = assertInstanceOf(For.class, body.statements().getFirst());
            final var innerJump = assertInstanceOf(Continue.class, inner.body());
            final var outerJump = assertInstanceOf(Continue.class, body.statements().getLast());
            final var innerTest = inner.condition().orElseThrow();
            final var outerTest = outer.condition().orElseThrow();

            assertSame(innerJump, only(graph, innerTest, Relation.CFG_TRUE));
            assertSame(outerJump, only(graph, innerTest, Relation.CFG_FALSE));
            assertContinueCycle(graph, inner, innerJump);
            assertContinueCycle(graph, outer, outerJump);
            assertSame(only(graph, function, Relation.HAS_EXIT), only(graph, outerTest, Relation.CFG_FALSE));
        }
    }

    @Test
    void counterShadowsTheOuterNameOnlyUntilTheLoopEnds() {
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse("""
                int f(int i) {
                    for (int i = 0; i < 5; ++i) { i += 1; }
                    return i;
                }
                """);
            final var function = assertInstanceOf(TranslationUnit.class, graph.root()).functions().getFirst();
            final var parameter = function.parameters().getFirst();
            final var statements = function.body().statements();
            final var loop = assertInstanceOf(For.class, statements.getFirst());
            final var counter = assertInstanceOf(Declaration.class, loop.initializer().orElseThrow())
                .declarators().getFirst();
            final var condition = assertInstanceOf(LessThan.class, loop.condition().orElseThrow());
            final var step = assertInstanceOf(PreIncrement.class, loop.step().orElseThrow());
            final var returned = assertInstanceOf(Return.class, statements.getLast());
            final var postLoop = returned.expression().orElseThrow();

            assertSame(counter, only(graph, condition.left(), Relation.REFERS_TO));
            assertSame(counter, only(graph, step.operand(), Relation.REFERS_TO));
            assertSame(parameter, only(graph, postLoop, Relation.REFERS_TO));
            assertSame(graph.scope(loop).orElseThrow(), graph.scope(condition.left()).orElseThrow());
            assertNotSame(graph.scope(loop).orElseThrow(), graph.scope(postLoop).orElseThrow());
        }
    }

    private static void assertContinueCycle(final Graph graph, final For loop, final Continue jump) {
        final var step = assertInstanceOf(PreIncrement.class, loop.step().orElseThrow());
        assertSame(step.operand(), only(graph, jump, Relation.CFG_NEXT));
        assertSame(step, only(graph, step.operand(), Relation.CFG_NEXT));
        assertSame(loop.condition().orElseThrow(), only(graph, step, Relation.CFG_NEXT));
        assertEquals(List.of(Relation.CFG_NEXT), graph.edges(jump).stream()
            .map(edge -> edge.relation()).filter(relation -> relation == Relation.CFG_NEXT
                || relation == Relation.CFG_TRUE || relation == Relation.CFG_FALSE).toList());
    }

    private static Node only(final Graph graph, final Node source, final Relation relation) {
        final var targets = graph.edges(source).stream().filter(edge -> edge.relation() == relation).toList();
        assertEquals(1, targets.size(), () -> source.type() + ": " + relation);
        return targets.getFirst().node();
    }
}
