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
import com.kniazkov.cpg.analysis.DiagnosticCodes;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.DeclarationKind;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.*;
import com.kniazkov.cpg.tree.*;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CppIncompleteClassObjectTest {
    private static final Path FIXTURES = Path.of("src/test/resources/fixtures/cpp/03/declarations");

    @Test
    void exactGoatDiagnosesOnlyBadAndPreservesCanonicalIdentity() throws Exception {
        final String source = Files.readString(FIXTURES.resolve("incomplete-class-object.cpp"));
        assertEquals("struct S; S *p; S bad; struct S { int n; }; S ok;\n", source);
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                final var classes = ((TranslationUnit) graph.root()).classes();
                final var forward = classes.getFirst();
                final var definition = classes.getLast();
                final var canonical = type(graph, forward);
                assertSame(canonical, type(graph, definition));
                assertSame(forward, target(graph, canonical, Relation.TYPE_DECLARATION));
                final var p = object(graph, "p");
                final var bad = object(graph, "bad");
                final var ok = object(graph, "ok");
                assertSame(canonical, element(graph, type(graph, p)));
                assertSame(canonical, type(graph, bad));
                assertSame(canonical, type(graph, ok));
                assertEquals(DeclarationKind.DEFINITION, graph.declarationKind(bad).orElseThrow());
                assertReference(graph, p, forward);
                assertReference(graph, bad, forward);
                assertReference(graph, ok, definition);
                assertOnlyIncomplete(graph, source, List.of("bad"), List.of("S"));
                assertEquals(Map.of(Properties.TYPE_KIND, "CLASS"), canonical.properties());
            }
        }
    }

    @Test
    void declarationsAliasesReferencesCvMultipleDeclaratorsAndInitializedExtern() throws Exception {
        final String good = Files.readString(FIXTURES.resolve("incomplete-class-object-positive.cpp"));
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(good))) {
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                final var classes = ((TranslationUnit) graph.root()).classes();
                final var s = type(graph, classes.getFirst());
                assertSame(s, type(graph, classes.getLast()));
                assertSame(s, type(graph, object(graph, "declaration")));
                assertSame(s, type(graph, object(graph, "Alias")));
                assertSame(s, element(graph, type(graph, object(graph, "p"))));
                assertSame(s, element(graph, type(graph, object(graph, "ref"))));
                assertSame(s, element(graph, type(graph, object(graph, "r"))));
                assertSame(s, type(graph, object(graph, "ok")));
                assertSame(s, target(graph, type(graph, object(graph, "value")), Relation.TYPE_UNQUALIFIED));
                assertEquals(DeclarationKind.DECLARATION_ONLY, graph.declarationKind(object(graph, "declaration")).orElseThrow());
                assertEquals(DeclarationKind.TYPE_ALIAS, graph.declarationKind(object(graph, "Alias")).orElseThrow());
            }
        }
        final String bad = "struct S; typedef S Alias; Alias* p, mixed; const Alias cv; "
            + "extern S declaration; extern S initialized = *p; void f(){S block; int tail;} struct S {}; Alias ok;";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(bad))) {
                final var classes = ((TranslationUnit) graph.root()).classes();
                final var s = type(graph, classes.getFirst());
                assertSame(s, type(graph, classes.getLast()));
                assertSame(s, element(graph, type(graph, object(graph, "p"))));
                for (final String name : List.of("mixed", "initialized", "block", "ok", "declaration")) {
                    assertSame(s, type(graph, object(graph, name)));
                }
                assertSame(s, target(graph, type(graph, object(graph, "cv")), Relation.TYPE_UNQUALIFIED));
                assertEquals(DeclarationKind.DEFINITION, graph.declarationKind(object(graph, "initialized")).orElseThrow());
                assertEquals(ComputedType.Kind.INT, type(graph, object(graph, "tail")).kind());
                assertOnlyIncomplete(graph, bad, List.of("mixed", "cv", "initialized", "block"), List.of("S", "S", "S", "S"));
            }
        }
    }

    @Test
    void separateTranslationUnitsAndLocalShadowDoNotUseForeignCompletion() throws Exception {
        final String first = "struct S; S bad; void f(){typedef int S; S local;}";
        final String second = "struct S {}; S ok;";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parseProject(List.of(new StringSource("a.cpp", first), new StringSource("b.cpp", second))))) {
                final var units = ((Project) graph.root()).translationUnits();
                final var s = type(graph, units.getFirst().classes().getFirst());
                final var other = type(graph, units.getLast().classes().getFirst());
                assertNotSame(s, other);
                assertSame(s, type(graph, object(graph, "bad")));
                assertSame(other, type(graph, object(graph, "ok")));
                assertEquals(ComputedType.Kind.INT, type(graph, object(graph, "local")).kind());
                final var error = DiagnosticCollector.collect(graph).getFirst();
                assertEquals(1, DiagnosticCollector.collect(graph).size());
                assertEquals(DiagnosticCodes.INCOMPLETE_OBJECT_DEFINITION, error.code());
                assertEquals("a.cpp", error.fragment().orElseThrow().source().name());
                assertEquals("bad", text(first, error));
            }
        }
    }

    @Test
    void includeAndMacroUseTheActualPreprocessedPrefixNotOffsets() throws Exception {
        final String source = "#include \"forward.hpp\"\nS bad;\n#include \"body.hpp\"\nS ok;\n"
            + "#define FORWARD struct M;\nFORWARD\nM macroBad;\n#define BODY struct M {};\nBODY\nM macroOk;\n";
        final var config = ParserConfiguration.builder(Language.CPP03)
            .sourceProvider(SourceProvider.inMemory(Map.of("forward.hpp", "struct S;\n", "body.hpp", "struct S {};\n")))
            .translationUnit(new TranslationUnitOptions(Path.of(""), List.of(Path.of("")), List.of())).build();
        try (var parser = new Parser(config)) {
            for (final var graph : variants(parser.parse(new StringSource("main.cpp", source)))) {
                final var classes = ((TranslationUnit) graph.root()).classes();
                assertEquals(List.of("S", "S", "M", "M"), classes.stream().map(CppClass::name).toList());
                assertSame(type(graph, classes.getFirst()), type(graph, object(graph, "bad")));
                assertSame(type(graph, classes.getFirst()), type(graph, object(graph, "ok")));
                assertSame(type(graph, classes.get(2)), type(graph, object(graph, "macroBad")));
                assertSame(type(graph, classes.get(2)), type(graph, object(graph, "macroOk")));
                assertOnlyIncomplete(graph, source, List.of("bad", "macroBad"), List.of("S", "M"));
            }
        }
    }

    @Test
    void macroGeneratedNameKeepsItsRealInvocationAndCompatibleForwardPrefix() throws Exception {
        final String source = "#define OBJECT bad\nstruct S; class S; S OBJECT; struct S {}; S ok;";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                final var classes = ((TranslationUnit) graph.root()).classes();
                assertEquals(3, classes.size());
                assertSame(type(graph, classes.getFirst()), type(graph, object(graph, "bad")));
                assertSame(type(graph, classes.getFirst()), type(graph, object(graph, "ok")));
                final var error = DiagnosticCollector.collect(graph).getFirst();
                assertEquals(1, DiagnosticCollector.collect(graph).size());
                assertEquals(DiagnosticCodes.INCOMPLETE_OBJECT_DEFINITION, error.code());
                assertEquals(List.of("bad", "S"), error.parameters());
                assertEquals("OBJECT", text(source, error));
                assertEquals(source.lastIndexOf("OBJECT"), error.fragment().orElseThrow().begin().offset());
            }
        }
    }

    @Test
    void taintedOrUnknownPrefixesDoNotProveAnIncompleteObject() throws Exception {
        final String source = "struct S; S first; union S; S conflict; "
            + "struct T {}; class T {}; T duplicate; struct Broken : Base {}; Broken unknown; int tail;";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                final var incomplete = DiagnosticCollector.collect(graph).stream()
                    .filter(d -> DiagnosticCodes.INCOMPLETE_OBJECT_DEFINITION.equals(d.code())).toList();
                assertEquals(1, incomplete.size());
                assertEquals("first", text(source, incomplete.getFirst()));
                assertEquals(List.of("first", "S"), incomplete.getFirst().parameters());
                assertTrue(targets(graph, object(graph, "conflict"), Relation.HAS_TYPE).isEmpty());
                assertTrue(targets(graph, object(graph, "duplicate"), Relation.HAS_TYPE).isEmpty());
                assertTrue(targets(graph, object(graph, "unknown"), Relation.HAS_TYPE).isEmpty());
                assertEquals(ComputedType.Kind.INT, type(graph, object(graph, "tail")).kind());
            }
        }
    }

    @Test
    void independentProductsAndDiagnosticOffKeepExactTypingBoundary() throws Exception {
        final String source = "struct S; S bad; struct S {}; S ok;";
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build())) {
            final var graph = parser.parse(source);
            assertEquals(GraphSerializer.serialize(graph), GraphSerializer.serialize(Graph.builder().setRoot(TreeCloner.clone(graph.root())).create()));
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        }
        final var typed = java.util.Set.of(AnalysisResult.HAS_TYPE, AnalysisResult.CALLS, AnalysisResult.DFG,
            AnalysisResult.DECLARATION_ENTITIES, AnalysisResult.DEFAULT_ARGUMENTS);
        for (final AnalysisResult product : AnalysisResult.values()) {
            for (final DiagnosticLevel diagnosticLevel : List.of(DiagnosticLevel.INFO, DiagnosticLevel.OFF)) {
                try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).analysis(product).diagnosticLevel(diagnosticLevel).build())) {
                    for (final var graph : variants(parser.parse(source))) {
                        final var errors = DiagnosticCollector.collect(graph);
                        final boolean expected = typed.contains(product) && diagnosticLevel == DiagnosticLevel.INFO;
                        if (expected) assertOnlyIncomplete(graph, source, List.of("bad"), List.of("S"));
                        else assertTrue(errors.isEmpty(), product.name());
                        assertEquals(typed.contains(product), !targets(graph, object(graph, "bad"), Relation.HAS_TYPE).isEmpty(), product.name());
                        if (typed.contains(product)) assertSame(type(graph, object(graph, "bad")), type(graph, object(graph, "ok")));
                    }
                }
            }
        }
    }

    private static void assertOnlyIncomplete(final Graph graph, final String source, final List<String> names, final List<String> classes) {
        final var errors = DiagnosticCollector.collect(graph);
        assertEquals(names.size(), errors.size(), errors.toString());
        for (int i = 0; i < names.size(); i++) {
            final var error = errors.get(i);
            assertEquals(DiagnosticCodes.INCOMPLETE_OBJECT_DEFINITION, error.code());
            assertEquals(Diagnostic.Phase.SEMANTIC, error.phase());
            assertEquals(List.of(names.get(i), classes.get(i)), error.parameters());
            assertEquals(names.get(i), text(source, error));
            assertEquals(source.indexOf(names.get(i)), error.fragment().orElseThrow().begin().offset());
        }
    }

    private static void assertReference(final Graph graph, final Declarator object, final CppClass target) {
        final var group = assertInstanceOf(Declaration.class, graph.parent(object).orElseThrow());
        assertEquals(List.of(target), targets(graph, group.typeIdentifier().orElseThrow(), Relation.REFERS_TO));
    }

    private static List<Graph> variants(final Graph graph) throws Exception {
        return List.of(graph, CppFunctionTypeTest.roundTrip(graph));
    }
}
