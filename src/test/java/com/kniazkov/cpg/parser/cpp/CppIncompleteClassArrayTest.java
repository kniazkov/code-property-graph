/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;
import static com.kniazkov.cpg.parser.cpp.CppParameterAdjustmentTest.*;
import static com.kniazkov.cpg.parser.cpp.CppFunctionPointerObjectTest.*;

import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.analysis.DiagnosticCodes;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.DeclarationKind;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.*;
import com.kniazkov.cpg.tree.*;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CppIncompleteClassArrayTest {
    private static final Path FIXTURES = Path.of("src/test/resources/fixtures/cpp/03/declarations");

    @Test
    void exactGoatRetainsArrayAndClassIdentityAndDiagnosesOnlyDefinition() throws Exception {
        final String source = Files.readString(FIXTURES.resolve("incomplete-class-array.cpp"));
        assertEquals("struct S; extern S data[2]; S bad[2]; typedef S Array[2]; struct S { int n; }; S ok[2];\n", source);
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                final var classes = ((TranslationUnit) graph.root()).classes();
                final var s = type(graph, classes.getFirst());
                assertSame(s, type(graph, classes.getLast()));
                assertSame(classes.getFirst(), target(graph, s, Relation.TYPE_DECLARATION));
                final var array = type(graph, object(graph, "data"));
                assertEquals(ComputedType.Kind.ARRAY, array.kind());
                assertEquals(BigInteger.TWO, array.arrayBound().orElseThrow());
                assertSame(s, element(graph, array));
                for (final String name : List.of("bad", "Array", "ok")) assertSame(array, type(graph, object(graph, name)));
                assertEquals(DeclarationKind.DECLARATION_ONLY, graph.declarationKind(object(graph, "data")).orElseThrow());
                assertEquals(DeclarationKind.TYPE_ALIAS, graph.declarationKind(object(graph, "Array")).orElseThrow());
                assertEquals(List.of(classes.getFirst()), targets(graph, group(graph, "bad").typeIdentifier().orElseThrow(), Relation.REFERS_TO));
                assertEquals(List.of(classes.getLast()), targets(graph, group(graph, "ok").typeIdentifier().orElseThrow(), Relation.REFERS_TO));
                assertTrue(array.isObjectType());
                assertTrue(s.isObjectType()); // even at a forward declaration
                assertDiagnostic(source, DiagnosticCollector.collect(graph).getFirst(), DiagnosticCodes.INCOMPLETE_OBJECT_DEFINITION, "bad", "S");
                assertEquals(1, DiagnosticCollector.collect(graph).size());
            }
        }
    }

    @Test
    void allKnownDimensionsAliasAndCvRetainIdentityAtTheActualUse() throws Exception {
        final String source = "struct S; typedef S Matrix[2][3]; Matrix before; const Matrix cvBad; "
            + "S direct[2][3]; S* pointers[2]; Matrix* p; extern Matrix& ref; extern Matrix declaration; "
            + "struct S {}; Matrix after; const Matrix cvAfter; int tail;";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                final var classes = ((TranslationUnit) graph.root()).classes();
                final var canonical = type(graph, classes.getFirst());
                final var matrix = type(graph, object(graph, "Matrix"));
                assertSame(matrix, type(graph, object(graph, "before")));
                assertSame(matrix, type(graph, object(graph, "direct")));
                assertSame(matrix, type(graph, object(graph, "after")));
                assertSame(matrix, type(graph, object(graph, "declaration")));
                assertSame(matrix, element(graph, type(graph, object(graph, "p"))));
                assertSame(matrix, element(graph, type(graph, object(graph, "ref"))));
                assertEquals(BigInteger.TWO, matrix.arrayBound().orElseThrow());
                assertEquals(BigInteger.valueOf(3), element(graph, matrix).arrayBound().orElseThrow());
                assertSame(canonical, element(graph, element(graph, matrix)));
                final var cv = type(graph, object(graph, "cvBad"));
                assertSame(cv, type(graph, object(graph, "cvAfter")));
                assertSame(matrix, target(graph, cv, Relation.TYPE_UNQUALIFIED));
                final var cvLeaf = element(graph, element(graph, cv));
                assertEquals(CvQualifiers.CONST, cvLeaf.qualifiers());
                assertSame(canonical, target(graph, cvLeaf, Relation.TYPE_UNQUALIFIED));
                final var ptrArray = type(graph, object(graph, "pointers"));
                assertSame(canonical, element(graph, element(graph, ptrArray)));
                final var errors = DiagnosticCollector.collect(graph);
                assertEquals(3, errors.size());
                final var names = List.of("before", "cvBad", "direct");
                for (int i = 0; i < names.size(); i++) assertDiagnostic(source, errors.get(i), DiagnosticCodes.INCOMPLETE_OBJECT_DEFINITION, names.get(i), "S");
                assertEquals(ComputedType.Kind.INT, type(graph, object(graph, "tail")).kind());
            }
        }
    }

    @Test
    void actualVoidObjectsAreNotTypedefsFunctionsOrPointers() throws Exception {
        final String source = "typedef void V; void bad; extern void ext; V alias; const V cv; V* p; void f(void) {} int tail;";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                final var v = type(graph, object(graph, "V"));
                assertEquals(ComputedType.Kind.VOID, v.kind());
                assertFalse(v.isObjectType());
                for (final String name : List.of("bad", "ext", "alias")) assertSame(v, type(graph, object(graph, name)));
                final var cv = type(graph, object(graph, "cv"));
                assertFalse(cv.isObjectType());
                assertSame(v, target(graph, cv, Relation.TYPE_UNQUALIFIED));
                assertSame(v, element(graph, type(graph, object(graph, "p"))));
                assertTrue(type(graph, object(graph, "p")).isObjectType());
                final var f = function(graph, "f");
                assertSame(v, type(graph, f));
                final var signature = target(graph, f, Relation.HAS_FUNCTION_TYPE);
                assertFalse(assertInstanceOf(ComputedType.class, signature).isObjectType());
                assertTrue(f.parameters().isEmpty());
                final var errors = DiagnosticCollector.collect(graph);
                final var names = List.of("bad", "ext", "alias", "cv");
                assertEquals(names.size(), errors.size());
                for (int i = 0; i < names.size(); i++) assertDiagnostic(source, errors.get(i), DiagnosticCodes.INVALID_OBJECT_TYPE, names.get(i), "VOID");
                assertEquals(ComputedType.Kind.INT, type(graph, object(graph, "tail")).kind());
            }
        }
    }

    @Test
    void omittedBoundAndExistingIllegalArrayElementRulesNeverReceiveDuplicateErrors() throws Exception {
        final String source = "struct S; S omitted[]; extern S declared[]; typedef S A[]; A alias; "
            + "void illegal[2]; struct S {}; int tail;";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                final var errors = DiagnosticCollector.collect(graph);
                assertEquals(List.of(DiagnosticCodes.INCOMPLETE_ARRAY_DEFINITION, DiagnosticCodes.INCOMPLETE_ARRAY_DEFINITION,
                    DiagnosticCodes.INVALID_ARRAY_ELEMENT), errors.stream().map(Diagnostic::code).toList());
                assertEquals(List.of("omitted"), errors.getFirst().parameters());
                assertEquals(List.of("alias"), errors.get(1).parameters());
                assertEquals(source.indexOf("alias"), errors.get(1).fragment().orElseThrow().begin().offset());
                assertEquals(source.indexOf("alias") + "alias".length(), errors.get(1).fragment().orElseThrow().end().offset());
                assertEquals(List.of(errors.get(1)), targets(graph, object(graph, "alias"), Relation.HAS_DIAGNOSTIC));
                assertSame(type(graph, object(graph, "A")), type(graph, object(graph, "alias")));
                assertTrue(type(graph, object(graph, "omitted")).arrayBound().isEmpty());
                assertTrue(type(graph, object(graph, "declared")).arrayBound().isEmpty());
                assertTrue(type(graph, object(graph, "alias")).arrayBound().isEmpty());
                assertTrue(targets(graph, object(graph, "illegal"), Relation.HAS_TYPE).isEmpty());
                assertEquals(ComputedType.Kind.INT, type(graph, object(graph, "tail")).kind());
            }
        }
    }

    @Test
    void independentUnitsUnknownAndConflictNeverUseForeignCompletion() throws Exception {
        final String first = "struct S; S bad[2]; union S; S conflict[2]; Unknown unknown[2]; int tail;";
        final String second = "struct S {}; S ok[2];";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parseProject(List.of(new StringSource("a.cpp", first), new StringSource("b.cpp", second))))) {
                final var units = ((Project) graph.root()).translationUnits();
                assertSame(type(graph, units.getFirst().classes().getFirst()), element(graph, type(graph, object(graph, "bad"))));
                assertSame(type(graph, units.getLast().classes().getFirst()), element(graph, type(graph, object(graph, "ok"))));
                assertNotSame(type(graph, object(graph, "bad")), type(graph, object(graph, "ok")));
                assertTrue(targets(graph, object(graph, "conflict"), Relation.HAS_TYPE).isEmpty());
                assertTrue(targets(graph, object(graph, "unknown"), Relation.HAS_TYPE).isEmpty());
                final var incomplete = DiagnosticCollector.collect(graph).stream().filter(d -> DiagnosticCodes.INCOMPLETE_OBJECT_DEFINITION.equals(d.code())).toList();
                assertEquals(1, incomplete.size());
                assertDiagnostic(first, incomplete.getFirst(), DiagnosticCodes.INCOMPLETE_OBJECT_DEFINITION, "bad", "S");
            }
        }
    }

    @Test
    void derivedObjectCategoryCoversAllModeledKindsWithoutWireMetadata() throws Exception {
        for (final ComputedType.Kind kind : ComputedType.Kind.values()) {
            final var type = kind == ComputedType.Kind.FUNCTION ? ComputedType.function(0) : new ComputedType(kind);
            assertEquals(!Set.of(ComputedType.Kind.VOID, ComputedType.Kind.REFERENCE, ComputedType.Kind.FUNCTION).contains(kind), type.isObjectType(), kind.name());
            assertFalse(type.properties().keySet().stream().anyMatch(key -> key.name().equals("objectType")));
        }
        final String source = Files.readString(FIXTURES.resolve("incomplete-class-array-positive.cpp"));
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                assertTrue(type(graph, object(graph, "ok")).isObjectType());
                assertFalse(type(graph, object(graph, "ref")).isObjectType());
                assertTrue(type(graph, object(graph, "opaque")).isObjectType());
                assertFalse(type(graph, object(graph, "V")).isObjectType());
            }
        }
    }

    @Test
    void selectedProductsAndOffKeepSameTypesAndIndependentProducts() throws Exception {
        final String source = "struct S; S bad[2]; void v; struct S {}; S ok[2];";
        final var typed = Set.of(AnalysisResult.HAS_TYPE, AnalysisResult.CALLS, AnalysisResult.DFG,
            AnalysisResult.DECLARATION_ENTITIES, AnalysisResult.DEFAULT_ARGUMENTS);
        for (final AnalysisResult result : AnalysisResult.values()) {
            for (final DiagnosticLevel level : List.of(DiagnosticLevel.INFO, DiagnosticLevel.OFF)) {
                try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).analysis(result).diagnosticLevel(level).build())) {
                    for (final var graph : variants(parser.parse(source))) {
                        final var errors = DiagnosticCollector.collect(graph);
                        if (typed.contains(result) && level == DiagnosticLevel.INFO) {
                            assertEquals(2, errors.size());
                            assertDiagnostic(source, errors.getFirst(), DiagnosticCodes.INCOMPLETE_OBJECT_DEFINITION, "bad", "S");
                            assertDiagnostic(source, errors.getLast(), DiagnosticCodes.INVALID_OBJECT_TYPE, "v", "VOID");
                        } else assertTrue(errors.isEmpty(), result.name());
                        assertEquals(typed.contains(result), !targets(graph, object(graph, "bad"), Relation.HAS_TYPE).isEmpty());
                        if (typed.contains(result)) {
                            assertSame(type(graph, object(graph, "bad")), type(graph, object(graph, "ok")));
                            assertFalse(type(graph, object(graph, "v")).isObjectType());
                        }
                    }
                }
            }
        }
    }

    private static Declaration group(final Graph graph, final String name) {
        return assertInstanceOf(Declaration.class, graph.parent(object(graph, name)).orElseThrow());
    }

    private static void assertDiagnostic(final String source, final Diagnostic error, final String code, final String name, final String type) {
        assertEquals(code, error.code());
        assertEquals(Diagnostic.Phase.SEMANTIC, error.phase());
        assertEquals(List.of(name, type), error.parameters());
        assertEquals(name, text(source, error));
    }

    private static List<Graph> variants(final Graph graph) throws Exception {
        return List.of(graph, CppFunctionTypeTest.roundTrip(graph));
    }
}
