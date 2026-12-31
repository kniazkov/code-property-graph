/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;
import static com.kniazkov.cpg.parser.cpp.CppParameterAdjustmentTest.*;

import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.analysis.DiagnosticCodes;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.*;
import com.kniazkov.cpg.tree.*;
import com.kniazkov.cpg.tree.cpp.Sizeof;
import com.kniazkov.cpg.tree.cpp.AmbiguousSizeof;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CppIncompleteClassSizeofTest {
    private static final Path FIXTURES = Path.of("src/test/resources/fixtures/cpp/03/declarators");

    @Test
    void exactGoatDistinguishesActualUsesBeforeAndAfterDefinition() throws Exception {
        final String source = Files.readString(FIXTURES.resolve("incomplete-class-sizeof.cpp"));
        assertEquals("struct S; extern S s; int a = sizeof(S); int b = sizeof(s); struct S { int n; }; int c = sizeof(S); int d = sizeof(S*);\n", source);
        for (final var model : List.of(CppTargetDataModel.ILP32, CppTargetDataModel.LP64)) {
            try (var parser = new Parser(Language.CPP03)) {
                for (final var graph : variants(parser.parse(new StringSource("goat.cpp", source), TranslationUnitOptions.DEFAULT.withCppDataModel(model)))) {
                    final var sizes = sizes(graph);
                    assertEquals(4, sizes.size());
                    assertUnknown(graph, sizes.get(0));
                    assertUnknown(graph, sizes.get(1));
                    assertSizeTypeOnly(graph, sizes.get(2), model);
                    assertEquals(sizeKind(model), type(graph, sizes.get(3)).kind());
                    assertEquals(BigInteger.valueOf(model.pointerBits() / model.charBits()),
                        graph.property(sizes.get(3), Properties.UNSIGNED_CONSTANT_VALUE).orElseThrow());
                    final var errors = DiagnosticCollector.collect(graph);
                    assertEquals(2, errors.size(), errors.toString());
                    for (final var d : errors) {
                        assertEquals(DiagnosticCodes.INVALID_SIZEOF, d.code());
                        assertEquals(List.of("INCOMPLETE_CLASS"), d.parameters());
                        assertEquals(Diagnostic.Phase.SEMANTIC, d.phase());
                        assertEquals(Diagnostic.Severity.ERROR, d.severity());
                    }
                    assertEquals(List.of("S", "(s)"), errors.stream().map(d -> text(source, d)).toList());
                    assertEquals(List.of(source.indexOf("sizeof(S)") + 7, source.indexOf("sizeof(s)") + 6),
                        errors.stream().map(d -> d.fragment().orElseThrow().begin().offset()).toList());
                    for (final var size : sizes) assertUnevaluated(graph, size);
                }
            }
        }
    }

    @Test
    void groupedVariablesAliasesCvAndKnownBoundArraysHaveOnlySizeTypeAfterCompletion() throws Exception {
        final String source = Files.readString(FIXTURES.resolve("incomplete-class-sizeof-positive.cpp"));
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                final var sizes = sizes(graph);
                assertEquals(7, sizes.size());
                assertEquals(BigInteger.valueOf(8), graph.property(sizes.getFirst(), Properties.UNSIGNED_CONSTANT_VALUE).orElseThrow());
                for (final var size : sizes.subList(1, sizes.size())) {
                    assertSizeTypeOnly(graph, size, CppTargetDataModel.LP64);
                    assertUnevaluated(graph, size);
                }
            }
        }
        final String mixed = "struct S; extern S s; extern const S a[2][3]; typedef S Alias; typedef S Matrix[2][3]; "
            + "int before(){sizeof(s); sizeof(a); sizeof(Alias); sizeof(Matrix); sizeof(const S[2][3]); return 0;} "
            + "struct S {}; int after(){sizeof(s); sizeof(a); sizeof(Alias); sizeof(Matrix); sizeof(const S[2][3]); return 0;}";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(mixed))) {
                final var sizes = sizes(graph);
                assertEquals(10, sizes.size());
                for (int i = 0; i < 5; ++i) assertUnknown(graph, sizes.get(i));
                for (int i = 5; i < 10; ++i) assertSizeTypeOnly(graph, sizes.get(i), CppTargetDataModel.LP64);
                assertEquals(List.of("(s)", "(a)", "Alias", "Matrix", "const S[2][3]"),
                    DiagnosticCollector.collect(graph).stream().map(d -> text(mixed, d)).toList());
                assertTrue(DiagnosticCollector.collect(graph).stream().allMatch(d -> d.parameters().equals(List.of("INCOMPLETE_CLASS"))));
            }
        }
    }

    @Test
    void unknownBoundsVoidPointerAndUnresolvedOperandKeepTheirPriorContracts() throws Exception {
        final String source = "struct S; extern S a[]; int f(){sizeof(a); sizeof(S[]); sizeof(void); sizeof(S*); sizeof(Missing); return 0;} "
            + "union S; int g(){sizeof(S); return 1;} struct T {}; T make(); int h(){sizeof(make()); return 2;}";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                final var sizes = sizes(graph);
                final var choices = graph.treeNodes().stream().filter(AmbiguousSizeof.class::isInstance).map(AmbiguousSizeof.class::cast).toList();
                assertEquals(List.of("sizeof(Missing)"), choices.stream().map(n -> text(source, n)).toList());
                assertEquals(8, sizes.size()); // Two independent, uncommitted alternatives of the unknown name.
                assertEquals(BigInteger.valueOf(8), graph.property(sizes.get(3), Properties.UNSIGNED_CONSTANT_VALUE).orElseThrow());
                for (final int i : List.of(0, 1, 2, 4, 5, 6, 7)) assertUnknown(graph, sizes.get(i));
                for (final var alternative : choices.getFirst().alternatives()) {
                    assertUnknown(graph, alternative);
                    assertUnevaluated(graph, alternative);
                }
                assertEquals(List.of("INCOMPLETE_ARRAY", "INCOMPLETE_ARRAY", "VOID"),
                    DiagnosticCollector.collect(graph).stream().filter(d -> d.code().equals(DiagnosticCodes.INVALID_SIZEOF))
                        .map(d -> d.parameters().getFirst()).toList());
                for (final var size : sizes) assertUnevaluated(graph, size);
            }
        }
    }

    @Test
    void profilesSelectedProductsAndDiagnosticOffDoNotInventLayoutOrExecution() throws Exception {
        final String source = "struct S; extern S s; int f(){sizeof(s); sizeof(S*); return 0;} struct S {}; int g(){sizeof(s); sizeof(S); return 0;}";
        final var typed = Set.of(AnalysisResult.HAS_TYPE, AnalysisResult.CALLS, AnalysisResult.DFG, AnalysisResult.CONSTANTS);
        for (final var model : List.of(CppTargetDataModel.ILP32, CppTargetDataModel.LP64, new CppTargetDataModel(8, 16, 32, 64, 32, true))) {
            final boolean supported = model.equals(CppTargetDataModel.LP64) || model.equals(CppTargetDataModel.ILP32);
            for (final var product : AnalysisResult.values()) {
                for (final var level : List.of(DiagnosticLevel.INFO, DiagnosticLevel.OFF)) {
                    try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).analysis(product).diagnosticLevel(level).build())) {
                        for (final var graph : variants(parser.parse(new StringSource("sizeof.cpp", source), TranslationUnitOptions.DEFAULT.withCppDataModel(model)))) {
                            final var sizes = sizes(graph);
                            assertEquals(4, sizes.size());
                            assertUnknown(graph, sizes.getFirst());
                            for (final var size : sizes.subList(2, 4)) {
                                if (supported && typed.contains(product)) assertSizeTypeOnly(graph, size, model);
                                else assertUnknown(graph, size);
                            }
                            final boolean expected = supported && typed.contains(product) && level == DiagnosticLevel.INFO;
                            assertEquals(expected ? 1 : 0, DiagnosticCollector.collect(graph).size(), product.name());
                            if (expected) assertEquals(List.of("INCOMPLETE_CLASS"), DiagnosticCollector.collect(graph).getFirst().parameters());
                            for (final var size : sizes) assertUnevaluated(graph, size);
                        }
                    }
                }
            }
        }
    }

    private static List<Graph> variants(final Graph graph) throws Exception {
        return List.of(graph, CppFunctionTypeTest.roundTrip(graph));
    }

    private static ComputedType.Kind sizeKind(final CppTargetDataModel model) {
        return model.equals(CppTargetDataModel.LP64) ? ComputedType.Kind.UNSIGNED_LONG : ComputedType.Kind.UNSIGNED_INT;
    }

    private static List<Sizeof> sizes(final Graph graph) {
        return graph.treeNodes().stream().filter(Sizeof.class::isInstance).map(Sizeof.class::cast)
            .sorted(Comparator.comparingInt(n -> n.fragment().orElseThrow().begin().offset())).toList();
    }

    private static void assertUnknown(final Graph graph, final Sizeof size) {
        assertTrue(targets(graph, size, Relation.HAS_TYPE).isEmpty(), size.fragment().toString());
        assertTrue(graph.property(size, Properties.UNSIGNED_CONSTANT_VALUE).isEmpty());
        assertTrue(graph.property(size, Properties.CONSTANT_VALUE).isEmpty());
    }

    private static void assertSizeTypeOnly(final Graph graph, final Sizeof size, final CppTargetDataModel model) {
        assertEquals(sizeKind(model), type(graph, size).kind());
        assertTrue(graph.property(size, Properties.UNSIGNED_CONSTANT_VALUE).isEmpty());
        assertTrue(graph.property(size, Properties.CONSTANT_VALUE).isEmpty());
    }

    private static void assertUnevaluated(final Graph graph, final Sizeof size) {
        for (final Node node : graph.treeNodes()) {
            boolean descendant = false;
            for (Node parent = graph.parent(node).orElse(null); parent != null; parent = graph.parent(parent).orElse(null)) {
                if (parent == size) { descendant = true; break; }
            }
            if (!descendant) continue;
            for (final Relation relation : Relation.values()) {
                if (relation.name().startsWith("CFG_") || relation.name().startsWith("DFG_") || relation == Relation.CALLS) {
                    assertTrue(graph.incoming(node, relation).isEmpty(), relation.name());
                    assertTrue(targets(graph, node, relation).isEmpty(), relation.name());
                }
            }
        }
    }
}
