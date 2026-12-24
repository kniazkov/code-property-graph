/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.NodeReplacer;
import com.kniazkov.cpg.analysis.AnalysisResult;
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
import com.kniazkov.cpg.tree.ErrorDeclarator;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.PointerSpecifier;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CppIndependentDeclaratorTypesTest {

    @Test
    void exactIssueFixtureHasThreeIndependentSyntaxShapesAndCanonicalRecursiveTypes() throws Exception {
        final String source = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/declarations/independent-pointer-declarators.cpp"));
        assertEquals("int a, *b, **c;\n", source);
        for (final var cfg : List.of(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build(),
            ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.HAS_TYPE).build(),
            ParserConfiguration.builder(Language.CPP03).build())) {
            try (var parser = new Parser(cfg)) {
                final var original = parser.parse(source);
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var group = CppGlobalDeclarationsTest.global(graph, 0);
                    assertEquals("int", group.typeName());
                    assertEquals("int", group.typeSpelling());
                    assertEquals(List.of("a", "b", "c"), CppGlobalDeclarationsTest.names(group));
                    assertSame(group.initDeclarators(), group.children(Identifiers.DECLARATOR));
                    final var a = group.declarators().get(0);
                    final var b = group.declarators().get(1);
                    final var c = group.declarators().get(2);
                    assertEquals(List.of(0, 1, 2), group.declarators().stream().map(item -> item.pointers().size()).toList());
                    assertEquals(List.of("a", "*b", "**c"), group.declarators().stream()
                        .map(item -> CppMacroArgumentCountStatementTest.text(source, item)).toList());
                    assertEquals(List.of("*", "*"), c.pointers().stream()
                        .map(item -> CppMacroArgumentCountStatementTest.text(source, item)).toList());
                    assertEquals(11, c.pointers().getFirst().fragment().orElseThrow().begin().offset());
                    assertEquals(12, c.pointers().getLast().fragment().orElseThrow().begin().offset());
                    assertNotSame(b.pointers().getFirst(), c.pointers().getFirst());
                    assertNotSame(c.pointers().getFirst(), c.pointers().getLast());
                    assertSame(c, graph.parent(c.pointers().getFirst()).orElseThrow());
                    assertSame(b, graph.parent(b.pointers().getFirst()).orElseThrow());
                    assertTrue(group.declarators().stream().allMatch(item -> item.initializer().isEmpty()));
                    if (cfg.analysisMode() == ParserConfiguration.AnalysisMode.SYNTAX_ONLY) {
                        assertTrue(group.declarators().stream().allMatch(item -> DirectiveLifecycleChecks.targets(graph, item, Relation.HAS_TYPE).isEmpty()));
                    } else {
                        assertChain(graph, a, b, c);
                    }
                    if (cfg.analysisMode() == ParserConfiguration.AnalysisMode.SELECTED) {
                        assertNoFlow(graph);
                    }
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
    }

    @Test
    void localAndParameterTypesReuseSameCanonicalNodesDespitePermutationAndSeparateDeclarations() throws Exception {
        final String source = "int a, *b, **c; int **z, *y, x; int *single; int scalar; "
            + "int f(int pa, int *pb, int **pc){ int **lc, la, *lb; return 0; } "
            + "class C { int field, *ptr, **pptr; };";
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.HAS_TYPE).build())) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var unit = (TranslationUnit) graph.root();
                final var globals = CppGlobalDeclarationsTest.global(graph, 0).declarators();
                assertChain(graph, globals.get(0), globals.get(1), globals.get(2));
                final var permuted = CppGlobalDeclarationsTest.global(graph, 1).declarators();
                assertEquals(List.of("z", "y", "x"), permuted.stream().map(Declarator::name).toList());
                assertEquals(List.of(2, 1, 0), permuted.stream().map(item -> item.pointers().size()).toList());
                assertChain(graph, permuted.get(2), permuted.get(1), permuted.get(0));
                for (int index = 0; index < globals.size(); index++) {
                    assertSame(type(graph, globals.get(index)), type(graph, permuted.get(2 - index)));
                }
                assertSame(type(graph, globals.get(1)), type(graph, CppGlobalDeclarationsTest.global(graph, 2).declarators().getFirst()));
                assertSame(type(graph, globals.get(0)), type(graph, CppGlobalDeclarationsTest.global(graph, 3).declarators().getFirst()));
                final var f = unit.functions().getFirst();
                final var params = f.parameters();
                assertEquals(List.of("int", "int *", "int **"), params.stream().map(item -> item.typeSpelling()).toList());
                assertEquals(List.of("int", "int *", "int * *"), params.stream().map(item -> item.normalizedType()).toList());
                assertChain(graph, params.get(0), params.get(1), params.get(2));
                for (int index = 0; index < params.size(); index++) {
                    assertSame(type(graph, globals.get(index)), type(graph, params.get(index)));
                }
                final var local = assertInstanceOf(Declaration.class, f.body().statements().getFirst()).declarators();
                assertEquals(List.of("lc", "la", "lb"), local.stream().map(Declarator::name).toList());
                assertChain(graph, local.get(1), local.get(2), local.get(0));
                assertSame(type(graph, globals.get(0)), type(graph, local.get(1)));
                assertSame(type(graph, globals.get(1)), type(graph, local.get(2)));
                assertSame(type(graph, globals.get(2)), type(graph, local.get(0)));
                final var fields = assertInstanceOf(Declaration.class, unit.classes().getFirst().members().getFirst()).declarators();
                for (int index = 0; index < fields.size(); index++) {
                    assertSame(type(graph, globals.get(index)), type(graph, fields.get(index)));
                }
                assertNoFlow(graph);
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void storageAndBaseQualifiersDoNotBecomePointerLayerMetadataOrContaminateNeighbors() throws Exception {
        final String source = "extern int a, *b, **c; static const int ca=0, *cb, **cc; "
            + "int *const qualified=0, **unqualified; int *p=b;";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var plain = CppGlobalDeclarationsTest.global(graph, 0);
                assertChain(graph, plain.declarators().get(0), plain.declarators().get(1), plain.declarators().get(2));
                for (final var item : plain.declarators()) {
                    assertEquals("EXTERN", graph.property(item, Properties.STORAGE_CLASS).orElseThrow());
                    assertTrue(graph.property(type(graph, item), Properties.STORAGE_CLASS).isEmpty());
                }
                final var cv = CppGlobalDeclarationsTest.global(graph, 1);
                assertTrue(cv.isConst());
                assertEquals(List.of(0, 1, 2), cv.declarators().stream().map(item -> item.pointers().size()).toList());
                for (final var item : cv.declarators()) {
                    assertEquals("STATIC", graph.property(item, Properties.STORAGE_CLASS).orElseThrow());
                    assertEquals(Boolean.TRUE, graph.property(item, Properties.BASE_CONST).orElseThrow());
                    assertTrue(item.pointers().stream().noneMatch(PointerSpecifier::isConst));
                    ComputedType base = type(graph, item);
                    for (final var ignored : item.pointers()) {
                        assertEquals(CvQualifiers.NONE, base.qualifiers());
                        base = element(graph, base);
                    }
                    assertEquals(CvQualifiers.CONST, base.qualifiers());
                    assertSame(type(graph, plain.declarators().getFirst()),
                        CppFunctionMacroExpansionStatementTest.only(graph, base, Relation.TYPE_UNQUALIFIED));
                }
                final var mixed = CppGlobalDeclarationsTest.global(graph, 2);
                final var qualified = mixed.declarators().getFirst();
                final var unqualified = mixed.declarators().getLast();
                assertTrue(qualified.pointers().getFirst().isConst());
                assertFalse(unqualified.pointers().getFirst().isConst());
                assertFalse(unqualified.pointers().getLast().isConst());
                assertEquals(0, assertInstanceOf(IntegerLiteral.class, qualified.initializer().orElseThrow()).value());
                assertEquals(CvQualifiers.CONST, type(graph, qualified).qualifiers());
                assertSame(type(graph, plain.declarators().get(1)),
                    CppFunctionMacroExpansionStatementTest.only(graph, type(graph, qualified), Relation.TYPE_UNQUALIFIED));
                assertSame(type(graph, plain.declarators().getLast()), type(graph, unqualified));
                final var initialized = CppGlobalDeclarationsTest.global(graph, 3).declarators().getFirst();
                final var initializer = assertInstanceOf(Variable.class, initialized.initializer().orElseThrow());
                assertEquals("b", initializer.name());
                assertSame(plain.declarators().get(1), CppFunctionMacroExpansionStatementTest.only(graph, initializer, Relation.REFERS_TO));
                assertSame(type(graph, plain.declarators().get(1)), type(graph, initialized));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void bareIdentifiersUseCanonicalBaseIncludingKnownClassWithoutPointerModification() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse("class C {}; C object; unsigned int n; unsigned long l; char ch; int i=5;");
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var unit = (TranslationUnit) graph.root();
                final var objects = unit.declarations().stream().filter(Declaration.class::isInstance)
                    .map(Declaration.class::cast).map(group -> group.declarators().getFirst()).toList();
                assertTrue(objects.stream().allMatch(item -> item.pointers().isEmpty()));
                assertEquals(List.of(ComputedType.Kind.CLASS, ComputedType.Kind.UNSIGNED_INT, ComputedType.Kind.UNSIGNED_LONG,
                    ComputedType.Kind.CHAR, ComputedType.Kind.INT), objects.stream().map(item -> type(graph, item).kind()).toList());
                assertSame(unit.classes().getFirst(), CppFunctionMacroExpansionStatementTest.only(graph, type(graph, objects.getFirst()), Relation.TYPE_DECLARATION));
                assertEquals(5, assertInstanceOf(IntegerLiteral.class, objects.getLast().initializer().orElseThrow()).value());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void malformedPointerSlotDoesNotAffectOtherTypesOrStructuralReplacement() throws Exception {
        final String source = "int a, *, **c; int f(){}";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var unit = (TranslationUnit) graph.root();
                final var group = CppGlobalDeclarationsTest.global(graph, 0);
                final var error = assertInstanceOf(ErrorDeclarator.class, group.initDeclarators().get(1));
                assertEquals("expectedToken", error.code());
                assertEquals("*", CppMacroArgumentCountStatementTest.text(source, error));
                final var locus = error.diagnosticFragment().orElseThrow();
                assertEquals(",", source.substring(locus.begin().offset(), locus.end().offset()));
                assertTrue(DirectiveLifecycleChecks.targets(graph, error, Relation.HAS_TYPE).isEmpty());
                final var a = group.declarators().getFirst();
                final var c = group.declarators().getLast();
                assertSame(type(graph, a), element(graph, element(graph, type(graph, c))));
                assertEquals(1, DiagnosticCollector.collect(graph).size());
                final var descriptor = c.type().children().stream().filter(item -> item.tag().equals(Identifiers.POINTER)).findFirst().orElseThrow();
                assertSame(PointerSpecifier.TYPE, descriptor.type());
                assertEquals(c.pointers(), c.children(descriptor.tag()));
                final var builder = c.type().builder();
                assertTrue(builder.setProperty(Properties.NAME, "c"));
                assertTrue(builder.setChildren(Identifiers.POINTER, c.children(descriptor.tag())));
                final var copy = assertInstanceOf(Declarator.class, builder.create());
                assertEquals(2, copy.pointers().size());
                final var replacement = new Declarator(null, "fixed", List.of(new PointerSpecifier(null, false)), null);
                final var changed = assertInstanceOf(TranslationUnit.class, NodeReplacer.replace(unit, Map.of(error, replacement)).orElseThrow());
                final var newGroup = assertInstanceOf(Declaration.class, changed.declarations().getFirst());
                assertEquals(List.of("a", "fixed", "c"), CppGlobalDeclarationsTest.names(newGroup));
                assertSame(a, newGroup.declarators().getFirst());
                assertSame(c, newGroup.declarators().getLast());
                assertSame(unit.functions().getFirst(), changed.functions().getFirst());
            }
        }
    }

    static void assertChain(final Graph graph, final Node a, final Node b, final Node c) {
        final var t = type(graph, a);
        final var pointer = type(graph, b);
        final var nested = type(graph, c);
        assertEquals(ComputedType.Kind.INT, t.kind());
        assertEquals(ComputedType.Kind.POINTER, pointer.kind());
        assertEquals(ComputedType.Kind.POINTER, nested.kind());
        assertNotSame(t, pointer);
        assertNotSame(pointer, nested);
        assertSame(t, element(graph, pointer));
        assertSame(pointer, element(graph, nested));
    }

    private static ComputedType type(final Graph graph, final Node node) {
        return CppGlobalDeclarationsTest.type(graph, node);
    }

    private static ComputedType element(final Graph graph, final ComputedType node) {
        return assertInstanceOf(ComputedType.class, CppFunctionMacroExpansionStatementTest.only(graph, node, Relation.TYPE_ELEMENT));
    }

    private static void assertNoFlow(final Graph graph) {
        assertTrue(graph.nodes().stream().flatMap(node -> graph.edges(node).stream()).noneMatch(edge ->
            edge.relation().name().startsWith("DFG_") || edge.relation().name().startsWith("FLOW_")
                || edge.relation().name().startsWith("CFG_") || edge.relation() == Relation.HAS_ENTRY
                || edge.relation() == Relation.HAS_EXIT || edge.relation() == Relation.CALLS));
    }
}
