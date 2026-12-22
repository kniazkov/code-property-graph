/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.DirectiveOccurrence;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

final class PartialHeaderGraphFixture {
    static final String MAIN = """
        #include <vector>
        #include <sdk/tile.h>
        #include "config.h"

        int twice(int x) { return x + x; }
        int run(int x) {
            int y = twice(x);
            return sdk_read(y);
        }
        """;
    static final String SDK = "int sdk_read(int);";
    static final String ABS = "#include <stdlib.h>\nint apply(int x) { return abs(x); }";

    private PartialHeaderGraphFixture() { }

    static void checkMain(final Graph graph, final boolean hasSdk) {
        final var unit = assertInstanceOf(TranslationUnit.class, graph.root());
        final var functions = unit.functions();
        assertEquals(hasSdk ? List.of("sdk_read", "twice", "run") : List.of("twice", "run"),
            functions.stream().map(f -> f.name()).toList());
        final var twice = functions.get(functions.size() - 2);
        final var run = functions.getLast();
        final var twiceUses = graph.incoming(twice.parameters().getFirst(), Relation.REFERS_TO);
        assertEquals(2, twiceUses.size());
        twiceUses.forEach(use -> assertEquals(Set.of(twice.parameters().getFirst()), graph.incoming(use, Relation.DFG_READ)));

        final var y = assertInstanceOf(Declaration.class, run.body().statements().getFirst()).declarators().getFirst();
        final var localCall = assertInstanceOf(NamedCall.class, y.initializer().orElseThrow());
        final var returned = assertInstanceOf(Return.class, run.body().statements().getLast());
        final var externalCall = assertInstanceOf(NamedCall.class, returned.expression().orElseThrow());
        final var xUse = localCall.arguments().getFirst();
        final var yUse = externalCall.arguments().getFirst();
        assertEquals("twice", localCall.name());
        assertEquals("sdk_read", externalCall.name());
        assertTarget(graph, localCall, Relation.CALLS, twice);
        assertTarget(graph, xUse, Relation.REFERS_TO, run.parameters().getFirst());
        assertTarget(graph, yUse, Relation.REFERS_TO, y);
        assertEquals(Set.of(localCall), graph.incoming(y, Relation.DFG_INITIALIZES));
        assertEquals(Set.of(run.parameters().getFirst()), graph.incoming(xUse, Relation.DFG_READ));
        assertEquals(Set.of(y), graph.incoming(yUse, Relation.DFG_READ));
        assertFalse(graph.incoming(localCall, Relation.DFG_RETURN).isEmpty());
        assertTrue(graph.incoming(externalCall, Relation.DFG_RETURN).isEmpty());
        if (hasSdk) {
            assertTarget(graph, externalCall, Relation.CALLS, functions.getFirst());
            assertEquals("vendor/sdk/tile.h", functions.getFirst().fragment().orElseThrow().source().name());
        } else {
            assertTrue(targets(graph, externalCall, Relation.CALLS).isEmpty());
        }

        final var includes = directives(graph);
        assertEquals(3, includes.size());
        checkMissing(graph, includes.get(0), 1, "<vector>", "vector", true);
        if (hasSdk) {
            assertEquals(DirectiveOccurrence.Outcome.INCLUDE_RESOLVED, includes.get(1).outcome());
            assertEquals(2, includes.get(1).range().begin().line());
            assertEquals("vendor/sdk/tile.h", includes.get(1).resolvedIncludeName());
            assertTrue(targets(graph, includes.get(1), Relation.HAS_DIAGNOSTIC).isEmpty());
        } else {
            checkMissing(graph, includes.get(1), 2, "<sdk/tile.h>", "sdk/tile.h", false);
        }
        checkMissing(graph, includes.get(2), 3, "\"config.h\"", "config.h", false);
    }

    static void checkAbs(final Graph graph, final boolean present) {
        final var functions = assertInstanceOf(TranslationUnit.class, graph.root()).functions();
        final var f = functions.getLast();
        final var call = assertInstanceOf(NamedCall.class,
            assertInstanceOf(Return.class, f.body().statements().getLast()).expression().orElseThrow());
        assertEquals("abs", call.name());
        assertTarget(graph, call.arguments().getFirst(), Relation.REFERS_TO, f.parameters().getFirst());
        if (present) {
            assertEquals(List.of("abs", "apply"), functions.stream().map(n -> n.name()).toList());
            assertTarget(graph, call, Relation.CALLS, functions.getFirst());
            assertEquals(DirectiveOccurrence.Outcome.INCLUDE_RESOLVED, directives(graph).getFirst().outcome());
        } else {
            assertEquals(List.of("apply"), functions.stream().map(n -> n.name()).toList());
            checkMissing(graph, directives(graph).getFirst(), 1, "<stdlib.h>", "stdlib.h", true);
            assertTrue(targets(graph, call, Relation.CALLS).isEmpty());
        }
    }

    static List<DirectiveOccurrence> directives(final Graph graph) {
        return targets(graph, graph.root(), Relation.HAS_DIRECTIVE).stream().map(DirectiveOccurrence.class::cast)
            .sorted(Comparator.comparingInt(d -> d.range().begin().line())).toList();
    }

    static void checkMissing(final Graph graph, final DirectiveOccurrence directive, final int line,
                             final String spelling, final String requested, final boolean allowed) {
        assertEquals(line, directive.range().begin().line());
        assertEquals(1, directive.range().begin().column());
        assertEquals("main.cpp", directive.range().source().name());
        assertEquals(spelling, directive.includeHeaderSpelling());
        assertEquals(spelling, directive.includeWrittenSpelling());
        assertEquals(allowed ? DirectiveOccurrence.Outcome.INCLUDE_MISSING_ALLOWED : DirectiveOccurrence.Outcome.INCLUDE_FAILED,
            directive.outcome());
        final var diagnostics = targets(graph, directive, Relation.HAS_DIAGNOSTIC);
        assertEquals(1, diagnostics.size());
        final var diagnostic = assertInstanceOf(Diagnostic.class, diagnostics.getFirst());
        assertEquals(allowed ? Diagnostic.Severity.INFO : Diagnostic.Severity.ERROR, diagnostic.severity());
        assertEquals(allowed ? "preprocessing.includeMissingAllowed" : "preprocessing.includeNotFound", diagnostic.code());
        assertEquals(List.of(requested), diagnostic.parameters());
        assertEquals(line, diagnostic.fragment().orElseThrow().begin().line());
    }

    private static List<Node> targets(final Graph graph, final Node source, final Relation relation) {
        return graph.edges(source).stream().filter(edge -> edge.relation() == relation).map(edge -> edge.node()).toList();
    }

    private static void assertTarget(final Graph graph, final Node source, final Relation relation, final Node target) {
        assertEquals(List.of(target), targets(graph, source, relation));
    }
}
