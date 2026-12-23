/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.CppTargetModels;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.parser.TranslationUnitOptions;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Position;
import com.kniazkov.cpg.tree.Project;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class CppTargetDataModelTest {

    private static final Path FIXTURES = Path.of("src/test/resources/fixtures/cpp/03/contracts");
    private static final CppTargetDataModel UNSIGNED_CHAR =
        new CppTargetDataModel(8, 16, 32, 64, 64, false);
    private static final TranslationUnitOptions ILP32 =
        TranslationUnitOptions.DEFAULT.withCppDataModel(CppTargetDataModel.ILP32);
    private static final TranslationUnitOptions LP64 =
        TranslationUnitOptions.DEFAULT.withCppDataModel(CppTargetDataModel.LP64);

    @Test
    void validatesWidthsAndKeepsAllOtherUnitOptionsWhenCopying() {
        assertSame(CppTargetDataModel.LP64, TranslationUnitOptions.DEFAULT.cppDataModel());
        assertThrows(IllegalArgumentException.class, () -> new CppTargetDataModel(0, 16, 32, 64, 64, true));
        assertThrows(IllegalArgumentException.class, () -> new CppTargetDataModel(8, 8, 32, 64, 64, true));
        assertThrows(IllegalArgumentException.class, () -> new CppTargetDataModel(8, 32, 16, 64, 64, true));
        assertThrows(IllegalArgumentException.class, () -> new CppTargetDataModel(8, 16, 32, 16, 64, true));
        assertThrows(IllegalArgumentException.class, () -> new CppTargetDataModel(8, 16, 32, 64, 0, true));
        assertThrows(IllegalArgumentException.class, () -> new CppTargetDataModel(8, 16, 32, 64, 31, true));
        assertThrows(IllegalArgumentException.class, () -> new CppTargetDataModel(9, 16, 32, 64, 64, true));
        assertThrows(NullPointerException.class, () -> TranslationUnitOptions.DEFAULT.withCppDataModel(null));
        // A pointer need not have the same width as long; the constructor does not infer ABI identity.
        assertEquals(32, new CppTargetDataModel(8, 16, 32, 32, 64, false).longBits());
        final var instant = Instant.parse("2026-01-02T03:04:05Z");
        final var old = new TranslationUnitOptions(Path.of("root"), List.of(Path.of("include")),
            List.of(TranslationUnitOptions.MacroOperation.define("N=5")), Map.of("/sdk/h", "h"), 10,
            Set.of("optional.h"), instant);
        final var changed = old.withCppDataModel(UNSIGNED_CHAR);
        assertEquals(old.workingDirectory(), changed.workingDirectory());
        assertEquals(old.includeDirectories(), changed.includeDirectories());
        assertEquals(old.macroOperations(), changed.macroOperations());
        assertEquals(old.absoluteIncludes(), changed.absoluteIncludes());
        assertEquals(old.maxIncludeDepth(), changed.maxIncludeDepth());
        assertEquals(old.allowedMissingHeaders(), changed.allowedMissingHeaders());
        assertEquals(instant, changed.translationInstant());
        assertEquals(UNSIGNED_CHAR, changed.withTranslationInstant(instant.plusSeconds(1)).cppDataModel());
        assertTrue(old.cppDataModel().plainCharSigned());
        assertFalse(changed.cppDataModel().plainCharSigned());
    }

    @Test
    void independentRunsAndJsonPreserveTargetAndExistingIntGraph() throws Exception {
        final var input = input();
        final var configuration = ParserConfiguration.builder(Language.CPP03).translationUnit(ILP32)
            .analysis(AnalysisResult.HAS_TYPE).maxWorkers(2).build();
        assertEquals(Set.of(AnalysisResult.HAS_TYPE), configuration.analysisResults(Set.of(AnalysisResult.HAS_TYPE,
            AnalysisResult.CALLS, AnalysisResult.CFG)));
        try (var parser = new Parser(configuration)) {
            final var first = parser.parse(input);
            final String frozen = GraphSerializer.serialize(first);
            final var second = parser.parse(input, LP64);
            assertEquals(frozen, GraphSerializer.serialize(first));
            for (final var graph : List.of(first, roundTrip(first))) {
                check(graph, unit(graph), CppTargetDataModel.ILP32, true);
                assertNoFlow(graph);
            }
            for (final var graph : List.of(second, roundTrip(second))) {
                check(graph, unit(graph), CppTargetDataModel.LP64, true);
                assertTrue(graph.property(unit(graph), Properties.CPP_INT_BITS).isEmpty());
                assertNoFlow(graph);
            }
            final var custom = roundTrip(parser.parse(input, ILP32.withCppDataModel(UNSIGNED_CHAR)));
            check(custom, unit(custom), UNSIGNED_CHAR, true);
            assertFalse(CppTargetModels.forUnit(custom, unit(custom)).plainCharSigned());
        }
        // An old serialized graph has no model keys and must still deserialize with the fixed default.
        final var historical = GraphDeserializer.deserializeOrThrow(Files.readString(FIXTURES.resolve("historical/Twice.full.json")));
        assertEquals(CppTargetDataModel.DEFAULT, CppTargetModels.forUnit(historical, unit(historical)));
        try (var parser = new Parser(Language.CPP03)) {
            final var oldDefault = parser.parse(input);
            check(oldDefault, unit(oldDefault), CppTargetDataModel.LP64, true);
            assertTrue(oldDefault.nodes().stream().flatMap(node -> oldDefault.edges(node).stream())
                .anyMatch(edge -> edge.relation() == Relation.CFG_NEXT));
            assertTrue(oldDefault.nodes().stream().flatMap(node -> oldDefault.edges(node).stream())
                .anyMatch(edge -> edge.relation() == Relation.DFG_READ));
            final var explicitDefault = parser.parse(input, LP64);
            check(explicitDefault, unit(explicitDefault), CppTargetDataModel.LP64, true);
            assertEquals(oldDefault.properties(unit(oldDefault)), explicitDefault.properties(unit(explicitDefault)));
        }
    }

    @Test
    void parallelCallsAndMixedProjectUseTheirOwnUnitOccurrence() throws Exception {
        final var input = input();
        final var configuration = ParserConfiguration.builder(Language.CPP03).maxWorkers(2)
            .analysis(AnalysisResult.HAS_TYPE).build();
        try (var parser = new Parser(configuration); var callers = Executors.newFixedThreadPool(2)) {
            final var start = new CountDownLatch(2);
            final var a = callers.submit(() -> {
                start.countDown();
                assertTrue(start.await(5, TimeUnit.SECONDS));
                return parser.parse(input, ILP32);
            });
            final var b = callers.submit(() -> {
                start.countDown();
                assertTrue(start.await(5, TimeUnit.SECONDS));
                return parser.parse(input, LP64);
            });
            final var first = a.get(15, TimeUnit.SECONDS);
            final var second = b.get(15, TimeUnit.SECONDS);
            check(first, unit(first), CppTargetDataModel.ILP32, true);
            check(second, unit(second), CppTargetDataModel.LP64, true);
            assertThrows(IllegalArgumentException.class, () -> CppTargetModels.forUnit(first, unit(second)));
            assertTrue(CppTargetModels.forNode(first, unit(second)).isEmpty());
            final var graph = parser.parseProjectUnits(List.of(new Parser.ProjectInput(input, ILP32),
                new Parser.ProjectInput(input, LP64)));
            for (final var snapshot : List.of(graph, roundTrip(graph))) {
                final var project = assertInstanceOf(Project.class, snapshot.root());
                assertEquals(2, project.translationUnits().size());
                assertTrue(CppTargetModels.forNode(snapshot, project).isEmpty());
                check(snapshot, project.translationUnits().get(0), CppTargetDataModel.ILP32, true);
                check(snapshot, project.translationUnits().get(1), CppTargetDataModel.LP64, true);
            }
        }
    }

    @Test
    void syntaxOnlyStillKeepsInputMetadataAndFixedPreprocessingArithmetic() throws Exception {
        final var configuration = ParserConfiguration.builder(Language.CPP03).syntaxOnly().build();
        assertTrue(configuration.analysisResults(Set.of(AnalysisResult.HAS_TYPE, AnalysisResult.CFG)).isEmpty());
        try (var parser = new Parser(configuration)) {
            final var graph = parser.parse(input(), ILP32);
            check(graph, unit(graph), CppTargetDataModel.ILP32, false);
            final var restored = roundTrip(graph);
            check(restored, unit(restored), CppTargetDataModel.ILP32, false);
            final var conditional = new StringSource("Conditional.cpp", """
                #if (0xffffffffUL + 1) == 0x100000000UL
                int branch() { return 1; }
                #else
                int branch() { return 0; }
                #endif
                """);
            for (final var options : List.of(ILP32, LP64)) {
                final var selected = roundTrip(parser.parse(conditional, options));
                assertEquals(options.cppDataModel(), CppTargetModels.forUnit(selected, unit(selected)));
                assertEquals(1, assertInstanceOf(IntegerLiteral.class, returned(unit(selected))).value());
                assertTrue(DiagnosticCollector.collect(selected).isEmpty());
            }
        }
    }

    @Test
    void retainsRecoverableDiagnosticAndRejectsPartialProfileMetadata() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(new StringSource("Recovery.cpp", Files.readString(FIXTURES.resolve("Recovery.cpp"))), ILP32);
            for (final var snapshot : List.of(graph, roundTrip(graph))) {
                final var unit = unit(snapshot);
                assertEquals(CppTargetDataModel.ILP32, CppTargetModels.forUnit(snapshot, unit));
                final var reports = DiagnosticCollector.collect(snapshot);
                assertEquals(1, reports.size());
                assertEquals("missingExpression", reports.getFirst().code());
                final var range = reports.getFirst().fragment().orElseThrow();
                assertEquals(new Position(1, 37, 36), range.begin());
                assertEquals(range.begin(), range.end());
                assertEquals("tail", unit.functions().getLast().name());
                final var tail = assertInstanceOf(Return.class, unit.functions().getLast().body().statements().getLast());
                assertEquals(7, assertInstanceOf(IntegerLiteral.class, tail.expression().orElseThrow()).value());
            }
        }
        final var empty = new TranslationUnit(null, List.of());
        final var incomplete = Graph.builder().setRoot(empty).addProperty(empty, Properties.CPP_INT_BITS, 32).create();
        assertThrows(IllegalArgumentException.class, () -> CppTargetModels.forUnit(incomplete, empty));
        final var restored = roundTrip(incomplete);
        assertThrows(IllegalArgumentException.class, () -> CppTargetModels.forUnit(restored, unit(restored)));
    }

    private static StringSource input() throws Exception {
        return new StringSource("TargetModel.cpp", Files.readString(FIXTURES.resolve("TargetModel.cpp")));
    }

    private static Graph roundTrip(final Graph graph) throws Exception {
        return GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph));
    }

    private static TranslationUnit unit(final Graph graph) {
        return assertInstanceOf(TranslationUnit.class, graph.root());
    }

    private static Node returned(final TranslationUnit unit) {
        return assertInstanceOf(Return.class, unit.functions().getFirst().body().statements().getLast())
            .expression().orElseThrow();
    }

    private static void check(final Graph graph, final TranslationUnit unit, final CppTargetDataModel expected,
                              final boolean analyzed) {
        final var model = CppTargetModels.forUnit(graph, unit);
        assertEquals(expected, model);
        assertEquals(32, model.intBits());
        assertEquals(expected.longBits(), model.longBits());
        assertEquals(expected.pointerBits(), model.pointerBits());
        assertEquals(expected.plainCharSigned(), model.plainCharSigned());
        final var f = unit.functions().getFirst();
        assertEquals("f", f.name());
        assertEquals("int", f.returnTypeName());
        final var parameter = f.parameters().getFirst();
        assertEquals("int", parameter.typeName());
        assertEquals("x", parameter.name().orElseThrow());
        final var variable = assertInstanceOf(Variable.class, returned(unit));
        assertEquals("x", variable.name());
        assertEquals(new Position(1, 23, 22), variable.fragment().orElseThrow().begin());
        assertEquals(new Position(1, 24, 23), variable.fragment().orElseThrow().end());
        assertEquals("TargetModel.cpp", variable.fragment().orElseThrow().source().name());
        assertEquals(expected, CppTargetModels.forNode(graph, variable).orElseThrow());
        assertSame(f.body().statements().getLast(), graph.parent(variable).orElseThrow());
        if (analyzed) {
            assertSame(parameter, target(graph, variable, Relation.REFERS_TO));
            final var type = assertInstanceOf(ComputedType.class, target(graph, variable, Relation.HAS_TYPE));
            assertEquals(ComputedType.Kind.INT, type.kind());
            assertSame(type, target(graph, parameter, Relation.HAS_TYPE));
            assertTrue(CppTargetModels.forNode(graph, type).isEmpty());
        } else {
            assertTrue(graph.edges(variable).isEmpty());
        }
    }

    private static void assertNoFlow(final Graph graph) {
        assertTrue(graph.nodes().stream().flatMap(node -> graph.edges(node).stream())
            .noneMatch(edge -> edge.relation().name().startsWith("CFG_") || edge.relation().name().startsWith("DFG_")));
    }

    private static Node target(final Graph graph, final Node node, final Relation relation) {
        final var matches = graph.edges(node).stream().filter(edge -> edge.relation() == relation).toList();
        assertEquals(1, matches.size());
        return matches.getFirst().node();
    }
}
