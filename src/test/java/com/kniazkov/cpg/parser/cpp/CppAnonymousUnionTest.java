/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;
import static com.kniazkov.cpg.parser.cpp.CppParameterAdjustmentTest.*;
import static com.kniazkov.cpg.parser.cpp.CppFunctionPointerObjectTest.*;

import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.algorithms.TreeCloner;
import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.analysis.DiagnosticCodes;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.*;
import com.kniazkov.cpg.tree.*;
import com.kniazkov.cpg.tree.cpp.AccessLabel;
import com.kniazkov.cpg.tree.cpp.CppAnonymousUnion;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppAnonymousUnionTest {
    private static final Path FIXTURES = Path.of("src/test/resources/fixtures/cpp/03/declarations");

    @Test
    void exactGoatPreservesStaticAnonymousUnionAndRejectsExternWithoutLosingTail() throws Exception {
        final String source = Files.readString(FIXTURES.resolve("static-anonymous-union.cpp"));
        assertEquals("static union { int x; }; extern union { int y; }; int tail;\n", source);
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                final var unit = assertInstanceOf(TranslationUnit.class, graph.root());
                assertEquals(3, unit.declarations().size());
                final var union = assertInstanceOf(CppAnonymousUnion.class, unit.declarations().getFirst());
                assertEquals("static union { int x; };", text(source, union));
                assertEquals(CppClass.Key.UNION, union.key());
                assertEquals(StorageClass.STATIC, union.storageClass());
                assertEquals(AccessLabel.Visibility.PUBLIC, union.defaultVisibility());
                assertEquals("union", union.property(Properties.CLASS_KEY).orElseThrow());
                assertEquals("STATIC", union.property(Properties.STORAGE_CLASS).orElseThrow());
                assertTrue(union.property(Properties.NAME).isEmpty());
                assertTrue(unit.classes().isEmpty());
                assertTrue(targets(graph, union, Relation.HAS_TYPE).isEmpty());
                assertTrue(targets(graph, union, Relation.TYPE_DECLARATION).isEmpty());
                assertTrue(graph.incoming(union, Relation.TYPE_DECLARATION).isEmpty());
                final var member = assertInstanceOf(Declaration.class, union.members().getFirst());
                final var x = member.declarators().getFirst();
                assertEquals("int x;", text(source, member));
                assertEquals("x", text(source, x));
                assertTrue(graph.property(x, Properties.STORAGE_CLASS).isEmpty());
                final var isolated = graph.scope(union).orElseThrow();
                final var global = graph.scope(unit).orElseThrow();
                assertNotSame(global, isolated);
                assertEquals(List.of(global), targets(graph, isolated, Relation.PARENT_SCOPE));
                assertEquals(List.of(x), targets(graph, isolated, Relation.DECLARES));
                assertEquals(List.of(object(graph, "tail")), targets(graph, global, Relation.DECLARES));
                assertEquals(ComputedType.Kind.INT, type(graph, x).kind());
                final var error = assertInstanceOf(ErrorDeclaration.class, unit.declarations().get(1));
                assertEquals("extern union { int y; };", text(source, error));
                final var diagnostics = DiagnosticCollector.collect(graph);
                assertEquals(1, diagnostics.size());
                assertEquals(DiagnosticCodes.INVALID_DECLARATION_SPECIFIERS, diagnostics.getFirst().code());
                assertEquals(List.of("extern", "anonymousUnionRequiresStatic"), diagnostics.getFirst().parameters());
                assertEquals("extern", text(source, diagnostics.getFirst()));
                assertEquals(source.indexOf("extern"), diagnostics.getFirst().fragment().orElseThrow().begin().offset());
                assertEquals(ComputedType.Kind.INT, type(graph, object(graph, "tail")).kind());
            }
        }
    }

    @Test
    void allOtherStandaloneGlobalStorageFormsAreRejectedAtTheirWrittenKeyword() throws Exception {
        for (final String prefix : List.of("extern", "typedef", "auto", "register", "mutable", "")) {
            final String source = (prefix.isEmpty() ? "" : prefix + " ") + "union { int x; }; int tail;";
            try (var parser = new Parser(Language.CPP03)) {
                for (final var graph : variants(parser.parse(source))) {
                    final var unit = assertInstanceOf(TranslationUnit.class, graph.root());
                    assertEquals(2, unit.declarations().size());
                    assertInstanceOf(ErrorDeclaration.class, unit.declarations().getFirst());
                    assertTrue(graph.treeNodes().stream().noneMatch(CppAnonymousUnion.class::isInstance));
                    final var diagnostic = DiagnosticCollector.collect(graph);
                    assertEquals(1, diagnostic.size());
                    assertEquals(DiagnosticCodes.INVALID_DECLARATION_SPECIFIERS, diagnostic.getFirst().code());
                    assertEquals(prefix.isEmpty() ? "union" : prefix, text(source, diagnostic.getFirst()));
                    assertEquals(0, diagnostic.getFirst().fragment().orElseThrow().begin().offset());
                    assertEquals(ComputedType.Kind.INT, type(graph, object(graph, "tail")).kind());
                }
            }
        }
    }

    @Test
    void publicFieldsDoNotInjectBindingsAndLocalDeclarationsRemainValid() throws Exception {
        final String source = Files.readString(FIXTURES.resolve("static-anonymous-union-positive.cpp"));
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                final var unit = assertInstanceOf(TranslationUnit.class, graph.root());
                final var union = assertInstanceOf(CppAnonymousUnion.class, unit.declarations().get(1));
                assertEquals(List.of("int x;", "public:", "char y;"), union.members().stream().map(n -> text(source, n)).toList());
                assertEquals(AccessLabel.Visibility.PUBLIC, assertInstanceOf(AccessLabel.class, union.members().get(1)).visibility());
                final var global = graph.scope(unit).orElseThrow();
                assertFalse(targets(graph, global, Relation.DECLARES).stream().anyMatch(n ->
                    n.property(Properties.NAME).filter(name -> name.equals("x") || name.equals("y")).isPresent()));
                final var xs = graph.treeNodes().stream().filter(Variable.class::isInstance).map(Variable.class::cast)
                    .filter(v -> v.name().equals("x")).sorted(java.util.Comparator.comparingInt(v -> v.fragment().orElseThrow().begin().offset())).toList();
                assertEquals(3, xs.size());
                assertEquals(1, targets(graph, xs.getFirst(), Relation.REFERS_TO).size());
                assertTrue(targets(graph, xs.get(1), Relation.REFERS_TO).isEmpty());
                assertTrue(targets(graph, xs.get(1), Relation.HAS_TYPE).isEmpty());
                assertEquals(1, targets(graph, xs.getLast(), Relation.REFERS_TO).size());
                assertNotSame(targets(graph, xs.getFirst(), Relation.REFERS_TO).getFirst(), targets(graph, xs.getLast(), Relation.REFERS_TO).getFirst());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void aWrittenUnionMemberPreventsGuessingEarlierConflictingOuterName() throws Exception {
        // Deliberately conflicting global declarations: this is a conservative
        // lookup control, not a claim that the whole C++ program is well-formed.
        final String source = "int x; int before(){return x;} static union { int x; }; int after(){return x;} int tail;";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                final var xs = graph.treeNodes().stream().filter(Variable.class::isInstance).map(Variable.class::cast)
                    .filter(v -> v.name().equals("x")).sorted(java.util.Comparator.comparingInt(v -> v.fragment().orElseThrow().begin().offset())).toList();
                assertEquals(2, xs.size());
                assertEquals(1, targets(graph, xs.getFirst(), Relation.REFERS_TO).size());
                assertTrue(targets(graph, xs.getLast(), Relation.REFERS_TO).isEmpty());
                assertTrue(targets(graph, xs.getLast(), Relation.HAS_TYPE).isEmpty());
            }
        }
    }

    @Test
    void tentativeTypeAndNamedCallDoNotResolveThroughAConflictingOpaqueMember() throws Exception {
        // Conflicting input is a negative proof witness only: do not commit
        // a type-name interpretation or a call target from the earlier name.
        final String source = "typedef int T; int f(); int before(){T x;return f();} "
            + "static union {int T;int f;}; int after(){T y;return f();} int tail;";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                final var x = object(graph, "x");
                assertEquals(ComputedType.Kind.INT, type(graph, x).kind());
                final var ys = graph.treeNodes().stream().filter(Declarator.class::isInstance).map(Declarator.class::cast)
                    .filter(d -> d.name().equals("y")).toList();
                assertEquals(1, ys.size());
                assertTrue(targets(graph, ys.getFirst(), Relation.HAS_TYPE).isEmpty());
                final var calls = graph.treeNodes().stream().filter(NamedCall.class::isInstance).map(NamedCall.class::cast)
                    .filter(c -> c.name().equals("f")).sorted(java.util.Comparator.comparingInt(c -> c.fragment().orElseThrow().begin().offset())).toList();
                assertEquals(2, calls.size());
                assertEquals(1, targets(graph, calls.getFirst(), Relation.CALLS).size());
                assertTrue(targets(graph, calls.getLast(), Relation.CALLS).isEmpty());
                assertEquals(ComputedType.Kind.INT, type(graph, object(graph, "tail")).kind());
            }
        }
    }

    @Test
    void syntaxCloneAndSelectedProductsRetainNoInventedNameOrOuterBinding() throws Exception {
        final String source = "static union { int x; }; int f(){return x;}";
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build())) {
            final var graph = parser.parse(source);
            final var clone = Graph.builder().setRoot(TreeCloner.clone(graph.root())).create();
            assertEquals(GraphSerializer.serialize(graph), GraphSerializer.serialize(clone));
            for (final var variant : List.of(graph, clone, CppFunctionTypeTest.roundTrip(graph))) {
                final var union = assertInstanceOf(CppAnonymousUnion.class, ((TranslationUnit) variant.root()).declarations().getFirst());
                assertEquals(StorageClass.STATIC, union.storageClass());
                assertTrue(union.property(Properties.NAME).isEmpty());
                assertEquals("static union { int x; };", text(source, union));
            }
        }
        for (final AnalysisResult result : List.of(AnalysisResult.REFERS_TO, AnalysisResult.HAS_TYPE, AnalysisResult.CALLS, AnalysisResult.DFG)) {
            try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).analysis(result).build())) {
                for (final var graph : variants(parser.parse(source))) {
                    final var variable = graph.treeNodes().stream().filter(Variable.class::isInstance).findFirst().orElseThrow();
                    assertTrue(targets(graph, variable, Relation.REFERS_TO).isEmpty());
                    assertTrue(targets(graph, variable, Relation.HAS_TYPE).isEmpty());
                    assertTrue(graph.edges(variable).stream().noneMatch(edge -> edge.relation().isDataFlow()));
                }
            }
        }
    }

    @Test
    void descriptorRejectsInventedNamesAndFalseStorageOrKey() {
        final var builder = CppAnonymousUnion.TYPE.builder();
        assertFalse(builder.setProperty(Properties.NAME, "synthetic"));
        assertFalse(builder.setProperty(Properties.CLASS_KEY, "class"));
        assertFalse(builder.setProperty(Properties.STORAGE_CLASS, "EXTERN"));
        assertFalse(builder.valid());
        assertTrue(builder.setProperty(Properties.CLASS_KEY, "union"));
        assertFalse(builder.valid());
        assertTrue(builder.setProperty(Properties.STORAGE_CLASS, "STATIC"));
        assertTrue(builder.valid());
        assertInstanceOf(CppAnonymousUnion.class, builder.create());
    }

    private static List<Graph> variants(final Graph graph) throws Exception {
        return List.of(graph, CppFunctionTypeTest.roundTrip(graph));
    }
}
