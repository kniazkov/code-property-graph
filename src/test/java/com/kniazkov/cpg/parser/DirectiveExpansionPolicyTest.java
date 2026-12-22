/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.PresumedLocations;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.DirectiveOccurrence;
import com.kniazkov.cpg.tree.cpp.MacroOrigin;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DirectiveExpansionPolicyTest {
    @Nested
    @Statement(corpus = "cpp/03", id = "16/4", title = "Macro Expansion Inside Directives")
    class MacroExpansionInsideDirectives {
        @Test
        void storesReplacementVerbatimAndExpandsOnlyAtItsEligibleUse() throws Exception {
            try (var parser = new Parser(Language.CPP03)) {
                final var original = parser.parse(new StringSource("main.cpp", """
                    #define MSG 7
                    #define ALIAS MSG
                    #if MSG
                    #error MSG
                    #endif
                    #undef MSG
                    #define MSG 9
                    int value() { return ALIAS; }
                    """));
                for (final var graph : views(original)) {
                    final var directives = directives(graph);
                    final var alias = find(directives, 2);
                    assertEquals("MSG", alias.replacement());
                    assertTrue(targets(graph, alias, Relation.HAS_MACRO_EXPANSION).isEmpty());
                    final var condition = targets(graph, find(directives, 3), Relation.HAS_MACRO_EXPANSION);
                    assertEquals(1, condition.size());
                    assertEquals(3, line(condition.getFirst()));
                    assertEquals("MSG", named(graph, condition.getFirst()));
                    assertEquals(1, line(targets(graph, condition.getFirst(), Relation.HAS_MACRO_DEFINITION).getFirst()));
                    assertReport(graph, find(directives, 4), "preprocessing.errorDirective", Diagnostic.Severity.ERROR, "MSG");
                    assertEquals("MSG", find(directives, 6).macroName());
                    assertTrue(targets(graph, find(directives, 6), Relation.HAS_MACRO_EXPANSION).isEmpty());
                    final var ordinary = targets(graph, graph.root(), Relation.HAS_MACRO_EXPANSION).getFirst();
                    assertEquals("ALIAS", named(graph, ordinary));
                    assertEquals(8, line(ordinary));
                    final var nested = targets(graph, ordinary, Relation.NESTED_MACRO_EXPANSION).getFirst();
                    assertEquals("MSG", named(graph, nested));
                    assertEquals(7, line(targets(graph, nested, Relation.HAS_MACRO_DEFINITION).getFirst()));
                    assertEquals(List.of(9), LineMappingTest.integers(graph));
                    assertEquals(List.of("value"), functions(graph));
                    assertEquals(1, DiagnosticCollector.collect(graph).size());
                }
            }
        }

        @Test
        void distinguishesWrittenOperandsFromComputedAndTestedFromSkippedBranches() throws Exception {
            final var requests = new ArrayList<String>();
            final var backing = SourceProvider.inMemory(Map.of("direct.h", "int direct();",
                "computed.h", "int computed();"));
            final SourceProvider provider = path -> { requests.add(path); return backing.read(path); };
            try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).sourceProvider(provider).build())) {
                final var original = parser.parse(new StringSource("main.cpp", """
                    #define MSG 7
                    #define HEADER "computed.h"
                    #define LOC 80 "computed.cpp"
                    #define BAD 90 "one" "two"
                    #include "direct.h"
                    #include HEADER
                    #line 40 "LOC"
                    int directLine();
                    #line LOC
                    int computedLine();
                    #line BAD
                    int afterBad();
                    #if defined(MSG) && MSG
                    int yes();
                    #elif BAD
                    #error skipped
                    #endif
                    #if 0
                    #error skipped
                    #elif MSG
                    int eligible();
                    #endif
                    """));
                assertEquals(List.of("direct.h", "computed.h"), requests);
                for (final var graph : views(original)) {
                    final var ds = directives(graph);
                    for (final int physical : List.of(5, 7, 15)) {
                        assertTrue(targets(graph, find(ds, physical), Relation.HAS_MACRO_EXPANSION).isEmpty());
                    }
                    for (final var use : Map.of(6, "HEADER", 9, "LOC", 11, "BAD", 13, "MSG", 20, "MSG").entrySet()) {
                        final var expansions = targets(graph, find(ds, use.getKey()), Relation.HAS_MACRO_EXPANSION);
                        assertEquals(List.of(use.getValue()), expansions.stream().map(n -> named(graph, n)).toList());
                        assertEquals(use.getKey(), line(expansions.getFirst()));
                    }
                    assertEquals(List.of("direct", "computed", "directLine", "computedLine", "afterBad", "yes", "eligible"),
                        functions(graph));
                    final var fs = ((TranslationUnit) graph.root()).functions();
                    assertEquals("LOC", PresumedLocations.fragment(graph, fs.get(2)).orElseThrow().source().name());
                    assertEquals("computed.cpp", PresumedLocations.fragment(graph, fs.get(4)).orElseThrow().source().name());
                    assertEquals(82, PresumedLocations.fragment(graph, fs.get(4)).orElseThrow().begin().line());
                    assertReport(graph, find(ds, 11), "preprocessing.invalidLineNumber", Diagnostic.Severity.ERROR, "BAD");
                    assertEquals(1, DiagnosticCollector.collect(graph).size());
                }
            }
        }

        @Test
        void preservesNamesMessagesAndIgnoredPragmasWhileRecoveringFromUnsupportedInput() throws Exception {
            final SourceProvider provider = path -> fail("No header should be read: " + path);
            try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).sourceProvider(provider).build())) {
                final var source = new StringSource("main.cpp", """
                    #define CMD define
                    #define MSG 7
                    #define PRAGMA once
                    #CMD X 1
                    #ifdef MSG
                    #warning MSG "two   spaces" 'x'
                    #endif
                    #ifndef X
                    #pragma PRAGMA
                    #endif
                    #if 0
                    #include "never.h"
                    #error MSG
                    #undef MSG
                    #define X 2
                    #endif
                    #include_next "never.h"
                    # 42 "gnu.cpp"
                    """ + "#define\u000b BLANK 1\n#define\u000c PAGE 1\n" + """
                    #if !defined(X) && !defined(BLANK) && !defined(PAGE)
                    int recovered() { return MSG; }
                    #endif
                    """);
                for (final var graph : views(parser.parse(source))) {
                    final var ds = directives(graph);
                    assertEquals("PRAGMA", find(ds, 9).pragmaName());
                    assertEquals(DirectiveOccurrence.Outcome.IGNORED_PRAGMA, find(ds, 9).outcome());
                    assertReport(graph, find(ds, 4), "preprocessing.unsupportedDirective", Diagnostic.Severity.ERROR, "CMD");
                    assertReport(graph, find(ds, 6), "preprocessing.warningDirective", Diagnostic.Severity.WARNING, "MSG \"two   spaces\" 'x'");
                    assertReport(graph, find(ds, 17), "preprocessing.unsupportedDirective", Diagnostic.Severity.ERROR, "include_next");
                    assertReport(graph, find(ds, 18), "preprocessing.unsupportedDirective", Diagnostic.Severity.ERROR, "42");
                    for (final int physical : List.of(19, 20)) {
                        assertReport(graph, find(ds, physical), "preprocessing.invalidDirectiveWhitespace", Diagnostic.Severity.ERROR);
                    }
                    assertTrue(ds.stream().noneMatch(d -> d.range().begin().line() >= 12 && d.range().begin().line() <= 15));
                    assertTrue(ds.stream().allMatch(d -> targets(graph, d, Relation.HAS_MACRO_EXPANSION).isEmpty()));
                    assertEquals(List.of("recovered"), functions(graph));
                    assertEquals(List.of(7), LineMappingTest.integers(graph));
                    assertEquals(6, DiagnosticCollector.collect(graph).size());
                }
            }
        }
    }

    @Test
    void generatedHashSequenceIsOrdinaryOutputNotARerunOfDirectiveRecognition() {
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(new StringSource("main.cpp", """
                #define GENERATED # define PHANTOM 5
                int malformed() { return GENERATED; }
                #ifdef PHANTOM
                #error fabricated definition
                #endif
                int tail() { return 9; }
                """));
            final var ds = directives(graph);
            assertEquals(List.of("define", "ifdef", "endif"), ds.stream().map(DirectiveOccurrence::name).toList());
            assertTrue(DiagnosticCollector.collect(graph).stream().noneMatch(d -> d.phase() == Diagnostic.Phase.PREPROCESSING));
            assertTrue(functions(graph).contains("tail"));
            final var whole = targets(graph, graph.root(), Relation.HAS_MACRO_EXPANSION).getFirst();
            assertEquals(List.of("#", "define", "PHANTOM", "5"),
                targets(graph, whole, Relation.HAS_MACRO_TOKEN).stream()
                    .sorted(Comparator.comparingInt(n -> graph.property(n, MacroOrigin.TOKEN_INDEX).orElseThrow()))
                    .map(n -> named(graph, n)).toList());
        }
    }

    private static void assertReport(final Graph graph, final Node owner, final String code,
                                     final Diagnostic.Severity severity, final String... parameters) {
        final var reports = targets(graph, owner, Relation.HAS_DIAGNOSTIC);
        assertEquals(1, reports.size(), code);
        final var report = assertInstanceOf(Diagnostic.class, reports.getFirst());
        assertEquals(code, report.code());
        assertEquals(severity, report.severity());
        assertEquals(Diagnostic.Phase.PREPROCESSING, report.phase());
        assertEquals(List.of(parameters), report.parameters());
        assertEquals(line(owner), line(report));
    }

    private static List<Graph> views(final Graph graph) throws Exception {
        return List.of(graph, GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph)));
    }

    private static List<DirectiveOccurrence> directives(final Graph graph) {
        return targets(graph, graph.root(), Relation.HAS_DIRECTIVE).stream().map(DirectiveOccurrence.class::cast)
            .sorted(Comparator.comparingInt(DirectiveExpansionPolicyTest::line)).toList();
    }

    private static DirectiveOccurrence find(final List<DirectiveOccurrence> directives, final int line) {
        return directives.stream().filter(d -> line(d) == line).findFirst().orElseThrow();
    }

    private static int line(final Node node) {
        return node.fragment().orElseThrow().begin().line();
    }

    private static String named(final Graph graph, final Node node) {
        return graph.property(node, Properties.NAME).orElseThrow();
    }

    private static List<Node> targets(final Graph graph, final Node node, final Relation relation) {
        return graph.edges(node).stream().filter(e -> e.relation() == relation).map(e -> e.node()).toList();
    }

    private static List<String> functions(final Graph graph) {
        return ((TranslationUnit) graph.root()).functions().stream().map(f -> f.name()).toList();
    }
}
