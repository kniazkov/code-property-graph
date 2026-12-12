/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.tree.Property;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Binds two controlled passes to each syntax graph without adding a production pass. */
public final class ParserPassFixture {

    public static final Property<Integer> FIRST = new Property<>("fixtureFirst", Integer.class);
    public static final Property<Integer> SECOND = new Property<>("fixtureSecond", Integer.class);

    private ParserPassFixture() {
    }

    public static AnalysisPipeline pipeline(
        final Runnable onCatalog, final Pass firstPass, final Pass secondPass
    ) {
        return new AnalysisPipeline(graph -> {
            onCatalog.run();
            final var root = graph.root();
            final var first = new ScopedResult(new AnalysisProduct("first", Set.of(), Set.of(FIRST)), root);
            final var second = new ScopedResult(new AnalysisProduct("second", Set.of(), Set.of(SECOND)), root);
            return new AnalysisPipeline.Catalog(List.of(
                new PassContract("second", List.of(first), List.of(second), secondPass),
                new PassContract("first", List.of(), List.of(first), firstPass)),
                Map.of(AnalysisResult.CFG, List.of(second)));
        });
    }
}
