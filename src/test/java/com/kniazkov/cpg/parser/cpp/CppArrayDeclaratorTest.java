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
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.ArraySpecifier;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.CvQualifiers;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppArrayDeclaratorTest {
    @Test
    void exactFixtureSeparatesWrittenBoundFromCanonicalArrayIdentity() throws Exception {
        final String source = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/declarators/array-suffix.cpp"));
        assertEquals("int a[3]; extern int b[]; int c[1+2];\n", source);
        for (final var configuration : List.of(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build(),
            ParserConfiguration.builder(Language.CPP03).build())) {
            try (var parser = new Parser(configuration)) {
                final var original = parser.parse(source);
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var items = declarations(graph);
                    for (int index = 0; index < items.size(); index++) {
                        final var specifier = assertInstanceOf(ArraySpecifier.class, items.get(index).modifiers().getLast());
                        assertEquals(List.of("[3]", "[]", "[1+2]").get(index), text(source, specifier));
                        assertSame(items.get(index), graph.parent(specifier).orElseThrow());
                    }
                    assertTrue(((ArraySpecifier) items.get(1).modifiers().getLast()).bound().isEmpty());
                    assertInstanceOf(Addition.class, ((ArraySpecifier) items.get(2).modifiers().getLast()).bound().orElseThrow());
                    if (configuration.analysisMode() == ParserConfiguration.AnalysisMode.SYNTAX_ONLY) {
                        items.forEach(item -> assertTrue(DirectiveLifecycleChecks.targets(graph, item, Relation.HAS_TYPE).isEmpty()));
                    } else {
                        final var a = type(graph, items.get(0));
                        final var b = type(graph, items.get(1));
                        assertArray(a, 3);
                        assertArray(b, null);
                        assertSame(a, type(graph, items.get(2)));
                        assertNotSame(a, b);
                        assertSame(element(graph, a), element(graph, b));
                        assertEquals(ComputedType.Kind.INT, element(graph, a).kind());
                    }
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
    }

    @Test
    void recursiveArrayPointerReferenceAndCvTypesUseActualOperatorOrder() throws Exception {
        final String source = "int *a[2]; int (*p)[2]; int m[2][3]; int v[2]; int (&r)[2]=v; extern const int c[2]; extern int *const q[2]; extern int d[][3];";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var items = declarations(graph);
                final var a = type(graph, items.get(0));
                final var p = type(graph, items.get(1));
                final var m = type(graph, items.get(2));
                final var v = type(graph, items.get(3));
                final var r = type(graph, items.get(4));
                final var c = type(graph, items.get(5));
                final var q = type(graph, items.get(6));
                final var d = type(graph, items.get(7));
                assertArray(a, 2);
                assertEquals(ComputedType.Kind.POINTER, element(graph, a).kind());
                assertEquals(ComputedType.Kind.POINTER, p.kind());
                assertArray(element(graph, p), 2);
                assertSame(v, element(graph, p));
                assertArray(m, 2);
                assertArray(element(graph, m), 3);
                assertEquals(ComputedType.Kind.REFERENCE, r.kind());
                assertSame(v, element(graph, r));
                assertArray(c, 2);
                assertEquals(CvQualifiers.CONST, element(graph, c).qualifiers());
                assertArray(q, 2);
                assertEquals(CvQualifiers.CONST, element(graph, q).qualifiers());
                assertArray(d, null);
                assertSame(element(graph, m), element(graph, d));
                assertEquals("(*p)", text(source, items.get(1).group().orElseThrow()));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void knownBadBoundsAreNotIncompleteAndUnknownProofIsNotInvented() throws Exception {
        final String source = "int n; int a[0]; int b[-1]; int c[2147483647+1]; int d[n]; int e[1.0]; int f[18446744073709551616UL]; int tail;";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var items = declarations(graph);
                for (int index = 1; index <= 6; index++) {
                    assertTrue(DirectiveLifecycleChecks.targets(graph, items.get(index), Relation.HAS_TYPE).isEmpty());
                    assertTrue(((ArraySpecifier) items.get(index).modifiers().getLast()).bound().isPresent());
                }
                final var diagnostics = DiagnosticCollector.collect(graph);
                assertEquals(5, diagnostics.size());
                assertEquals(List.of("0", "-1", "2147483647+1", "1.0", "18446744073709551616UL"),
                    diagnostics.stream().map(item -> text(source, item)).toList());
                assertEquals(List.of("ZERO", "NEGATIVE", "OVERFLOW", "NON_INTEGRAL"),
                    diagnostics.subList(0, 4).stream().map(item -> item.parameters().getFirst()).toList());
                assertEquals("tail", items.getLast().name());
                assertEquals(ComputedType.Kind.INT, type(graph, items.getLast()).kind());
            }
        }
    }

    @Test
    void incompleteDefinitionAndImpossibleElementsRemainDistinct() throws Exception {
        final String source = "void a[3]; int &b[3]; extern int c[2][]; extern int d[]; int lonely[]; int (*p)[]; extern int earlier[3]; int earlier[]; typedef int T[];";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var items = declarations(graph);
                for (int index = 0; index < 3; index++) {
                    assertTrue(DirectiveLifecycleChecks.targets(graph, items.get(index), Relation.HAS_TYPE).isEmpty());
                }
                final var diagnostics = DiagnosticCollector.collect(graph);
                assertEquals(List.of("type.invalidArrayElement", "type.invalidArrayElement", "type.invalidArrayElement", "type.incompleteArrayDefinition"),
                    diagnostics.stream().map(Diagnostic::code).toList());
                assertArray(type(graph, items.get(3)), null);
                assertArray(type(graph, items.get(4)), null);
                assertArray(element(graph, type(graph, items.get(5))), null);
                assertArray(type(graph, items.get(6)), 3);
                assertArray(type(graph, items.get(7)), null);
                assertArray(type(graph, items.get(8)), null);
            }
        }
    }

    @Test
    void exactTargetArithmeticAndMalformedBoundRecovery() throws Exception {
        final String source = "int a[2147483647L+1L]; int b[4294967295U+1U]; int c[true]; int d['a']; int e[1+2U];";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var model : List.of(CppTargetDataModel.ILP32, CppTargetDataModel.LP64)) {
                final var graph = parser.parse(new com.kniazkov.cpg.tree.StringSource("bounds.cpp", source), com.kniazkov.cpg.parser.TranslationUnitOptions.DEFAULT.withCppDataModel(model));
                final var items = declarations(graph);
                if (model == CppTargetDataModel.LP64) {
                    assertEquals(BigInteger.valueOf(2147483648L), type(graph, items.getFirst()).arrayBound().orElseThrow());
                } else {
                    assertTrue(DirectiveLifecycleChecks.targets(graph, items.getFirst(), Relation.HAS_TYPE).isEmpty());
                }
                assertTrue(DirectiveLifecycleChecks.targets(graph, items.get(1), Relation.HAS_TYPE).isEmpty());
                assertArray(type(graph, items.get(2)), 1);
                assertArray(type(graph, items.get(3)), 97);
                assertTrue(DirectiveLifecycleChecks.targets(graph, items.get(4), Relation.HAS_TYPE).isEmpty());
                assertEquals(model == CppTargetDataModel.LP64 ? List.of("ZERO") : List.of("OVERFLOW", "ZERO"),
                    DiagnosticCollector.collect(graph).stream().map(item -> item.parameters().getFirst()).toList());
            }
            for (final String malformed : List.of("int a[1+]; int tail;", "int a[2; int tail;")) {
                final var graph = parser.parse(malformed);
                final var nodes = ((TranslationUnit) graph.root()).declarations();
                assertEquals("tail", assertInstanceOf(Declaration.class, nodes.getLast()).declarators().getFirst().name());
                assertEquals(1, DiagnosticCollector.collect(graph).size());
            }
        }
    }

    @Test
    void arraysHaveUniqueStructuralParentsAndNoFabricatedScalarReadOrAddress() throws Exception {
        final String source = "int f(){ int a[3]; int j=4; &a; return j; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(source));
            final var function = ((TranslationUnit) graph.root()).functions().getFirst();
            final var statements = function.body().statements();
            final var a = assertInstanceOf(Declaration.class, statements.getFirst()).declarators().getFirst();
            final var j = assertInstanceOf(Declaration.class, statements.get(1)).declarators().getFirst();
            final var address = assertInstanceOf(com.kniazkov.cpg.tree.AddressOf.class,
                assertInstanceOf(com.kniazkov.cpg.tree.ExpressionStatement.class, statements.get(2)).expression().orElseThrow());
            assertEquals(List.of(a), DirectiveLifecycleChecks.targets(graph, address.operand(), Relation.REFERS_TO));
            assertTrue(DirectiveLifecycleChecks.targets(graph, address.operand(), Relation.HAS_TYPE).isEmpty());
            assertTrue(DirectiveLifecycleChecks.targets(graph, address, Relation.HAS_TYPE).isEmpty());
            assertTrue(graph.incoming(address.operand(), Relation.DFG_READ).isEmpty());
            final var read = assertInstanceOf(com.kniazkov.cpg.tree.Return.class, statements.getLast()).expression().orElseThrow();
            assertEquals(java.util.Set.of(j), graph.incoming(read, Relation.DFG_READ));
            final var array = a.arrays().getFirst();
            final var bound = array.bound().orElseThrow();
            assertSame(array, graph.parent(bound).orElseThrow());
            assertSame(a, graph.parent(array).orElseThrow());
            final var replacement = new ArraySpecifier(null, null);
            final var changed = assertInstanceOf(TranslationUnit.class, com.kniazkov.cpg.algorithms.NodeReplacer.replace(
                graph.root(), java.util.Map.of(array, replacement)).orElseThrow());
            final var modified = assertInstanceOf(Declaration.class, changed.functions().getFirst().body().statements().getFirst()).declarators().getFirst();
            assertSame(replacement, modified.arrays().getFirst());
            assertTrue(com.kniazkov.cpg.algorithms.NodeReplacer.replace(graph.root(), java.util.Map.of(array, a)).isEmpty());
            assertFalse(ArraySpecifier.TYPE.builder().setChildren(com.kniazkov.cpg.tree.Identifiers.ARRAY_BOUND_EXPRESSION, List.of(a)));
        }
    }

    @Test
    void sharedSpecifiersAndDigraphSuffixesPreserveIndependentDeclarators() throws Exception {
        final String source = "extern const int *a[2], (*p)[2], plain; extern const int b<:2:>; extern const int cb[];";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(source));
            final var nodes = ((TranslationUnit) graph.root()).declarations();
            final var items = assertInstanceOf(Declaration.class, nodes.getFirst()).declarators();
            assertEquals(List.of("a", "p", "plain"), items.stream().map(Declarator::name).toList());
            assertArray(type(graph, items.getFirst()), 2);
            assertEquals(ComputedType.Kind.POINTER, element(graph, type(graph, items.getFirst())).kind());
            assertEquals(ComputedType.Kind.POINTER, type(graph, items.get(1)).kind());
            final var b = assertInstanceOf(Declaration.class, nodes.get(1)).declarators().getFirst();
            assertSame(type(graph, b), element(graph, type(graph, items.get(1))));
            assertSame(type(graph, items.getLast()), element(graph, type(graph, b)));
            assertEquals(CvQualifiers.CONST, type(graph, items.getLast()).qualifiers());
            assertEquals("<:2:>", text(source, b.arrays().getFirst()));
            final var cb = assertInstanceOf(Declaration.class, nodes.getLast()).declarators().getFirst();
            assertArray(type(graph, cb), null);
            assertSame(type(graph, items.getLast()), element(graph, type(graph, cb)));
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        }
    }

    @Test
    void dimensionPrecedesOwnDeclarationAndDoesNotBindToItself() throws Exception {
        for (final String source : List.of("int n; void f(){ int n[n]; }",
            "#define SIZE n\nint n; void f(){ int n[SIZE]; }",
            "void f(){ int n[n]; }")) {
            try (var parser = new Parser(Language.CPP03)) {
                final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(source));
                final var unit = (TranslationUnit) graph.root();
                final var inner = assertInstanceOf(Declaration.class, unit.functions().getFirst().body().statements().getFirst())
                    .declarators().getFirst();
                final var bound = inner.arrays().getFirst().bound().orElseThrow();
                final var outer = unit.declarations().stream().filter(Declaration.class::isInstance)
                    .map(Declaration.class::cast).map(item -> item.declarators().getFirst()).toList();
                assertEquals(outer, DirectiveLifecycleChecks.targets(graph, bound, Relation.REFERS_TO));
                assertTrue(DirectiveLifecycleChecks.targets(graph, inner, Relation.HAS_TYPE).isEmpty());
            }
        }
    }

    private static List<Declarator> declarations(final Graph graph) {
        return ((TranslationUnit) graph.root()).declarations().stream()
            .map(node -> assertInstanceOf(Declaration.class, node).declarators().getFirst()).toList();
    }
    private static ComputedType type(final Graph graph, final Node node) { return CppCvQualifierTest.type(graph, node); }
    private static ComputedType element(final Graph graph, final ComputedType type) { return CppCvQualifierTest.element(graph, type); }
    private static String text(final String source, final Node node) { return CppMacroArgumentCountStatementTest.text(source, node); }
    private static void assertArray(final ComputedType type, final Integer bound) {
        assertEquals(ComputedType.Kind.ARRAY, type.kind());
        assertEquals(CvQualifiers.NONE, type.qualifiers());
        assertEquals(bound == null ? null : BigInteger.valueOf(bound), type.arrayBound().orElse(null));
    }
}
