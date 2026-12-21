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
import com.kniazkov.cpg.graph.Edge;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.DirectiveOccurrence;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class IncludeResolutionTest {
    @Test
    void directFormsUseOwnSearchOrderAndDoNotReadInactive() throws Exception {
        final var requested = new ArrayList<String>();
        final var stored = SourceProvider.inMemory(Map.of(
            "src/main.cpp", "#include \"tile.h\"\n#include <tile.h>\n#if 0\n#include \"unused.h\"\n#endif\nint tail();",
            "src/tile.h", "",
            "first/tile.h", "int fromHeader();",
            "second/tile.h", ""));
        try (var parser = parser(path -> {
            requested.add(path);
            return stored.read(path);
        })) {
            assertTrue(requested.isEmpty());
            final var graph = parser.parsePath("src/main.cpp", options("", "first", "second"));
            assertEquals(List.of("src/main.cpp", "src/tile.h", "first/tile.h"), requested);
            assertResults(graph, List.of("src/tile.h", "first/tile.h"));
            assertEquals(List.of(1, 2), includes(graph).stream().map(d -> d.range().begin().line()).toList());
            final var inactive = targets(graph, graph.root(), Relation.HAS_INACTIVE_CODE).getFirst().fragment().orElseThrow();
            assertEquals("#include \"unused.h\"", inactive.source().text(inactive).strip());
            assertEquals(List.of("fromHeader", "tail"), ((TranslationUnit) graph.root()).functions().stream()
                .map(function -> function.name()).toList());
            assertResults(GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph)),
                List.of("src/tile.h", "first/tile.h"));

            requested.clear();
            final var reversed = parser.parsePath("src/main.cpp", options("", "second", "first"));
            assertEquals(List.of("src/main.cpp", "src/tile.h", "second/tile.h"), requested);
            assertResults(reversed, List.of("src/tile.h", "second/tile.h"));
        }
    }

    @Test
    void anonymousInputUsesOnlyExplicitBaseAndOrderedIncludesAndPreservesItsName() {
        final var requested = new ArrayList<String>();
        try (var parser = parser(path -> {
            requested.add(path);
            return path.endsWith("include/tile.h") ? Optional.of(new StringSource("resolved/tile.h", "")) : Optional.empty();
        })) {
            final var anonymous = new StringSource("#include \"tile.h\"\nint tail();");
            final var graph = parser.parse(anonymous, options("/project", "sdk/include"));
            assertEquals(List.of("/project/tile.h", "/project/sdk/include/tile.h"), requested);
            assertResults(graph, List.of("resolved/tile.h"));
            assertEquals("", includes(graph).getFirst().range().source().name());

            requested.clear();
            assertResults(parser.parse(anonymous, options("", "sdk/include")), List.of("resolved/tile.h"));
            assertEquals(List.of("sdk/include/tile.h"), requested);

            requested.clear();
            final var missing = parser.parse(anonymous);
            assertTrue(requested.isEmpty());
            assertEquals(List.of("preprocessing.includeNotFound"), diagnostics(missing));
            assertEquals("tail", ((TranslationUnit) missing.root()).functions().getFirst().name());
        }
    }

    @Test
    void malformedLiteralsNeverReadAndIoFailureDoesNotFallThrough() {
        final var requested = new ArrayList<String>();
        try (var parser = parser(path -> {
            requested.add(path);
            if (path.equals("first/fail.h")) {
                throw new IOException("test failure");
            }
            return Optional.of(new StringSource(path, ""));
        })) {
            final String code = """
                #include
                #include ""
                #include <tile.h> extra
                #include "tile.h
                #include HEADER_MACRO
                #include <fail.h>
                #include <two words.h>
                int tail();
                """;
            final Graph graph = parser.parse(new StringSource("src/main.cpp", code), options("", "first", "second"));
            assertEquals(List.of("first/fail.h", "first/two words.h"), requested);
            assertEquals(List.of("preprocessing.invalidInclude", "preprocessing.invalidInclude",
                "preprocessing.invalidInclude", "preprocessing.invalidInclude", "preprocessing.invalidInclude",
                "preprocessing.includeReadFailed"),
                diagnostics(graph));
            assertEquals(DirectiveOccurrence.Outcome.INVALID_INCLUDE, includes(graph).get(4).outcome());
            assertEquals("first/two words.h", includes(graph).getLast().resolvedIncludeName());
            assertEquals("tail", ((TranslationUnit) graph.root()).functions().getFirst().name());
        }
    }

    @Test
    void literalNamesStayLexicallyInsideEachSearchDirectory() {
        final var requested = new ArrayList<String>();
        final var provider = SourceProvider.inMemory(Map.of(
            "src/nested/tile.h", "",
            "sdk/nested/tile.h", ""));
        try (var parser = parser(path -> {
            requested.add(path);
            return provider.read(path);
        })) {
            final String code = """
                #include "../demo.h"
                #include <nested/../../demo.h>
                #include "/virtual/demo.h"
                #include <nested/tile.h>
                #include "nested/tile.h"
                int tail();
                """;
            final var graph = parser.parse(new StringSource("src/main.cpp", code), options("", "sdk"));
            assertEquals(List.of("sdk/nested/tile.h", "src/nested/tile.h"), requested);
            assertEquals(List.of("preprocessing.invalidInclude", "preprocessing.invalidInclude",
                "preprocessing.invalidInclude"), diagnostics(graph));
            final var includes = includes(graph);
            assertEquals("sdk/nested/tile.h", includes.get(3).resolvedIncludeName());
            assertEquals("src/nested/tile.h", includes.get(4).resolvedIncludeName());
            assertEquals("tail", ((TranslationUnit) graph.root()).functions().getFirst().name());
        }
    }

    private static Parser parser(final SourceProvider provider) {
        return new Parser(ParserConfiguration.builder(Language.CPP03).sourceProvider(provider).maxWorkers(1).build());
    }

    private static TranslationUnitOptions options(final String workingDirectory, final String... paths) {
        return new TranslationUnitOptions(Path.of(workingDirectory), List.of(paths).stream().map(Path::of).toList(),
            List.of());
    }

    private static List<Node> targets(final Graph graph, final Node node, final Relation relation) {
        return graph.edges(node).stream().filter(edge -> edge.relation() == relation).map(Edge::node).toList();
    }

    private static List<DirectiveOccurrence> includes(final Graph graph) {
        return targets(graph, graph.root(), Relation.HAS_DIRECTIVE).stream().map(DirectiveOccurrence.class::cast)
            .filter(directive -> directive.name().equals("include"))
            .sorted(Comparator.comparingInt(directive -> directive.range().begin().line())).toList();
    }

    private static void assertResults(final Graph graph, final List<String> names) {
        assertEquals(names, includes(graph).stream().map(DirectiveOccurrence::resolvedIncludeName).toList());
        assertTrue(includes(graph).stream().allMatch(directive ->
            directive.outcome() == DirectiveOccurrence.Outcome.INCLUDE_RESOLVED));
        assertTrue(diagnostics(graph).isEmpty());
    }

    private static List<String> diagnostics(final Graph graph) {
        return includes(graph).stream().flatMap(directive -> targets(graph, directive, Relation.HAS_DIAGNOSTIC).stream())
            .map(Diagnostic.class::cast).map(Diagnostic::code).toList();
    }
}
