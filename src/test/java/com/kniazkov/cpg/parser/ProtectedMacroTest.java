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
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.DirectiveOccurrence;
import com.kniazkov.cpg.tree.cpp.MacroOrigin;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import static org.junit.jupiter.api.Assertions.*;

class ProtectedMacroTest {
    private static final Instant TIME = Instant.parse("2003-01-02T03:04:05Z");
    private static final String ALL = "__LINE__, __FILE__, __DATE__, __TIME__, __cplusplus, __STDC__";
    private static final String USE = """
        #line 9 "virtual.cpp"
        #if defined(__cplusplus) && !defined(defined)
        int after() { log(%s); return 42; }
        #else
        #error wrong builtin
        #endif
        """.formatted(ALL);

    static Stream<Arguments> nameAndOperation() {
        return Stream.of("__LINE__", "__FILE__", "__DATE__", "__TIME__", "__cplusplus", "__STDC__", "defined")
            .flatMap(name -> Stream.of("#define", "#undef", "-D", "-U").map(operation -> Arguments.of(name, operation)));
    }

    @ParameterizedTest
    @MethodSource("nameAndOperation")
    void rejectsEveryProtectedOperationWithoutRemovingOrReplacingItsBinding(final String name, final String operation)
        throws Exception {
        final boolean setting = operation.startsWith("-");
        final String prefix = setting ? "" : operation + " " + name
            + (operation.equals("#define") ? name.equals("defined") ? "(x) 0" : " 999" : "") + "\n";
        final var operations = !setting ? List.<TranslationUnitOptions.MacroOperation>of()
            : List.of(operation.equals("-D") ? TranslationUnitOptions.MacroOperation.define(name + "=999")
                : TranslationUnitOptions.MacroOperation.undefine(name));
        final var options = new TranslationUnitOptions(Path.of(""), List.of(), operations).withTranslationInstant(TIME);
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("main.cpp", prefix + USE), options);
            for (final var graph : List.of(original, GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(original)))) {
                final var reports = DiagnosticCollector.findings(graph);
                assertEquals(1, reports.size());
                final var report = reports.getFirst().diagnostic();
                assertEquals(List.of(operation, name), report.parameters().subList(0, 2));
                assertEquals("preprocessing.protectedMacro", report.code());
                assertEquals(Diagnostic.Severity.ERROR, report.severity());
                assertEquals(setting, report.fragment().isEmpty());
                if (setting) {
                    assertEquals(List.of(graph.root()), reports.getFirst().anchors());
                    assertEquals("1", report.parameters().get(2));
                } else {
                    assertEquals(1, report.fragment().orElseThrow().begin().line());
                    assertInstanceOf(DirectiveOccurrence.class, reports.getFirst().anchors().getFirst());
                }
                assertIntact(graph);
            }
        }
    }

    @Nested
    @Statement(corpus = "cpp/03", id = "16.8/3", title = "Redefining Predefined Names")
    class RedefiningPredefinedNames {
        @Test
        void unmodifiedPredefinedNamesWorkInAConformingTranslationUnit() {
            // The standard vector leaves the names alone. Recovery from prohibited writes is a project policy.
            try (var parser = new Parser(Language.CPP03)) {
                final var graph = parser.parse(new StringSource("main.cpp", USE),
                    TranslationUnitOptions.DEFAULT.withTranslationInstant(TIME));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                assertIntact(graph);
            }
        }
    }

    @Test
    void ignoresInactiveOperationsAndPreservesOrdinaryConflictWarnings() {
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(new StringSource("main.cpp", """
                #if 0
                #define __LINE__ 999
                #undef __DATE__
                #define defined(x) 0
                #endif
                #define SDK 1
                #define SDK 2
                int sdk() { return SDK; }
                """ + USE), TranslationUnitOptions.DEFAULT.withTranslationInstant(TIME));
            final var reports = DiagnosticCollector.collect(graph);
            assertEquals(1, reports.size());
            assertEquals(Diagnostic.Severity.WARNING, reports.getFirst().severity());
            assertEquals("preprocessing.macroRedefinition", reports.getFirst().code());
            assertEquals(List.of(1, 2, 10, 42, 199711), LineMappingTest.integers(graph));
            assertEquals(List.of("sdk", "after"), ((TranslationUnit) graph.root()).functions().stream().map(f -> f.name()).toList());
        }
    }

    @Test
    void repeatedRejectedSettingsAreSeparateAndStayOnTheirOwningUnits() throws Exception {
        final var duplicate = TranslationUnitOptions.MacroOperation.undefine("__LINE__");
        final var options = new TranslationUnitOptions(Path.of(""), List.of(), List.of(duplicate, duplicate));
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parseProjectUnits(List.of(
                new Parser.ProjectInput(new StringSource("a.cpp", "int a() { return __LINE__; }"), options),
                new Parser.ProjectInput(new StringSource("b.cpp", "int b() { return __LINE__; }"), TranslationUnitOptions.DEFAULT)));
            final var json = GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph));
            final var reports = DiagnosticCollector.findings(json);
            assertEquals(List.of("1", "2"), reports.stream().map(f -> f.diagnostic().parameters().getLast()).toList());
            assertTrue(reports.stream().allMatch(f -> f.diagnostic().fragment().isEmpty()
                && f.anchors().getFirst().fragment().orElseThrow().source().name().equals("a.cpp")));
            assertEquals(List.of(1, 1), LineMappingTest.integers(json));
        }
    }

    @Test
    void directiveFreeSourcePublishesOnlyActualBuiltinProvenance() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final var input = new StringSource("plain.cpp", "int f() { return __LINE__; }");
            final var parsed = parser.parse(input);
            for (final var graph : List.of(parsed, GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(parsed)))) {
                final var expansion = graph.edges(graph.root()).stream().filter(e -> e.relation() == Relation.HAS_MACRO_EXPANSION)
                    .findFirst().orElseThrow().node();
                final var origin = expansion.fragment().orElseThrow();
                final int offset = input.text().indexOf("__LINE__");
                assertEquals("plain.cpp", origin.source().name());
                assertEquals(input.positionAt(offset), origin.begin());
                assertEquals(input.positionAt(offset + "__LINE__".length()), origin.end());
                final var definition = graph.edges(expansion).stream().filter(e -> e.relation() == Relation.HAS_MACRO_DEFINITION)
                    .findFirst().orElseThrow().node();
                assertEquals("__LINE__", graph.property(definition, Properties.NAME).orElseThrow());
                assertEquals("builtIn", graph.property(definition, MacroOrigin.MACRO_KIND).orElseThrow());
                assertTrue(definition.fragment().isEmpty());
            }
            final var plain = parser.parse(new StringSource("plain.cpp", "int f() { return 1; }"));
            assertTrue(plain.edges(plain.root()).stream().noneMatch(e -> e.relation() == Relation.HAS_MACRO_EXPANSION
                || e.relation() == Relation.HAS_MACRO_DEFINITION || e.relation() == Relation.HAS_DIRECTIVE));
        }
    }

    private static void assertIntact(final Graph graph) {
        assertEquals(List.of("after"), ((TranslationUnit) graph.root()).functions().stream().map(f -> f.name()).toList());
        assertEquals(List.of(1, 10, 42, 199711), LineMappingTest.integers(graph));
        assertEquals(List.of("03:04:05", "Jan  2 2003", "virtual.cpp"), PredefinedLocationTest.strings(graph));
        final var definitions = graph.edges(graph.root()).stream().filter(e -> e.relation() == Relation.HAS_MACRO_DEFINITION)
            .map(e -> e.node()).toList();
        assertEquals(6, definitions.size());
        assertTrue(definitions.stream().allMatch(d -> d.fragment().isEmpty()
            && graph.property(d, MacroOrigin.MACRO_KIND).orElseThrow().equals("builtIn")));
        assertFalse(definitions.stream().anyMatch(d -> graph.property(d, Properties.NAME).orElseThrow().equals("defined")));
    }
}
