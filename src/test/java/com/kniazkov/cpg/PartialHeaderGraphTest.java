/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.parser.SourceProvider;
import com.kniazkov.cpg.parser.TranslationUnitOptions;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PartialHeaderGraphTest {
    private static final TranslationUnitOptions OPTIONS = new TranslationUnitOptions(Path.of(""), List.of(Path.of("vendor")), List.of());

    @Test
    void missingAndRestoredSdkAreIndependentPublicParserResults() throws Exception {
        final var headers = new ConcurrentHashMap<String, StringSource>();
        final var config = ParserConfiguration.builder(Language.CPP03)
            .sourceProvider(path -> java.util.Optional.ofNullable(headers.get(path))).build();
        try (var parser = new Parser(config)) {
            final var input = new StringSource("main.cpp", PartialHeaderGraphFixture.MAIN);
            final var missing = parser.parse(input, OPTIONS);
            PartialHeaderGraphFixture.checkMain(missing, false);
            PartialHeaderGraphFixture.checkMain(roundTrip(missing), false);
            headers.put("vendor/sdk/tile.h", new StringSource("vendor/sdk/tile.h", PartialHeaderGraphFixture.SDK));
            final var restored = parser.parse(input, OPTIONS);
            PartialHeaderGraphFixture.checkMain(restored, true);
            PartialHeaderGraphFixture.checkMain(roundTrip(restored), true);
            PartialHeaderGraphFixture.checkMain(missing, false);
        }
    }

    @Test
    void stdlibDoesNotInventAbsAndLocalDataFlowSurvivesAnUnrelatedMiss() throws Exception {
        for (final boolean present : List.of(false, true)) {
            final var provider = SourceProvider.inMemory(present ? Map.of("vendor/stdlib.h", "int abs(int);") : Map.of());
            try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).sourceProvider(provider).build())) {
                final var graph = parser.parse(new StringSource("main.cpp", PartialHeaderGraphFixture.ABS), OPTIONS);
                PartialHeaderGraphFixture.checkAbs(graph, present);
                PartialHeaderGraphFixture.checkAbs(roundTrip(graph), present);
                final var local = roundTrip(parser.parse(new StringSource("main.cpp",
                    "#include \"not-found.h\"\nint f(int x) { int y = x + 1; return y; }"), OPTIONS));
                final var f = ((TranslationUnit) local.root()).functions().getFirst();
                final var y = ((Declaration) f.body().statements().getFirst()).declarators().getFirst();
                final var read = ((Return) f.body().statements().getLast()).expression().orElseThrow();
                assertEquals(Set.of(y.initializer().orElseThrow()), local.incoming(y, Relation.DFG_INITIALIZES));
                assertEquals(Set.of(y), local.incoming(read, Relation.DFG_READ));
                assertEquals(Set.of(read), local.incoming(y, Relation.REFERS_TO));
                assertEquals(1, local.incoming(f.parameters().getFirst(), Relation.REFERS_TO).size());
            }
        }
    }

    private static Graph roundTrip(final Graph graph) throws Exception {
        return GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph));
    }
}
