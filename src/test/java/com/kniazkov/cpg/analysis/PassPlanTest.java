/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Property;
import com.kniazkov.cpg.tree.Type;
import com.kniazkov.cpg.tree.Variable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;

class PassPlanTest {

    private static final AnalysisProduct NAMES =
        new AnalysisProduct("names", Set.of(Relation.REFERS_TO), Set.of());
    private static final AnalysisProduct ARGUMENT_TYPES =
        new AnalysisProduct("argument-types", Set.of(Relation.HAS_TYPE), Set.of());
    private static final AnalysisProduct CALLS =
        new AnalysisProduct("calls", Set.of(Relation.CALLS), Set.of());
    private static final AnalysisProduct RESULT_TYPES =
        new AnalysisProduct("result-types", Set.of(Relation.HAS_TYPE), Set.of());
    private static final AnalysisProduct CFG = new AnalysisProduct("cfg", Set.of(), Set.of());
    private static final AnalysisProduct DFG = new AnalysisProduct("dfg", Set.of(), Set.of());

    @Test
    void plansDiamondAndSelectsOnlyTransitivePrerequisites() {
        final Node scope = new EqualScope("call");
        final var names = new ScopedResult(NAMES, scope);
        final var args = new ScopedResult(ARGUMENT_TYPES, scope);
        final var calls = new ScopedResult(CALLS, scope);
        final var types = new ScopedResult(RESULT_TYPES, scope);
        final var lookup = pass("lookup", List.of(), names);
        final var arguments = pass("arguments", List.of(names), args);
        final var resolve = pass("resolve", List.of(names, args), calls);
        final var result = pass("result", List.of(calls, args), types);
        final var cfg = pass("cfg", List.of(), new ScopedResult(CFG, scope));
        final var dfg = pass("dfg", List.of(new ScopedResult(CFG, scope)), new ScopedResult(DFG, scope));

        final List<PassContract> contracts = List.of(dfg, cfg, result, resolve, arguments, lookup);
        final var plan = PassPlan.build(contracts, List.of(calls, types, calls));
        assertEquals(List.of(
            new PassPlan.Step(lookup, List.of()),
            new PassPlan.Step(arguments, List.of(lookup)),
            new PassPlan.Step(resolve, List.of(lookup, arguments)),
            new PassPlan.Step(result, List.of(resolve, arguments))
        ), plan.steps());
        assertEquals(Set.of(Relation.HAS_TYPE), args.product().relations());
        assertEquals(args.product().relations(), types.product().relations());
        assertTrue(PassPlan.build(contracts, List.of()).steps().isEmpty());
        assertThrows(UnsupportedOperationException.class, () -> plan.steps().clear());
        assertThrows(UnsupportedOperationException.class, () -> plan.steps().getLast().prerequisites().clear());
    }

    @Test
    void nestedCallConsumesInnerTypeWithoutMergingEqualScopes() {
        final Node outer = new EqualScope("call");
        final Node inner = new EqualScope("call");
        assertEquals(outer, inner);
        final var innerCalls = new ScopedResult(CALLS, inner);
        final var innerType = new ScopedResult(RESULT_TYPES, inner);
        final var outerArgs = new ScopedResult(ARGUMENT_TYPES, outer);
        final var outerCalls = new ScopedResult(CALLS, outer);
        final var outerType = new ScopedResult(RESULT_TYPES, outer);
        final var findInner = pass("find-inner", List.of(), innerCalls);
        final var typeInner = pass("type-inner", List.of(innerCalls), innerType);
        final var typeArgs = pass("type-args", List.of(innerType), outerArgs);
        final var findOuter = pass("find-outer", List.of(outerArgs), outerCalls);
        final var typeOuter = pass("type-outer", List.of(outerCalls), outerType);

        final var plan = PassPlan.build(List.of(findOuter, typeOuter, typeArgs, findInner, typeInner),
            List.of(outerType));
        assertEquals(List.of(findInner, typeInner, typeArgs, findOuter, typeOuter),
            plan.steps().stream().map(PassPlan.Step::contract).toList());
        assertEquals(List.of(typeInner), plan.steps().get(2).prerequisites());
    }

    @Test
    void multipleRequiredResultsOfOnePassAddOnlyOnePrerequisite() {
        final Node scope = new EqualScope("call");
        final var names = new ScopedResult(NAMES, scope);
        final var args = new ScopedResult(ARGUMENT_TYPES, scope);
        final var calls = new ScopedResult(CALLS, scope);
        final var shared = pass("shared", List.of(), names, args, args);
        final var requirements = new ArrayList<>(List.of(names, args, names));
        final var resolve = pass("resolve", requirements, calls);
        requirements.clear();

        assertEquals(List.of(names, args), shared.provides());
        assertEquals(List.of(names, args), resolve.requires());
        final var plan = PassPlan.build(List.of(shared, resolve), List.of(calls, names, args));
        assertEquals(List.of(new PassPlan.Step(shared, List.of()),
            new PassPlan.Step(resolve, List.of(shared))), plan.steps());
    }

    @Test
    void reportsMissingProducerWithPathBeforeRunningAnyPass() {
        final Node scope = new EqualScope("call");
        final var names = new ScopedResult(NAMES, scope);
        final var calls = new ScopedResult(CALLS, scope);
        final var types = new ScopedResult(RESULT_TYPES, scope);
        final var resolve = pass("resolve", List.of(names), calls);
        final var result = pass("type-result", List.of(calls), types);

        final var exception = assertThrows(IllegalArgumentException.class,
            () -> PassPlan.build(List.of(resolve, result), List.of(types)));
        assertEquals("No producer for " + types + " (type-result) -> " + calls
            + " (resolve) -> " + names, exception.getMessage());
    }

    @Test
    void reportsCycleWithPathAndIgnoresUnrequestedCycles() {
        final Node scope = new EqualScope("call");
        final var calls = new ScopedResult(CALLS, scope);
        final var types = new ScopedResult(RESULT_TYPES, scope);
        final var cfg = new ScopedResult(CFG, scope);
        final var find = pass("find", List.of(types), calls);
        final var type = pass("type", List.of(calls), types);
        final var flow = pass("cfg-with-back-edge", List.of(), cfg);

        final var exception = assertThrows(IllegalArgumentException.class,
            () -> PassPlan.build(List.of(find, type, flow), List.of(types)));
        assertEquals("Dependency cycle: " + types + " (type) -> " + calls
            + " (find) -> " + types + " (type)", exception.getMessage());
        assertEquals(List.of(new PassPlan.Step(flow, List.of())),
            PassPlan.build(List.of(find, type, flow), List.of(cfg)).steps());
    }

    @Test
    void iterationOverABackEdgeStaysInsideOnePass() throws Exception {
        final Node scope = new Variable(null, "root");
        final var cfg = new ScopedResult(CFG, scope);
        final List<Integer> visits = new ArrayList<>();
        final Map<Integer, Integer> successors = Map.of(0, 1, 1, 0);
        final var walk = new PassContract("walk-cfg", List.of(), List.of(cfg), (input, writer) -> {
            int block = 0;
            while (!visits.contains(block)) {
                visits.add(block);
                block = successors.get(block);
            }
        });
        final var plan = PassPlan.build(List.of(walk), List.of(cfg));
        assertEquals(List.of(new PassPlan.Step(walk, List.of())), plan.steps());
        assertTrue(visits.isEmpty());
        final var graph = Graph.builder().setRoot(scope).create();
        try (var executor = Executors.newSingleThreadExecutor()) {
            GraphPassGroup.run(graph, List.of(plan.steps().getFirst().contract().pass()), executor);
        }
        assertEquals(List.of(0, 1), visits);
    }

    @Test
    void rejectsAmbiguousProducers() {
        final var calls = new ScopedResult(CALLS, new EqualScope("call"));
        final var first = pass("first", List.of(), calls);
        final var second = pass("second", List.of(), calls);
        final var error = assertThrows(IllegalArgumentException.class,
            () -> PassPlan.build(List.of(first, second), List.of(calls)));
        assertEquals("Multiple producers for " + calls + ": first, second", error.getMessage());
    }

    private static PassContract pass(
        final String name, final List<ScopedResult> requires, final ScopedResult... provides
    ) {
        return new PassContract(name, requires, List.of(provides),
            (input, writer) -> fail("Planning must never execute " + name));
    }

    private record EqualScope(String name) implements Node {

        @Override
        public Type type() {
            throw new AssertionError("Planning must not inspect the graph");
        }

        @Override
        public Optional<Fragment> fragment() {
            return Optional.empty();
        }

        @Override
        public Map<Property<?>, Object> properties() {
            return Map.of();
        }

        @Override
        public List<Node> children(final String tag) {
            return List.of();
        }
    }
}
