/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.DirectiveOccurrence;
import com.kniazkov.cpg.tree.cpp.InactiveCode;
import com.kniazkov.cpg.tree.cpp.MacroOrigin.MacroDefinition;
import com.kniazkov.cpg.tree.cpp.MacroOrigin.MacroToken;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

final class ConfiguredPreprocessingFixture {
    static final String MAIN = """
        #include "tile.h"
        #include "tile.h"
        int fast();
        int slow();
        int run() {
        #if TILE_SIZE == 16
            return fast();
        #else
            return slow();
        #endif
        }
        """;
    static final String HEADER = """
        #ifndef TILE_H
        #define TILE_H
        #ifndef TILE_SIZE
        #define TILE_SIZE 16
        #endif
        #endif
        """;
    static final String PATH = "sdk/include/tile.h";
    static final String DEBUG = """
        #ifdef DEBUG
        int enabled();
        #else
        int disabled();
        #endif
        """;

    private ConfiguredPreprocessingFixture() { }

    static void check(final Graph graph, final String selected, final String origin, final String value) {
        final boolean missing = origin == null;
        final var unit = assertInstanceOf(TranslationUnit.class, graph.root());
        final var calls = graph.treeNodes().stream().filter(NamedCall.class::isInstance).map(NamedCall.class::cast).toList();
        assertEquals(1, calls.size());
        final var call = calls.getFirst();
        assertEquals(selected, call.name());
        final var target = unit.functions().stream().filter(f -> f.name().equals(selected)).findFirst().orElseThrow();
        assertEquals(List.of(target), targets(graph, call, Relation.CALLS));
        final int inactiveLine = selected.equals("fast") ? 9 : 7;
        assertTrue(targets(graph, unit, Relation.HAS_INACTIVE_CODE).stream().filter(InactiveCode.class::isInstance)
            .map(InactiveCode.class::cast).anyMatch(n -> n.range().source().name().equals("src/kernel.cpp")
                && n.range().begin().line() == inactiveLine && targets(graph, n, Relation.CALLS).isEmpty()));
        assertEquals(missing, graph.property(call, Properties.MAY_BE_ABSENT).orElse(false));
        assertTrue(graph.property(unit.functions().getLast(), Properties.MAY_BE_ABSENT).isEmpty());

        final var directives = targets(graph, unit, Relation.HAS_DIRECTIVE).stream().map(DirectiveOccurrence.class::cast).toList();
        final var includes = directives.stream().filter(n -> n.name().equals("include")).toList();
        assertEquals(2, includes.size());
        assertTrue(includes.stream().allMatch(n -> n.outcome() == (missing ? DirectiveOccurrence.Outcome.INCLUDE_FAILED
            : DirectiveOccurrence.Outcome.INCLUDE_RESOLVED)));
        final var condition = directives.stream().filter(n -> n.name().equals("if")
            && n.range().source().name().equals("src/kernel.cpp")).findFirst().orElseThrow();
        assertEquals(6, condition.range().begin().line());
        assertEquals(missing, graph.property(condition, DirectiveOccurrence.BRANCH_MAY_CHANGE).orElse(false));
        final var definitions = targets(graph, unit, Relation.HAS_MACRO_DEFINITION).stream()
            .map(MacroDefinition.class::cast).filter(d -> graph.property(d, Properties.NAME).orElseThrow().equals("TILE_SIZE")).toList();
        final var expansions = targets(graph, condition, Relation.HAS_MACRO_EXPANSION);
        if (missing) {
            assertTrue(definitions.isEmpty());
            assertTrue(expansions.isEmpty());
            assertTrue(includes.stream().allMatch(n -> targets(graph, n, Relation.HAS_DIAGNOSTIC).size() == 1));
            return;
        }
        assertEquals(1, definitions.size());
        assertEquals(1, expansions.size());
        final var definition = definitions.getFirst();
        assertEquals(origin, definition.fragment().orElseThrow().source().name());
        assertEquals(origin.startsWith("<initial-") ? 1 : 4, definition.fragment().orElseThrow().begin().line());
        final var expansion = expansions.getFirst();
        assertEquals(6, expansion.fragment().orElseThrow().begin().line());
        assertEquals(List.of(definition), targets(graph, expansion, Relation.HAS_MACRO_DEFINITION));
        final var original = assertInstanceOf(MacroToken.class, targets(graph, definition, Relation.HAS_MACRO_TOKEN).getFirst());
        final var emitted = assertInstanceOf(MacroToken.class, targets(graph, expansion, Relation.HAS_MACRO_TOKEN).getFirst());
        assertEquals(value, graph.property(original, Properties.NAME).orElseThrow());
        assertEquals(value, graph.property(emitted, Properties.NAME).orElseThrow());
        assertEquals(List.of(original), targets(graph, emitted, Relation.MACRO_TOKEN_ORIGIN));
    }

    static List<String> functionNames(final Graph graph) {
        return ((TranslationUnit) graph.root()).functions().stream().map(f -> f.name()).toList();
    }

    private static List<Node> targets(final Graph graph, final Node from, final Relation relation) {
        return graph.edges(from).stream().filter(e -> e.relation() == relation).map(e -> e.node()).toList();
    }
}
