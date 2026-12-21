/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.DirectiveOccurrence;
import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class IncludeReadFailureTest {
    @Test
    void nestedAccessDeniedAndReadErrorStopOnlyTheirOwnSearch() throws Exception {
        for (final boolean denied : new boolean[] {true, false}) {
            final var requests = new ArrayList<String>();
            final SourceProvider provider = path -> {
                requests.add(path);
                return switch (path) {
                    case "first/entry.h" -> Optional.of(new StringSource(path, """
                        #include "tile.h"
                        #if 0
                        #include "inactive.h"
                        #endif
                        """));
                    case "first/tile.h" -> throw denied ? new AccessDeniedException(path) : new IOException("test read error");
                    case "second/helpers.h" -> Optional.of(new StringSource(path, "int helper();"));
                    default -> Optional.empty();
                };
            };
            final var config = ParserConfiguration.builder(Language.CPP03).sourceProvider(provider).build();
            try (var parser = new Parser(config)) {
                final var graph = parser.parse(new StringSource("src/main.cpp", """
                    #include <entry.h>
                    #include <helpers.h>
                    int tail();
                    """), new TranslationUnitOptions(Path.of(""), List.of(Path.of("first"), Path.of("second")), List.of()));
                assertEquals(List.of("first/entry.h", "first/tile.h", "first/helpers.h", "second/helpers.h"), requests);
                final var copy = GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph));
                final var stop = copy.nodes().stream().filter(n -> copy.property(n, DirectiveOccurrence.INCLUDE_FAILURE_KIND)
                    .isPresent()).findFirst().orElseThrow();
                assertEquals(denied ? "accessDenied" : "readError",
                    copy.property(stop, DirectiveOccurrence.INCLUDE_FAILURE_KIND).orElseThrow());
                assertEquals("first/tile.h", copy.property(stop, DirectiveOccurrence.INCLUDE_FAILED_CANDIDATE).orElseThrow());
                assertEquals(1, copy.incoming(stop, Relation.HAS_NESTED_INCLUDE).size());
                final var diagnostic = (Diagnostic) copy.edges(stop).stream()
                    .filter(e -> e.relation() == Relation.HAS_DIAGNOSTIC).findFirst().orElseThrow().node();
                assertEquals(Diagnostic.Phase.PREPROCESSING, diagnostic.phase());
                assertEquals(List.of("tile.h", "first/tile.h"), diagnostic.parameters());
                assertEquals(List.of("helper", "tail"), ((TranslationUnit) copy.root()).functions().stream()
                    .map(function -> function.name()).toList());
                assertTrue(requests.stream().noneMatch(path -> path.equals("second/tile.h")));
            }
        }
    }
    @Test
    void angleSearchDistinguishesDeniedAbsentAndEmptyCandidates() {
        for (final String mode : List.of("denied", "absent", "empty")) {
            final var requests = new ArrayList<String>();
            final SourceProvider provider = path -> {
                requests.add(path);
                if (path.equals("first/tile.h")) {
                    if (mode.equals("denied")) {
                        throw new AccessDeniedException(path);
                    }
                    return mode.equals("empty") ? Optional.of(new StringSource(path, "")) : Optional.empty();
                }
                return Optional.of(new StringSource(path, "int sdk_read(int x);"));
            };
            final var config = ParserConfiguration.builder(Language.CPP03).sourceProvider(provider).build();
            try (var parser = new Parser(config)) {
                final var graph = parser.parse(new StringSource("src/main.cpp", """
                    #include <tile.h>
                    int twice(int x) { return x + x; }
                    int run(int x) { return sdk_read(twice(x)); }
                    """), new TranslationUnitOptions(Path.of(""), List.of(Path.of("first"), Path.of("second")), List.of()));
                final var targets = graph.nodes().stream().flatMap(n -> graph.edges(n).stream())
                    .filter(e -> e.relation() == Relation.CALLS).map(e -> ((com.kniazkov.cpg.tree.Function) e.node()).name())
                    .sorted().toList();
                assertEquals(mode.equals("absent") ? List.of("sdk_read", "twice") : List.of("twice"), targets);
                assertEquals(mode.equals("absent") ? List.of("first/tile.h", "second/tile.h") : List.of("first/tile.h"), requests);
            }
        }
    }
}
