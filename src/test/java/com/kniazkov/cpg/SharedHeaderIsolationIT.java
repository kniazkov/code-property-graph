/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.graph.PresumedLocations;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.StringLiteral;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.DirectiveOccurrence;
import java.nio.file.Files;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SharedHeaderIsolationIT extends CliTestSupport {
    @Test
    void packagedCliReproducesEachUnitsValuesAndOnceDecision() throws Exception {
        for (final String file : List.of("a.cpp", "b.cpp")) {
            Files.writeString(temp.resolve(file), "#include \"shared.h\"\n#include \"shared.h\"\nint ENTRY() { return VALUE; }\n");
        }
        Files.writeString(temp.resolve("shared.h"), """
            #pragma once
            #line LOC
            int FN() { log(__FILE__, __DATE__, __TIME__); return __LINE__; }
            """);
        check("a", "left", 16, 40, "2003-01-02T03:04:05Z", "Jan  2 2003", "03:04:05");
        check("b", "right", 8, 70, "2004-12-31T23:59:59Z", "Dec 31 2004", "23:59:59");
    }

    private void check(final String entry, final String function, final int value, final int line,
                       final String instant, final String date, final String time) throws Exception {
        final var result = run("--language", "cpp03", "-DENTRY=" + entry, "-DFN=" + function,
            "-DVALUE=" + value, "-DLOC=" + line + " \"" + entry + ".dsl\"", "--translation-instant", instant,
            entry + ".cpp", "--json", entry + ".json");
        assertEquals(0, result.status(), result.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve(entry + ".json")));
        final var unit = (TranslationUnit) graph.root();
        assertEquals(List.of(function, entry), unit.functions().stream().map(f -> f.name()).toList());
        final var integers = graph.nodes().stream().filter(IntegerLiteral.class::isInstance).map(IntegerLiteral.class::cast)
            .map(IntegerLiteral::value).sorted().toList();
        assertEquals(List.of(value, line), integers);
        final var strings = graph.nodes().stream().filter(StringLiteral.class::isInstance).map(StringLiteral.class::cast)
            .map(StringLiteral::value).sorted().toList();
        assertEquals(List.of(entry + ".dsl", date, time).stream().sorted().toList(), strings);
        final var presumed = PresumedLocations.fragment(graph, unit.functions().getFirst()).orElseThrow();
        assertEquals(entry + ".dsl", presumed.source().name());
        assertEquals(line, presumed.begin().line());
        assertEquals(1, graph.edges(unit).stream().filter(e -> e.relation() == Relation.HAS_DIRECTIVE)
            .map(e -> (DirectiveOccurrence) e.node())
            .filter(d -> d.outcome() == DirectiveOccurrence.Outcome.INCLUDE_SKIPPED_PRAGMA_ONCE).count());
    }
}
