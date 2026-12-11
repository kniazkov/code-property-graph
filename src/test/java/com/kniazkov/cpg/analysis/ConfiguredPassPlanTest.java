/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import static com.kniazkov.cpg.analysis.AnalysisResult.CALLS;
import static com.kniazkov.cpg.analysis.AnalysisResult.CFG;
import static com.kniazkov.cpg.analysis.AnalysisResult.HAS_TYPE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.Variable;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ConfiguredPassPlanTest {

    @Test
    void parserModesSelectRootsOfTheInternalPlan() {
        final var root = new Variable(null, "root");
        final var calls = new ScopedResult(new AnalysisProduct("calls", Set.of(Relation.CALLS), Set.of()), root);
        final var types = new ScopedResult(new AnalysisProduct("types", Set.of(Relation.HAS_TYPE), Set.of()), root);
        final var flow = new ScopedResult(new AnalysisProduct("cfg", Set.of(), Set.of()), root);
        final var names = new ScopedResult(new AnalysisProduct("names", Set.of(Relation.REFERS_TO), Set.of()), root);
        // The fixture exposes public categories without exposing their internal prerequisites.
        final Map<AnalysisResult, ScopedResult> available = Map.of(CALLS, calls, HAS_TYPE, types, CFG, flow);
        final List<PassContract> contracts = List.of(
            pass("calls", List.of(names), calls), pass("types", List.of(calls), types),
            pass("cfg", List.of(), flow), pass("names", List.of(), names));
        final var builder = ParserConfiguration.builder(Language.CPP03);

        final var full = plan(builder.build(), available, contracts);
        final var selected = plan(builder.analysis(CALLS, HAS_TYPE).build(), available, contracts);
        final var syntax = plan(builder.syntaxOnly().build(), available, contracts);

        assertEquals(Set.of("calls", "types", "cfg", "names"), Set.copyOf(full));
        assertEquals(List.of("names", "calls", "types"), selected);
        assertTrue(syntax.isEmpty());
    }

    private static PassContract pass(
        final String name, final List<ScopedResult> requires, final ScopedResult result
    ) {
        return new PassContract(name, requires, List.of(result), (graph, writer) -> {});
    }

    private static List<String> plan(
        final ParserConfiguration configuration, final Map<AnalysisResult, ScopedResult> available,
        final List<PassContract> contracts
    ) {
        final List<ScopedResult> requested = configuration.analysisResults(available.keySet())
            .stream().map(available::get).toList();
        return PassPlan.build(contracts, requested).steps()
            .stream().map(step -> step.contract().name()).toList();
    }
}
