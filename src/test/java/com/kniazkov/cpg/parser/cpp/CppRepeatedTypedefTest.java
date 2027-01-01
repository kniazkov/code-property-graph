/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.analysis.DiagnosticMessages;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.DiagnosticLevel;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.parser.SourceProvider;
import com.kniazkov.cpg.parser.TranslationUnitOptions;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.CvQualifiers;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Identifier;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CppRepeatedTypedefTest {
    @Test
    void exactFixtureDiagnosesOnlyLaterConflictAndEarlierAliasRetainsItsType() throws Exception {
        final String source = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/lookup/repeated-typedef.cpp"));
        assertEquals("typedef int I; typedef I J; typedef int I; typedef double I; J value;\n", source);
        for (final var configuration : List.of(ParserConfiguration.builder(Language.CPP03).build(),
            ParserConfiguration.builder(Language.CPP03).diagnosticLevel(DiagnosticLevel.OFF).build(),
            ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.REFERS_TO).build())) {
            try (var parser = new Parser(configuration)) {
                final var original = parser.parse(new StringSource("repeat.cpp", source));
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var unit = (TranslationUnit) graph.root();
                    final var one = item(unit.declarations().get(0));
                    final var j = item(unit.declarations().get(1));
                    final var three = item(unit.declarations().get(2));
                    final var conflict = item(unit.declarations().get(3));
                    final var value = item(unit.declarations().get(4));
                    assertNotSame(one, three);
                    assertNotSame(three, conflict);
                    refers(graph, baseName(graph, j), one);
                    refers(graph, baseName(graph, value), j);
                    final var scope = graph.scope(unit).orElseThrow();
                    assertEquals(Set.of(one, j, three, conflict, value),
                        Set.copyOf(DirectiveLifecycleChecks.targets(graph, scope, Relation.DECLARES)));
                    if (configuration.analysisMode() == ParserConfiguration.AnalysisMode.FULL) {
                        final var canonical = type(graph, one);
                        assertSame(canonical, type(graph, three));
                        assertSame(canonical, type(graph, j));
                        assertSame(canonical, type(graph, value));
                        assertEquals(ComputedType.Kind.INT, canonical.kind());
                        assertEquals(ComputedType.Kind.DOUBLE, type(graph, conflict).kind());
                        if (configuration.diagnosticLevel() != DiagnosticLevel.OFF) {
                            final var findings = DiagnosticCollector.findings(graph);
                            assertEquals(1, findings.size());
                            final var finding = findings.getFirst();
                            assertEquals(List.of(conflict), finding.anchors());
                            assertEquals("type.conflictingTypedef", finding.diagnostic().code());
                            assertEquals(List.of("I"), finding.diagnostic().parameters());
                            assertEquals(conflict.fragment().orElseThrow().begin(), finding.diagnostic().fragment().orElseThrow().begin());
                            assertEquals(conflict.fragment().orElseThrow().end(), finding.diagnostic().fragment().orElseThrow().end());
                            assertEquals(source.indexOf("I; J"), finding.diagnostic().fragment().orElseThrow().begin().offset());
                            assertNotEquals(finding.diagnostic().code(), DiagnosticMessages.forLocale(Locale.ENGLISH).format(finding.diagnostic()));
                            assertNotEquals(finding.diagnostic().code(), DiagnosticMessages.forLocale(Locale.forLanguageTag("ru")).format(finding.diagnostic()));
                        } else {
                            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                        }
                    } else {
                        assertTrue(graph.nodes().stream().noneMatch(ComputedType.class::isInstance));
                        assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                    }
                }
            }
        }
    }

    @Test
    void repeatedEquivalentAliasesChooseEarliestVisibleButConflictAndUnknownStopLookup() throws Exception {
        final String source = "typedef int I; typedef I I; I n; typedef int I; I m; typedef double I; I bad; "
            + "typedef Missing U; typedef int U; U unknown; int f(){typedef long I; typedef long I; I local; return 0;} "
            + "typedef B A; typedef A B; B cycle;";
        for (final var configuration : List.of(ParserConfiguration.builder(Language.CPP03).build(),
            ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.REFERS_TO).build())) {
            try (var parser = new Parser(configuration)) {
                final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("lookup.cpp", source)));
                final var unit = (TranslationUnit) graph.root();
                final var first = item(unit.declarations().getFirst());
                final var second = item(unit.declarations().get(1));
                refers(graph, baseName(graph, second), first);
                refers(graph, baseName(graph, named(graph, "n")), first);
                refers(graph, baseName(graph, named(graph, "m")), first);
                refers(graph, baseName(graph, named(graph, "bad")), null);
                refers(graph, baseName(graph, named(graph, "unknown")), null);
                refers(graph, baseName(graph, named(graph, "cycle")), named(graph, "B"));
                final var local = named(graph, "local");
                final var localAlias = item(unit.functions().getFirst().body().statements().getFirst());
                refers(graph, baseName(graph, local), localAlias);
                if (configuration.analysisMode() == ParserConfiguration.AnalysisMode.FULL) {
                    assertSame(type(graph, first), type(graph, named(graph, "n")));
                    assertSame(type(graph, first), type(graph, named(graph, "m")));
                    assertSame(type(graph, localAlias), type(graph, local));
                    assertEquals(ComputedType.Kind.LONG, type(graph, local).kind());
                    for (final String name : List.of("bad", "unknown", "cycle")) assertNoType(graph, named(graph, name));
                    final var reports = DiagnosticCollector.collect(graph);
                    assertEquals(1, reports.size());
                    assertEquals("type.conflictingTypedef", reports.getFirst().code());
                } else {
                    assertTrue(graph.nodes().stream().noneMatch(ComputedType.class::isInstance));
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
    }

    @Test
    void equivalentNamesInDifferentTargetProfilesAndIncludeOccurrencesStayLocal() throws Exception {
        final var configuration = ParserConfiguration.builder(Language.CPP03)
            .sourceProvider(SourceProvider.inMemory(Map.of("first.h", " ".repeat(300) + "typedef long I;\n",
                "second.h", "typedef long I;\n"))).maxWorkers(2).build();
        final String source = "#include \"first.h\"\n#include \"second.h\"\nI value;\n";
        try (var parser = new Parser(configuration)) {
            final var units = List.of(com.kniazkov.cpg.parser.cpp.CppTargetDataModel.ILP32,
                com.kniazkov.cpg.parser.cpp.CppTargetDataModel.LP64).stream().map(model ->
                new Parser.ProjectInput(new StringSource("same.cpp", source), TranslationUnitOptions.DEFAULT.withCppDataModel(model))).toList();
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parseProjectUnits(units));
            final var types = new java.util.ArrayList<ComputedType>();
            for (final var unit : ((com.kniazkov.cpg.tree.Project) graph.root()).translationUnits()) {
                final var first = item(unit.declarations().getFirst());
                final var second = item(unit.declarations().get(1));
                final var value = item(unit.declarations().getLast());
                assertTrue(first.fragment().orElseThrow().begin().offset() > second.fragment().orElseThrow().begin().offset());
                assertTrue(graph.property(first, Properties.DECLARATION_ORDER).orElseThrow()
                    < graph.property(second, Properties.DECLARATION_ORDER).orElseThrow());
                refers(graph, baseName(graph, value), first);
                assertSame(type(graph, first), type(graph, second));
                assertSame(type(graph, first), type(graph, value));
                types.add(type(graph, first));
            }
            assertNotSame(types.getFirst(), types.getLast());
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        }
        final var ilp32 = TranslationUnitOptions.DEFAULT.withCppDataModel(com.kniazkov.cpg.parser.cpp.CppTargetDataModel.ILP32);
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("ranks.cpp",
                "typedef int I; typedef long I; I value;"), ilp32));
            final var unit = (TranslationUnit) graph.root();
            assertEquals(ComputedType.Kind.INT, type(graph, item(unit.declarations().getFirst())).kind());
            assertEquals(ComputedType.Kind.LONG, type(graph, item(unit.declarations().get(1))).kind());
            assertNotSame(type(graph, item(unit.declarations().getFirst())), type(graph, item(unit.declarations().get(1))));
            assertEquals("type.conflictingTypedef", DiagnosticCollector.collect(graph).getFirst().code());
            refers(graph, baseName(graph, named(graph, "value")), null);
            assertNoType(graph, named(graph, "value"));
        }
    }

    @Test
    void cvPointerArrayAndPlainReferenceAliasesCompareByExactCanonicalType() throws Exception {
        final String source = "typedef const int CI; const CI scalar=1; typedef CI CI2; typedef const int CI2; CI2 y=2; "
            + "typedef int *P; typedef int *const CP; typedef const P CP; extern CP p; "
            + "typedef const int *CP; extern CP badp; "
            + "typedef int A[2]; typedef int A[2]; extern const A ca; extern const int direct[2]; "
            + "typedef int A[3]; extern A bada; "
            + "typedef int U[]; typedef int U[]; extern const U cu; extern const int directu[]; "
            + "typedef int *AP[2]; typedef int *AP[2]; extern const AP cap; extern int *const directap[2]; "
            + "int n; typedef int &RI; typedef RI RI; RI r=n; typedef const int &RI; RI badr=n;";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("cv-repeat.cpp", source)));
            final var aliases = repeated(graph, "CI2");
            assertSame(type(graph, aliases.getFirst()), type(graph, aliases.getLast()));
            refers(graph, baseName(graph, named(graph, "y")), aliases.getFirst());
            final var ci = named(graph, "CI");
            assertSame(type(graph, ci), type(graph, named(graph, "scalar")));
            assertSame(type(graph, ci), type(graph, named(graph, "y")));
            final var cp = repeated(graph, "CP");
            assertSame(type(graph, cp.get(0)), type(graph, cp.get(1)));
            assertNotSame(type(graph, cp.get(0)), type(graph, cp.get(2)));
            assertEquals(CvQualifiers.CONST, type(graph, named(graph, "p")).qualifiers());
            refers(graph, baseName(graph, named(graph, "p")), cp.getFirst());
            refers(graph, baseName(graph, named(graph, "badp")), null);
            assertNoType(graph, named(graph, "badp"));
            final var arrays = repeated(graph, "A");
            assertSame(type(graph, arrays.get(0)), type(graph, arrays.get(1)));
            assertNotSame(type(graph, arrays.get(0)), type(graph, arrays.get(2)));
            refers(graph, baseName(graph, named(graph, "ca")), arrays.getFirst());
            assertSame(type(graph, named(graph, "ca")), type(graph, named(graph, "direct")));
            assertNoType(graph, named(graph, "bada"));
            final var incomplete = repeated(graph, "U");
            assertSame(type(graph, incomplete.getFirst()), type(graph, incomplete.getLast()));
            refers(graph, baseName(graph, named(graph, "cu")), incomplete.getFirst());
            assertSame(type(graph, named(graph, "cu")), type(graph, named(graph, "directu")));
            assertTrue(type(graph, named(graph, "cu")).arrayBound().isEmpty());
            final var pointerArrays = repeated(graph, "AP");
            assertSame(type(graph, pointerArrays.getFirst()), type(graph, pointerArrays.getLast()));
            refers(graph, baseName(graph, named(graph, "cap")), pointerArrays.getFirst());
            assertSame(type(graph, named(graph, "cap")), type(graph, named(graph, "directap")));
            final var refs = repeated(graph, "RI");
            assertSame(type(graph, refs.get(0)), type(graph, refs.get(1)));
            assertNotSame(type(graph, refs.get(0)), type(graph, refs.get(2)));
            refers(graph, baseName(graph, named(graph, "r")), refs.getFirst());
            assertSame(type(graph, named(graph, "r")), type(graph, refs.getFirst()));
            assertNoType(graph, named(graph, "badr"));
            assertEquals(List.of("CP", "A", "RI"), DiagnosticCollector.collect(graph).stream()
                .map(d -> d.parameters().getFirst()).toList());
        }
    }

    @Test
    void classScopeRemainsUnresolvedAndHistoricalAliasCompositionCanRepeat() throws Exception {
        final String source = "class C { typedef int I; typedef int I; I a; }; "
            + "typedef int &RI; typedef const RI &Other; typedef Other Other; Other b;";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("later.cpp", source)));
            refers(graph, baseName(graph, named(graph, "a")), null);
            assertNoType(graph, named(graph, "a"));
            final var others = repeated(graph, "Other");
            assertEquals(2, others.size());
            assertSame(type(graph, others.getFirst()), type(graph, others.getLast()));
            final var b = named(graph, "b");
            refers(graph, baseName(graph, b), others.getFirst());
            assertSame(type(graph, b), type(graph, others.getFirst()));
            final var referent = assertInstanceOf(ComputedType.class,
                DirectiveLifecycleChecks.targets(graph, type(graph, b), Relation.TYPE_ELEMENT).getFirst());
            assertEquals(CvQualifiers.CONST, referent.qualifiers());
            final var diagnostics = DiagnosticCollector.collect(graph);
            assertEquals(1, diagnostics.size());
            final var diagnostic = diagnostics.getFirst();
            assertEquals("scope.classTypedefRedeclaration", diagnostic.code());
            assertEquals(List.of("I"), diagnostic.parameters());
            assertEquals(37, diagnostic.fragment().orElseThrow().begin().offset());
            assertEquals(38, diagnostic.fragment().orElseThrow().end().offset());
            final var later = repeated(graph, "I").getLast();
            assertEquals(9, later.property(Properties.TOKEN_ORDINAL).orElseThrow());
            assertEquals(10, later.property(Properties.DECLARATION_ORDER).orElseThrow());
            assertEquals(List.of(diagnostic), DirectiveLifecycleChecks.targets(graph, later, Relation.HAS_DIAGNOSTIC));
        }
    }

    @Test
    void exactCorpusRepeatAndConflictExamples() throws Exception {
        final var configuration = ParserConfiguration.builder(Language.CPP03)
            .sourceProvider(SourceProvider.inMemory(Map.of("headers/cassert", "void assert(int);\n")))
            .translationUnit(new TranslationUnitOptions(Path.of(""), List.of(Path.of("headers")), List.of())).build();
        try (var parser = new Parser(configuration)) {
            final String good = Files.readString(Path.of("specifications/cpp/03/tests/7.1.3-2/t_7_1_3_2_001.cpp"));
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("same.cpp", good)));
            final var aliases = repeated(graph, "I");
            assertEquals(3, aliases.size());
            assertSame(type(graph, aliases.getFirst()), type(graph, aliases.get(1)));
            assertSame(type(graph, aliases.getFirst()), type(graph, aliases.getLast()));
            refers(graph, baseName(graph, aliases.getLast()), aliases.getFirst());
            refers(graph, baseName(graph, named(graph, "x")), aliases.getFirst());
            assertSame(type(graph, named(graph, "x")), type(graph, aliases.getFirst()));
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            final String bad = Files.readString(Path.of("specifications/cpp/03/tests/7.1.3-4/t_7_1_3_4_001.fail.cpp"));
            final var invalid = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("conflict.cpp", bad)));
            final var reports = DiagnosticCollector.findings(invalid);
            assertEquals(1, reports.size());
            assertEquals("type.conflictingTypedef", reports.getFirst().diagnostic().code());
            assertEquals(List.of(repeated(invalid, "I").getLast()), reports.getFirst().anchors());
            assertEquals(2, reports.getFirst().diagnostic().fragment().orElseThrow().begin().line());
            assertEquals(0, DirectiveLifecycleChecks.value(invalid, "main").value());
        }
    }

    private static List<Declarator> repeated(final Graph graph, final String name) {
        return graph.treeNodes().stream().filter(Declarator.class::isInstance).map(Declarator.class::cast)
            .filter(d -> d.name().equals(name)).sorted(Comparator.comparingInt(d ->
                graph.property(d, Properties.TOKEN_ORDINAL).orElseThrow())).toList();
    }
    private static Declarator named(final Graph graph, final String name) {
        return repeated(graph, name).getFirst();
    }
    private static Declarator item(final Node node) {
        return ((Declaration) node).declarators().getFirst();
    }
    private static Identifier baseName(final Graph graph, final Declarator item) {
        return ((Declaration) graph.parent(item).orElseThrow()).typeIdentifier().orElseThrow();
    }
    private static ComputedType type(final Graph graph, final Node node) {
        final var types = DirectiveLifecycleChecks.targets(graph, node, Relation.HAS_TYPE);
        assertEquals(1, types.size());
        return assertInstanceOf(ComputedType.class, types.getFirst());
    }
    private static void assertNoType(final Graph graph, final Node node) {
        assertTrue(DirectiveLifecycleChecks.targets(graph, node, Relation.HAS_TYPE).isEmpty());
    }
    private static void refers(final Graph graph, final Node use, final Node target) {
        assertEquals(target == null ? List.of() : List.of(target), DirectiveLifecycleChecks.targets(graph, use, Relation.REFERS_TO));
    }
}
