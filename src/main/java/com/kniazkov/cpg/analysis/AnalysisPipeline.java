/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.ParserConfiguration;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.function.Function;

/** Connects the parser's analysis settings to the internal pass planner and runner. */
public final class AnalysisPipeline {

    // The prototype has a syntax backend but no production passes yet.
    private static final Catalog EMPTY = new Catalog(List.of(), Map.of());

    private final Function<Graph, Catalog> catalog;

    AnalysisPipeline(final Function<Graph, Catalog> catalog) {
        this.catalog = Objects.requireNonNull(catalog, "catalog");
    }

    /** Selects the built-in catalog for the language revision. */
    public static AnalysisPipeline forLanguage(final Language language) {
        return switch (language) {
            case CPP03 -> new AnalysisPipeline(graph -> EMPTY);
        };
    }

    /**
     * Applies the configured analysis to the syntax graph on the parser's worker budget.
     * A failed plan does not appear to the caller as a fully analyzed graph.
     *
     * @throws InterruptedException if the coordinator is interrupted
     */
    public Graph run(final Graph graph, final ParserConfiguration configuration, final ExecutorService workers)
        throws InterruptedException {
        if (configuration.analysisMode() == ParserConfiguration.AnalysisMode.SYNTAX_ONLY) {
            // Do not even bind passes to the graph for a syntax-only run.
            return graph;
        }
        final Catalog available = catalog.apply(graph);
        final List<ScopedResult> requested = configuration.analysisResults(available.outputs().keySet()).stream()
            .flatMap(category -> available.outputs().get(category).stream()).toList();
        if (requested.isEmpty()) {
            return graph;
        }
        final var result = AnalysisOrchestrator.run(graph, PassPlan.build(available.contracts(), requested), workers);
        if (!result.failures().isEmpty()) {
            final var first = result.failures().getFirst();
            final var error = new IllegalStateException("Analysis pass failed: " + first.contract().name(), first.cause());
            result.failures().stream().skip(1).map(AnalysisOrchestrator.Failure::cause).forEach(error::addSuppressed);
            throw error;
        }
        return result.graph();
    }

    /** Products are bound to nodes of the current graph, never shared between parse runs. */
    record Catalog(List<PassContract> contracts, Map<AnalysisResult, List<ScopedResult>> outputs) {
    }
}
