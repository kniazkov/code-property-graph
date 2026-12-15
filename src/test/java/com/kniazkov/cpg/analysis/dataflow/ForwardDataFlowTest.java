/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis.dataflow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class ForwardDataFlowTest {

    private final ReachingDefinitions<String, Integer> lattice = new ReachingDefinitions<>();
    private final ReachingDefinitions.State<String, Integer> empty = lattice.reachable(Map.of());

    @Test
    void linearGraphTransfersReachedPointsAndDoesNotGenerateFactsOnAnAbsentPath() {
        final var edges = Map.of(0, List.of(1), 1, List.of(2), 3, List.of(2));
        final var visits = new ArrayList<Integer>();
        final var result = ForwardDataFlow.solve(lattice, Map.of(0, empty, 3, lattice.bottom()),
            point -> edges.getOrDefault(point, List.of()), (point, in) -> {
                visits.add(point);
                return point == 0 ? with(1) : point == 1 ? with(2) : in;
            });
        assertEquals(List.of(0, 1, 2), visits);
        assertEquals(Map.of(0, empty, 1, with(1), 2, with(2)), result.inputs());
        assertEquals(Map.of(0, with(1), 1, with(2), 2, with(2)), result.outputs());
        assertEquals(lattice.bottom(), result.inputAt(3));
        assertEquals(lattice.bottom(), result.outputAt(3));
        assertThrows(UnsupportedOperationException.class, () -> result.inputs().clear());
        assertThrows(UnsupportedOperationException.class, () -> result.outputs().clear());
    }

    @Test
    void diamondJoinsBothBranchesRegardlessOfSuccessorOrder() {
        final var first = diamond(List.of(1, 2));
        final var second = diamond(List.of(2, 1));
        assertEquals(first, second);
        assertEquals(Map.of(0, empty, 1, empty, 2, empty, 3, with(1, 2)), first.inputs());
        assertEquals(Map.of(0, empty, 1, with(1), 2, with(2), 3, with(1, 2)), first.outputs());
    }

    @Test
    void cycleRevisitsChangedSuccessorsUntilStableWithoutAnIterationCutoff() {
        final var edges = Map.of(0, List.of(1), 1, List.of(2), 2, List.of(1, 3));
        final var visits = new ArrayList<Integer>();
        final var result = ForwardDataFlow.solve(lattice, Map.of(0, empty), p -> edges.getOrDefault(p, List.of()),
            (p, in) -> {
                visits.add(p);
                if (p != 2) {
                    return in;
                }
                // Deliberately grow by one definition per trip around the back edge.
                final var definitions = new HashSet<>(in.definitionsAt("x"));
                if (definitions.size() < 80) {
                    definitions.add(definitions.size());
                }
                return lattice.reachable(Map.of("x", definitions));
            });
        final var all = lattice.reachable(Map.of("x",
            Set.copyOf(IntStream.range(0, 80).boxed().toList())));
        assertEquals(Map.of(0, empty, 1, all, 2, all, 3, all), result.inputs());
        assertEquals(result.inputs(), result.outputs());
        assertEquals(1L, visits.stream().filter(p -> p == 0).count());
        assertEquals(81L, visits.stream().filter(p -> p == 2).count());
    }

    @Test
    void cpgAdapterUsesBothBranchKindsButNeverTraversesIntoACallee() {
        final var call = new NamedCall(null, "g", List.of());
        final var trueTarget = new IntegerLiteral(null, 1);
        final var falseTarget = new IntegerLiteral(null, 0);
        final var merge = new IntegerLiteral(null, 2);
        final var callee = new Function(null, "g", "void", new Block(null, List.of()));
        final var ignored = new IntegerLiteral(null, 99);
        final var graph = Graph.builder().setRoot(new TranslationUnit(null, List.of(callee)))
            .addEdge(call, callee, Relation.CALLS)
            .addEdge(call, ignored, Relation.CFG_EVALUATES)
            .addEdge(call, trueTarget, Relation.CFG_TRUE)
            .addEdge(call, falseTarget, Relation.CFG_FALSE)
            .addEdge(trueTarget, merge, Relation.CFG_NEXT)
            .addEdge(falseTarget, merge, Relation.CFG_NEXT)
            .create();
        final var result = ForwardDataFlow.solve(lattice, Map.<Node, ReachingDefinitions.State<String, Integer>>of(
            call, empty), point -> CfgSuccessors.of(graph, point),
            (point, in) -> point == trueTarget ? with(1) : point == falseTarget ? with(2) : in);
        assertEquals(with(1, 2), result.outputAt(merge));
        assertFalse(result.inputs().containsKey(callee));
        assertFalse(result.inputs().containsKey(ignored));
        assertTrue(result.inputs().containsKey(falseTarget));
    }

    private ForwardDataFlow.Result<Integer, ReachingDefinitions.State<String, Integer>> diamond(
            final List<Integer> branches) {
        final var edges = Map.of(0, branches, 1, List.of(3), 2, List.of(3));
        return ForwardDataFlow.solve(lattice, Map.of(0, empty), p -> edges.getOrDefault(p, List.of()),
            (p, in) -> p == 1 || p == 2 ? with(p) : in);
    }

    private ReachingDefinitions.State<String, Integer> with(final Integer... ids) {
        return lattice.reachable(Map.of("x", Set.of(ids)));
    }
}
