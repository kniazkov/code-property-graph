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
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.DirectiveOccurrence;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class ComputedIncludeTest {
    @Nested
    @Statement(corpus = "cpp/03", id = "16.2/4", title = "Computed Inclusion")
    class Coverage {
        @Test
        void rescanProducesDirectQuotedAndAngleFormsWithProvenance() throws Exception {
            final var requests = new ArrayList<String>();
            final Graph graph = parse("""
                #define LEAF "tile.h"
                #define LOCAL LEAF
                #define SDK <sdk/tile.h>
                #define STRINGIFY(name) #name
                #include LOCAL
                #include SDK
                #include STRINGIFY(generated.h)
                #include <SDK>
                #include "LOCAL"
                int tail();
                """, requests, Map.of(
                "src/tile.h", "int local();", "vendor/sdk/tile.h", "int sdk();",
                "src/generated.h", "int generated();", "vendor/SDK", "", "src/LOCAL", ""));
            assertEquals(List.of("src/tile.h", "vendor/sdk/tile.h", "src/generated.h", "vendor/SDK", "src/LOCAL"), requests);
            assertEquals(List.of("local", "sdk", "generated", "tail"), names(graph));
            final var restored = GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph));
            final var invocations = restored.nodes().stream().filter(n -> n instanceof DirectiveOccurrence d
                && d.name().equals("include") && restored.edges(n).stream()
                    .anyMatch(e -> e.relation() == Relation.HAS_MACRO_EXPANSION)).toList();
            assertEquals(3, invocations.size());
            assertTrue(restored.nodes().stream().flatMap(n -> restored.edges(n).stream())
                .anyMatch(e -> e.relation() == Relation.MACRO_TOKEN_ORIGIN));
        }
    }

    @Test
    void preservesRequiredSpacingAndLiteralBackslashes() {
        final var requests = new ArrayList<String>();
        final var graph = parse("#define ANGLE <  some   file.h   >\n#define BACK \"dir\\\\file.h\"\n"
            + "#include ANGLE\n#include BACK\nint tail();", requests,
            Map.of("vendor/ some file.h", "int spaced();", "src/dir\\\\file.h", "int backslashes();"));
        assertEquals(List.of("vendor/ some file.h", "src/dir\\\\file.h"), requests);
        assertEquals(List.of("spaced", "backslashes", "tail"), names(graph));
    }

    @Test
    void malformedOperandsDoNotReadAndLaterCodeRemains() {
        final var requests = new ArrayList<String>();
        final var graph = parse("""
            #define EMPTY
            #define WIDE L"wide.h"
            #define DOUBLE "bad" ".h"
            #define TOKEN "tile.h" extra
            #define PASTE(a,b) a ## b
            #include EMPTY
            #include WIDE
            #include DOUBLE
            #include TOKEN
            #include PASTE(+,*)
            #include "bad" ".h"
            int tail();
            """, requests, Map.of("src/bad", "int wrong();"));
        assertTrue(requests.isEmpty());
        assertEquals(List.of("tail"), names(graph));
        assertEquals(6, DiagnosticCollector.collect(graph).stream().filter(d -> d.code().equals("preprocessing.invalidInclude")).count());
    }

    private static Graph parse(final String code, final List<String> requests, final Map<String, String> files) {
        final var provider = SourceProvider.inMemory(files);
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).sourceProvider(path -> {
            requests.add(path);
            return provider.read(path);
        }).build())) {
            return parser.parse(new StringSource("src/main.cpp", code),
                new TranslationUnitOptions(Path.of(""), List.of(Path.of("vendor")), List.of()));
        }
    }

    private static List<String> names(final Graph graph) {
        return ((TranslationUnit) graph.root()).functions().stream().map(f -> f.name()).toList();
    }
}
