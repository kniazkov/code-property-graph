/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis.dataflow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.AdditionAssignment;
import com.kniazkov.cpg.tree.Assignment;
import com.kniazkov.cpg.tree.BinaryOperator;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.For;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.If;
import com.kniazkov.cpg.tree.PreIncrement;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import java.util.Set;
import org.junit.jupiter.api.Test;

class LocalReachingDefinitionsTest {

    @Test
    void plainAssignmentKillsThePreviousDefinitionAndItsTargetIsNotARead() {
        final var graph = parse("int f() { int x = 1; x = 2; return x; }");
        final var f = function(graph);
        final var statements = f.body().statements();
        final var write = (Assignment) ((ExpressionStatement) statements.get(1)).expression().orElseThrow();
        final var read = (Variable) ((Return) statements.getLast()).expression().orElseThrow();
        final var definitions = LocalReachingDefinitions.reads(graph, f);
        assertFalse(definitions.containsKey(write.left()));
        assertEquals(Set.of(write), definitions.get(read));
    }

    @Test
    void shadowedDeclaratorsRemainDifferentStorageLocations() {
        final var graph = parse("int f() { int x = 1; { int x = 2; x; } return x; }");
        final var f = function(graph);
        final var statements = f.body().statements();
        final var outer = ((Declaration) statements.getFirst()).declarators().getFirst();
        final var innerBody = ((Block) statements.get(1)).statements();
        final var inner = ((Declaration) innerBody.getFirst()).declarators().getFirst();
        final var innerRead = (Variable) ((ExpressionStatement) innerBody.getLast()).expression().orElseThrow();
        final var outerRead = (Variable) ((Return) statements.getLast()).expression().orElseThrow();
        final var definitions = LocalReachingDefinitions.reads(graph, f);
        assertEquals(Set.of(inner), definitions.get(innerRead));
        assertEquals(Set.of(outer), definitions.get(outerRead));
    }

    @Test
    void compoundWritesReadBeforeTheyWriteAndAnIfWithoutElseJoinsBothVersions() {
        final var graph = parse("int f(int n) { int x = 1; x += n; if (n) ++x; return x; }");
        final var f = function(graph);
        final var statements = f.body().statements();
        final var initial = ((Declaration) statements.getFirst()).declarators().getFirst();
        final var add = (AdditionAssignment) ((ExpressionStatement) statements.get(1)).expression().orElseThrow();
        final var branch = (If) statements.get(2);
        final var increment = (PreIncrement) ((ExpressionStatement) branch.thenBranch()).expression().orElseThrow();
        final var read = (Variable) ((Return) statements.getLast()).expression().orElseThrow();
        final var definitions = LocalReachingDefinitions.reads(graph, f);
        assertEquals(Set.of(initial), definitions.get(add.left()));
        assertEquals(Set.of(f.parameters().getFirst()), definitions.get(add.right()));
        assertEquals(Set.of(add), definitions.get(increment.operand()));
        assertEquals(Set.of(add, increment), definitions.get(read));
    }

    @Test
    void loopMergesZeroAndMoreIterationsAndAppliesAWriteAfterItsOperandReads() {
        final var graph = parse("int f(int n) { int x = 0; for (int i = 0; i < n; ++i) x += i; return x; }");
        final var f = function(graph);
        final var statements = f.body().statements();
        final var initial = ((Declaration) statements.getFirst()).declarators().getFirst();
        final var loop = (For) statements.get(1);
        final var counter = ((Declaration) loop.initializer().orElseThrow()).declarators().getFirst();
        final var condition = (BinaryOperator) loop.condition().orElseThrow();
        final var increment = (PreIncrement) loop.step().orElseThrow();
        final var add = (AdditionAssignment) ((ExpressionStatement) loop.body()).expression().orElseThrow();
        final var returned = (Variable) ((Return) statements.getLast()).expression().orElseThrow();
        final var definitions = LocalReachingDefinitions.reads(graph, f);
        assertEquals(Set.of(counter, increment), definitions.get(condition.left()));
        assertEquals(Set.of(f.parameters().getFirst()), definitions.get(condition.right()));
        assertEquals(Set.of(initial, add), definitions.get(add.left()));
        assertEquals(Set.of(counter, increment), definitions.get(add.right()));
        assertEquals(Set.of(counter, increment), definitions.get(increment.operand()));
        assertEquals(Set.of(initial, add), definitions.get(returned));
    }

    @Test
    void unreachableAndNonlocalReadsAreAbsentButAReachableUninitializedLocalHasAnEmptySet() {
        final var graph = parse("class C { int field; int f() { int x; field; x; return 0; x; } };");
        final var f = (Function) ((TranslationUnit) graph.root()).classes().getFirst().members().getLast();
        final var stmts = f.body().statements();
        final var field = (Variable) ((ExpressionStatement) stmts.get(1)).expression().orElseThrow();
        final var reached = (Variable) ((ExpressionStatement) stmts.get(2)).expression().orElseThrow();
        final var unreachable = (Variable) ((ExpressionStatement) stmts.getLast()).expression().orElseThrow();
        final var definitions = LocalReachingDefinitions.reads(graph, f);
        assertFalse(definitions.containsKey(field));
        assertTrue(definitions.containsKey(reached));
        assertEquals(Set.of(), definitions.get(reached));
        assertFalse(definitions.containsKey(unreachable));
    }

    private static Graph parse(final String source) {
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03)
                .analysis(AnalysisResult.CFG, AnalysisResult.REFERS_TO).build())) {
            return parser.parse(source);
        }
    }

    private static Function function(final Graph graph) {
        return ((TranslationUnit) graph.root()).functions().getLast();
    }
}
