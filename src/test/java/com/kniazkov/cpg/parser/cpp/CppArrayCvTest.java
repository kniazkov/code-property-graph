/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.CvQualifiers;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppArrayCvTest {
    @Test
    void exactFixtureAppliesConstToElementAndPublishesCanonicalUnqualifiedArray() throws Exception {
        final String source = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/declarators/array-cv.cpp"));
        assertEquals("extern const int a[2];\n", source);
        for (final var configuration : List.of(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build(),
            ParserConfiguration.builder(Language.CPP03).build())) {
            try (var parser = new Parser(configuration)) {
                final var original = parser.parse(source);
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var declaration = assertInstanceOf(Declaration.class, ((TranslationUnit) graph.root()).declarations().getFirst());
                    final var a = declaration.declarators().getFirst();
                    assertTrue(declaration.isConst());
                    assertEquals("a[2]", text(source, a));
                    assertEquals("[2]", text(source, a.arrays().getFirst()));
                    assertSame(a, graph.parent(a.arrays().getFirst()).orElseThrow());
                    if (configuration.analysisMode() == ParserConfiguration.AnalysisMode.SYNTAX_ONLY) {
                        assertTrue(DirectiveLifecycleChecks.targets(graph, a, Relation.HAS_TYPE).isEmpty());
                    } else {
                        final var array = type(graph, a);
                        assertArray(array, 2);
                        assertEquals(CvQualifiers.CONST, graph.effectiveCvQualifiers(array).orElseThrow());
                        final var element = element(graph, array);
                        assertEquals(ComputedType.Kind.INT, element.kind());
                        assertEquals(CvQualifiers.CONST, element.qualifiers());
                        final var unqualified = unqualified(graph, array);
                        assertArray(unqualified, 2);
                        assertEquals(CvQualifiers.NONE, graph.effectiveCvQualifiers(unqualified).orElseThrow());
                        assertSame(unqualified(graph, element), element(graph, unqualified));
                        assertTrue(DirectiveLifecycleChecks.targets(graph, unqualified, Relation.TYPE_UNQUALIFIED).isEmpty());
                    }
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
    }

    @Test
    void allFourEffectiveSetsShareTheSameUnqualifiedArrayAndFollowSetInclusion() throws Exception {
        final String source = "extern int a[2]; extern const int b[2]; extern volatile int c[2]; "
            + "extern const volatile int d[2]; extern volatile const int e[2];";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var types = types(graph);
                assertEquals(5, types.size());
                assertSame(types.get(3), types.get(4)); // qualifier word order has no type effect
                final var sets = List.of(CvQualifiers.NONE, CvQualifiers.CONST, CvQualifiers.VOLATILE, CvQualifiers.CONST_VOLATILE);
                for (int index = 0; index < sets.size(); index++) {
                    final var array = types.get(index);
                    assertArray(array, 2);
                    assertEquals(sets.get(index), graph.effectiveCvQualifiers(array).orElseThrow());
                    assertEquals(sets.get(index), element(graph, array).qualifiers());
                    if (index == 0) {
                        assertTrue(DirectiveLifecycleChecks.targets(graph, array, Relation.TYPE_UNQUALIFIED).isEmpty());
                    } else {
                        assertNotSame(types.getFirst(), array);
                        assertSame(types.getFirst(), unqualified(graph, array));
                    }
                }
                for (int i = 0; i < sets.size(); i++) {
                    for (int j = 0; j < sets.size(); j++) {
                        // The set ordering is independent of declaration order and pointer representation.
                        final var left = graph.effectiveCvQualifiers(types.get(i)).orElseThrow();
                        final var right = graph.effectiveCvQualifiers(types.get(j)).orElseThrow();
                        assertEquals((i & j) == j, left.includes(right));
                    }
                }
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void multidimensionalAndUnknownBoundsRetainEveryDimensionWhenUnqualified() throws Exception {
        final String source = "extern const int a[][3]; extern int b[][3]; extern volatile int c[2][3]; extern int d[2][3];";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var types = types(graph);
                final var a = types.get(0);
                final var b = types.get(1);
                final var c = types.get(2);
                final var d = types.get(3);
                assertArray(a, null);
                assertArray(b, null);
                assertArray(c, 2);
                assertArray(d, 2);
                assertSame(b, unqualified(graph, a));
                assertSame(d, unqualified(graph, c));
                for (final var array : types) {
                    assertArray(element(graph, array), 3);
                    assertEquals(ComputedType.Kind.INT, element(graph, element(graph, array)).kind());
                }
                assertSame(element(graph, b), unqualified(graph, element(graph, a)));
                assertSame(element(graph, d), unqualified(graph, element(graph, c)));
                assertEquals(CvQualifiers.CONST, graph.effectiveCvQualifiers(a).orElseThrow());
                assertEquals(CvQualifiers.CONST, graph.effectiveCvQualifiers(element(graph, a)).orElseThrow());
                assertEquals(CvQualifiers.VOLATILE, graph.effectiveCvQualifiers(c).orElseThrow());
                assertEquals(CvQualifiers.NONE, graph.effectiveCvQualifiers(b).orElseThrow());
                assertEquals(CvQualifiers.NONE, graph.effectiveCvQualifiers(d).orElseThrow());
                assertSame(element(graph, b), element(graph, d));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void cvNeverLeaksAcrossPointerPointeeOrArrayLayers() throws Exception {
        final String source = "extern const int *a[2]; extern int *const b[2]; extern int *c[2]; "
            + "extern const int d[2]; extern int e[2]; extern const int (*p)[2]; extern int (*const q)[2]; extern int (*r)[2];";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var types = types(graph);
                final var a = types.get(0);
                final var b = types.get(1);
                final var c = types.get(2);
                final var d = types.get(3);
                final var e = types.get(4);
                final var p = types.get(5);
                final var q = types.get(6);
                final var r = types.get(7);
                assertArray(a, 2);
                assertArray(b, 2);
                assertArray(c, 2);
                assertEquals(CvQualifiers.NONE, graph.effectiveCvQualifiers(a).orElseThrow());
                assertEquals(CvQualifiers.CONST, graph.effectiveCvQualifiers(b).orElseThrow());
                assertEquals(CvQualifiers.NONE, graph.effectiveCvQualifiers(c).orElseThrow());
                assertEquals(CvQualifiers.CONST, element(graph, element(graph, a)).qualifiers());
                assertEquals(CvQualifiers.NONE, element(graph, element(graph, b)).qualifiers());
                assertTrue(DirectiveLifecycleChecks.targets(graph, a, Relation.TYPE_UNQUALIFIED).isEmpty());
                assertSame(c, unqualified(graph, b));
                assertSame(element(graph, c), unqualified(graph, element(graph, b)));
                assertEquals(CvQualifiers.NONE, graph.effectiveCvQualifiers(p).orElseThrow());
                assertEquals(CvQualifiers.CONST, graph.effectiveCvQualifiers(q).orElseThrow());
                assertSame(d, element(graph, p));
                assertSame(e, element(graph, q));
                assertSame(r, unqualified(graph, q));
                assertSame(e, unqualified(graph, d));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void malformedOrDetachedArrayElementChainIsNotEffectiveQualificationEvidence() {
        final var array = new ComputedType(ComputedType.Kind.ARRAY, CvQualifiers.NONE, BigInteger.TWO);
        final var inner = new ComputedType(ComputedType.Kind.ARRAY, CvQualifiers.NONE, BigInteger.ONE);
        final var constant = new ComputedType(ComputedType.Kind.INT, CvQualifiers.CONST);
        final var volatileType = new ComputedType(ComputedType.Kind.INT, CvQualifiers.VOLATILE);
        assertTrue(Graph.builder().setRoot(array).create().effectiveCvQualifiers(array).isEmpty());
        assertTrue(Graph.builder().setRoot(array).addEdge(array, inner, Relation.TYPE_ELEMENT)
            .addEdge(inner, array, Relation.TYPE_ELEMENT).create().effectiveCvQualifiers(array).isEmpty());
        assertTrue(Graph.builder().setRoot(array).addEdge(array, constant, Relation.TYPE_ELEMENT)
            .addEdge(array, volatileType, Relation.TYPE_ELEMENT).create().effectiveCvQualifiers(array).isEmpty());
        final var graph = Graph.builder().setRoot(array).addEdge(array, inner, Relation.TYPE_ELEMENT)
            .addEdge(inner, constant, Relation.TYPE_ELEMENT).create();
        assertEquals(CvQualifiers.CONST, graph.effectiveCvQualifiers(array).orElseThrow());
        assertTrue(graph.effectiveCvQualifiers(volatileType).isEmpty());
    }

    @Test
    void longArrayChainAndInvalidQualifiedVoidElementRemainBounded() throws Exception {
        final int dimensions = 128;
        final String suffix = "[2]".repeat(dimensions);
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse("extern const int a" + suffix + "; extern int b" + suffix
                + "; const void bad[2]; int tail;");
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var declarations = ((TranslationUnit) graph.root()).declarations().stream()
                    .map(node -> assertInstanceOf(Declaration.class, node).declarators().getFirst()).toList();
                ComputedType qualified = type(graph, declarations.get(0));
                ComputedType bare = type(graph, declarations.get(1));
                assertEquals(CvQualifiers.CONST, graph.effectiveCvQualifiers(qualified).orElseThrow());
                for (int index = 0; index < dimensions; index++) {
                    assertArray(qualified, 2);
                    assertArray(bare, 2);
                    assertSame(bare, unqualified(graph, qualified));
                    qualified = element(graph, qualified);
                    bare = element(graph, bare);
                }
                assertEquals(ComputedType.Kind.INT, qualified.kind());
                assertSame(bare, unqualified(graph, qualified));
                assertTrue(DirectiveLifecycleChecks.targets(graph, declarations.get(2), Relation.HAS_TYPE).isEmpty());
                assertEquals("tail", declarations.getLast().name());
                assertEquals(List.of("type.invalidArrayElement"),
                    DiagnosticCollector.collect(graph).stream().map(com.kniazkov.cpg.tree.Diagnostic::code).toList());
            }
        }
    }

    private static List<ComputedType> types(final Graph graph) {
        return ((TranslationUnit) graph.root()).declarations().stream()
            .map(node -> assertInstanceOf(Declaration.class, node).declarators().getFirst()).map(node -> type(graph, node)).toList();
    }
    private static ComputedType type(final Graph graph, final Node node) { return CppCvQualifierTest.type(graph, node); }
    private static ComputedType element(final Graph graph, final ComputedType type) { return CppCvQualifierTest.element(graph, type); }
    private static ComputedType unqualified(final Graph graph, final ComputedType type) { return CppCvQualifierTest.unqualified(graph, type); }
    private static String text(final String source, final Node node) { return CppMacroArgumentCountStatementTest.text(source, node); }
    private static void assertArray(final ComputedType type, final Integer bound) {
        assertEquals(ComputedType.Kind.ARRAY, type.kind());
        assertEquals(CvQualifiers.NONE, type.qualifiers());
        assertEquals(bound == null ? null : BigInteger.valueOf(bound), type.arrayBound().orElse(null));
    }
}
