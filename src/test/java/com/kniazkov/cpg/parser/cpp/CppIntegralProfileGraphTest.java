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
import com.kniazkov.cpg.analysis.CppIntegralType;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.CppTargetModels;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.parser.TranslationUnitOptions;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.ErrorExpression;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Position;
import com.kniazkov.cpg.tree.Project;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CppIntegralProfileGraphTest {

    private static final Path FIXTURES = Path.of("src/test/resources/fixtures/cpp/03/contracts");
    private static final CppTargetDataModel CUSTOM = new CppTargetDataModel(8, 16, 16, 32, 32, false);

    @Test
    void publicParserAndJsonRetainTheTypeAndItsTargetRange() throws Exception {
        final var input = new StringSource("IntegralProfile.cpp", Files.readString(FIXTURES.resolve("IntegralProfile.cpp")));
        final var options = TranslationUnitOptions.DEFAULT.withCppDataModel(CUSTOM);
        final var selected = ParserConfiguration.builder(Language.CPP03).translationUnit(options)
            .analysis(AnalysisResult.HAS_TYPE).build();
        assertEquals(Set.of(AnalysisResult.HAS_TYPE), selected.analysisResults(
            Set.of(AnalysisResult.HAS_TYPE, AnalysisResult.CALLS, AnalysisResult.CFG)));
        try (var oldParser = new Parser(Language.CPP03); var parser = new Parser(selected)) {
            final var historical = oldParser.parse(input);
            final var configured = parser.parse(input);
            final var expected = GraphSerializer.serialize(configured);
            final var other = parser.parse(input, options.withCppDataModel(CppTargetDataModel.ILP32));
            assertEquals(expected, GraphSerializer.serialize(configured));
            for (final var picture : List.of(historical, roundTrip(historical))) {
                check(picture, CppTargetDataModel.DEFAULT, true);
                assertTrue(hasRelation(picture, Relation.CFG_NEXT));
            }
            for (final var picture : List.of(configured, roundTrip(configured))) {
                check(picture, CUSTOM, true);
                assertFalse(hasRelation(picture, Relation.CFG_NEXT));
                assertFalse(hasRelation(picture, Relation.DFG_RETURN));
            }
            check(other, CppTargetDataModel.ILP32, true);
            check(roundTrip(other), CppTargetDataModel.ILP32, true);
        }
        // Historical JSON predates unit metadata, but the old profile is defined by the same default.
        final var historical = GraphDeserializer.deserializeOrThrow(
            Files.readString(FIXTURES.resolve("historical/Macro.full.json")));
        final var literal = returned((TranslationUnit) historical.root());
        assertEquals(16, literal.value());
        assertEquals(32, CppIntegralType.layoutForNode(historical, literal).orElseThrow().bits());
    }

    @Test
    void compatibleTypeIdentityDoesNotEraseTheOwningUnitLayout() throws Exception {
        final var input = new StringSource("IntegralProfile.cpp", Files.readString(FIXTURES.resolve("IntegralProfile.cpp")));
        final var config = ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.HAS_TYPE)
            .maxWorkers(2).build();
        try (var parser = new Parser(config)) {
            final var graph = parser.parseProjectUnits(List.of(
                new Parser.ProjectInput(input, TranslationUnitOptions.DEFAULT.withCppDataModel(CppTargetDataModel.ILP32)),
                new Parser.ProjectInput(input, TranslationUnitOptions.DEFAULT.withCppDataModel(CppTargetDataModel.LP64)),
                new Parser.ProjectInput(input, TranslationUnitOptions.DEFAULT.withCppDataModel(CUSTOM))));
            for (final var snapshot : List.of(graph, roundTrip(graph))) {
                final var units = assertInstanceOf(Project.class, snapshot.root()).translationUnits();
                assertEquals(3, units.size());
                final var literals = units.stream().map(CppIntegralProfileGraphTest::returned).toList();
                final var types = literals.stream().map(value -> onlyType(snapshot, value)).toList();
                // Compatible INT vertices are shared even though the unit's long width differs.
                assertSame(types.get(0), types.get(1));
                assertNotSame(types.get(0), types.get(2));
                for (int i = 0; i < units.size(); ++i) {
                    assertSame(types.get(i), onlyType(snapshot, units.get(i).functions().getFirst()));
                    final var expectedModel = List.of(CppTargetDataModel.ILP32, CppTargetDataModel.LP64, CUSTOM).get(i);
                    assertEquals(expectedModel, CppTargetModels.forNode(snapshot, literals.get(i)).orElseThrow());
                    assertEquals(expectedModel.intBits(),
                        CppIntegralType.layoutForNode(snapshot, literals.get(i)).orElseThrow().bits());
                    assertEquals(expectedModel.longBits(), CppIntegralType.LONG.layout(expectedModel).orElseThrow().bits());
                }
                assertTrue(CppIntegralType.layoutForNode(snapshot, types.getFirst()).isEmpty());
            }
        }
    }

    @Test
    void syntaxOnlyDetachedOrConflictingTypesAreNeverInvented() throws Exception {
        final var input = new StringSource("IntegralProfile.cpp", Files.readString(FIXTURES.resolve("IntegralProfile.cpp")));
        final var options = TranslationUnitOptions.DEFAULT.withCppDataModel(CUSTOM);
        final var config = ParserConfiguration.builder(Language.CPP03).syntaxOnly().build();
        try (var parser = new Parser(config); var analyzed = new Parser(Language.CPP03)) {
            final var graph = parser.parse(input, options);
            for (final var picture : List.of(graph, roundTrip(graph))) {
                check(picture, CUSTOM, false);
            }
            final var typed = analyzed.parse(input, options);
            final var literal = returned((TranslationUnit) typed.root());
            final var type = onlyType(typed, literal);
            assertTrue(CppIntegralType.forNode(typed, type).isEmpty());
            assertTrue(CppIntegralType.forNode(graph, literal).isEmpty());
            final var conflict = typed.edit().addEdge(literal, new ComputedType(ComputedType.Kind.BOOL),
                Relation.HAS_TYPE).create();
            assertTrue(CppIntegralType.forNode(conflict, literal).isEmpty());
            final var restored = roundTrip(conflict);
            assertTrue(CppIntegralType.layoutForNode(restored, returned((TranslationUnit) restored.root())).isEmpty());

            final var unresolved = analyzed.parse(new StringSource("Unknown.cpp", "int f() { return absent; }\n"), options);
            for (final var picture : List.of(unresolved, roundTrip(unresolved))) {
                final var name = picture.treeNodes().stream().filter(Variable.class::isInstance).findFirst().orElseThrow();
                assertTrue(CppIntegralType.forNode(picture, name).isEmpty());
                assertTrue(CppIntegralType.layoutForNode(picture, name).isEmpty());
            }
        }
    }

    @Test
    void recoveryKeepsTheDiagnosticAndTheNextRealNumericResult() throws Exception {
        final var input = new StringSource("Recovery.cpp", Files.readString(FIXTURES.resolve("Recovery.cpp")));
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(input, TranslationUnitOptions.DEFAULT.withCppDataModel(CUSTOM));
            for (final var picture : List.of(graph, roundTrip(graph))) {
                final var diagnostics = DiagnosticCollector.collect(picture);
                assertEquals(1, diagnostics.size());
                final var diagnostic = diagnostics.getFirst();
                assertEquals("missingExpression", diagnostic.code());
                assertEquals(List.of("SEMICOLON"), diagnostic.parameters());
                final var range = diagnostic.fragment().orElseThrow();
                assertEquals(new Position(1, 37, 36), range.begin());
                assertEquals(range.begin(), range.end());
                final var error = picture.treeNodes().stream().filter(ErrorExpression.class::isInstance)
                    .findFirst().orElseThrow();
                assertTrue(CppIntegralType.forNode(picture, error).isEmpty());
                final var unit = assertInstanceOf(TranslationUnit.class, picture.root());
                assertEquals("tail", unit.functions().getLast().name());
                final var tail = assertInstanceOf(Return.class, unit.functions().getLast().body().statements().getLast());
                final var literal = assertInstanceOf(IntegerLiteral.class, tail.expression().orElseThrow());
                assertEquals(7, literal.value());
                assertEquals(16, CppIntegralType.layoutForNode(picture, literal).orElseThrow().bits());
            }
        }
    }

    private static void check(final Graph graph, final CppTargetDataModel model, final boolean typed) {
        final var unit = assertInstanceOf(TranslationUnit.class, graph.root());
        final var literal = returned(unit);
        final var function = unit.functions().getFirst();
        assertEquals("f", function.name());
        assertEquals(12, literal.value());
        assertEquals(model, CppTargetModels.forUnit(graph, unit));
        assertEquals(new Position(1, 18, 17), literal.fragment().orElseThrow().begin());
        assertEquals(new Position(1, 20, 19), literal.fragment().orElseThrow().end());
        assertEquals("IntegralProfile.cpp", literal.fragment().orElseThrow().source().name());
        assertInstanceOf(Return.class, graph.parent(literal).orElseThrow());
        assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        if (typed) {
            assertEquals(ComputedType.Kind.INT, onlyType(graph, literal).kind());
            assertEquals(ComputedType.Kind.INT, onlyType(graph, function).kind());
            final var layout = CppIntegralType.layoutForNode(graph, literal).orElseThrow();
            assertEquals(CppIntegralType.INT, layout.type());
            assertEquals(model.intBits(), layout.bits());
            assertEquals(new BigInteger(model.intBits() == 16 ? "-32768" : "-2147483648"), layout.minimum());
            assertEquals(new BigInteger(model.intBits() == 16 ? "32767" : "2147483647"), layout.maximum());
            assertEquals(layout, CppIntegralType.layoutForNode(graph, function).orElseThrow());
        } else {
            assertTrue(CppIntegralType.forNode(graph, literal).isEmpty());
            assertTrue(CppIntegralType.layoutForNode(graph, function).isEmpty());
            assertTrue(graph.edges(literal).stream().noneMatch(edge -> edge.relation() == Relation.HAS_TYPE));
        }
    }

    private static IntegerLiteral returned(final TranslationUnit unit) {
        final var statement = assertInstanceOf(Return.class, unit.functions().getFirst().body().statements().getLast());
        return assertInstanceOf(IntegerLiteral.class, statement.expression().orElseThrow());
    }

    private static ComputedType onlyType(final Graph graph, final Node node) {
        final var edges = graph.edges(node).stream().filter(edge -> edge.relation() == Relation.HAS_TYPE).toList();
        assertEquals(1, edges.size());
        return assertInstanceOf(ComputedType.class, edges.getFirst().node());
    }

    private static boolean hasRelation(final Graph graph, final Relation relation) {
        return graph.nodes().stream().flatMap(node -> graph.edges(node).stream())
            .anyMatch(edge -> edge.relation() == relation);
    }

    private static Graph roundTrip(final Graph graph) throws Exception {
        return GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph));
    }
}
