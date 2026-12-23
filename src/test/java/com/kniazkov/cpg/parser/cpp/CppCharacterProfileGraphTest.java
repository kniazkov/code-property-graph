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
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Position;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringLiteral;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CppCharacterProfileGraphTest {

    private static final Path FIXTURES = Path.of("src/test/resources/fixtures/cpp/03/contracts");
    private static final CppTargetDataModel CUSTOM = CppTargetDataModel.LP64.withPlainCharSigned(false)
        .withCharacterProfile(CppCharacterProfile.LATIN1_WCHAR16.withNarrow(CppExecutionEncoding.ASCII));

    @Test
    void publicParserAndJsonRetainTextCharacterProfileAndActualTypeFacts() throws Exception {
        final var source = Files.readString(FIXTURES.resolve("CharacterProfile.cpp"));
        assertEquals("int f() { log(\"A\"); return 0; }\n", source);
        final var input = new StringSource("CharacterProfile.cpp", source);
        final var options = TranslationUnitOptions.DEFAULT.withCppDataModel(CUSTOM);
        final var config = ParserConfiguration.builder(Language.CPP03).translationUnit(options)
            .analysis(AnalysisResult.HAS_TYPE).build();
        assertEquals(Set.of(AnalysisResult.HAS_TYPE), config.analysisResults(
            Set.of(AnalysisResult.HAS_TYPE, AnalysisResult.CALLS, AnalysisResult.CFG)));
        try (var legacy = new Parser(Language.CPP03); var parser = new Parser(config)) {
            final var old = legacy.parse(input);
            final var changed = parser.parse(input);
            final String frozen = GraphSerializer.serialize(changed);
            final var next = parser.parse(input, TranslationUnitOptions.DEFAULT.withCppDataModel(CppTargetDataModel.ILP32));
            assertEquals(frozen, GraphSerializer.serialize(changed));
            for (final var graph : List.of(old, roundTrip(old))) {
                check(graph, CppTargetDataModel.DEFAULT, true);
                assertTrue(graph.property(graph.root(), Properties.CPP_WIDE_ENCODING).isEmpty());
                assertTrue(hasRelation(graph, Relation.CFG_NEXT));
            }
            for (final var graph : List.of(changed, roundTrip(changed))) {
                check(graph, CUSTOM, true);
                assertFalse(hasRelation(graph, Relation.CFG_NEXT));
                assertEquals("ASCII", graph.property(graph.root(), Properties.CPP_NARROW_ENCODING).orElseThrow());
                assertEquals("UNICODE_BMP", graph.property(graph.root(), Properties.CPP_WIDE_ENCODING).orElseThrow());
                assertEquals("UNSIGNED_SHORT", graph.property(graph.root(), Properties.CPP_WCHAR_UNDERLYING).orElseThrow());
            }
            for (final var graph : List.of(next, roundTrip(next))) {
                check(graph, CppTargetDataModel.ILP32, true);
                assertTrue(graph.property(graph.root(), Properties.CPP_WIDE_ENCODING).isEmpty());
            }
        }
        final var historical = GraphDeserializer.deserializeOrThrow(
            Files.readString(FIXTURES.resolve("historical/Macro.full.json")));
        final var model = CppTargetModels.forUnit(historical, (TranslationUnit) historical.root());
        assertEquals(CppTargetDataModel.DEFAULT, model);
        assertEquals(CppCharacterProfile.LATIN1_WCHAR32, model.characterProfile());
        // Old six-key metadata without any character fields uses the default for its own widths.
        final var old16 = new CppTargetDataModel(8, 16, 16, 32, 32, true);
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = roundTrip(parser.parse(input, TranslationUnitOptions.DEFAULT.withCppDataModel(old16)));
            assertTrue(graph.property(graph.root(), Properties.CPP_WIDE_ENCODING).isEmpty());
            check(graph, old16, true);
            assertEquals(32, CppIntegralType.WCHAR_T.layout(old16).orElseThrow().bits());
        }
    }

    @Test
    void syntaxOnlyKeepsCharacterProfilesButDoesNotRetypeStringsOrChangePreprocessing() throws Exception {
        final var config = ParserConfiguration.builder(Language.CPP03).syntaxOnly().build();
        final var input = new StringSource("CharacterProfile.cpp", Files.readString(FIXTURES.resolve("CharacterProfile.cpp")));
        final var options = TranslationUnitOptions.DEFAULT.withCppDataModel(CUSTOM);
        try (var parser = new Parser(config)) {
            for (final var graph : List.of(parser.parse(input, options), roundTrip(parser.parse(input, options)))) {
                check(graph, CUSTOM, false);
            }
            final var conditional = new StringSource("FixedPreprocessor.cpp", """
                #if ('\\0' == 0) && ('0' + 1 == '1') && ('\\xff' == 255) && (L'\\U0001f600' == 0x1f600)
                int selected() { return 1; }
                #else
                int selected() { return 0; }
                #endif
                """);
            for (final var target : List.of(CppTargetDataModel.DEFAULT, CUSTOM)) {
                final var graph = roundTrip(parser.parse(conditional, TranslationUnitOptions.DEFAULT.withCppDataModel(target)));
                final var literal = returned((TranslationUnit) graph.root());
                assertEquals(1, literal.value());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                assertFalse(CppIntegralType.forNode(graph, literal).isPresent());
            }
            final var strings = parser.parse(new StringSource("Strings.cpp",
                "int f() { log(\"\\0\"); log(\"0\"); log(L\"A\"); return 0; }\n"), options);
            final var stringsInOrder = strings.treeNodes().stream().filter(StringLiteral.class::isInstance)
                .map(StringLiteral.class::cast).sorted((a,b) -> Integer.compare(
                    a.fragment().orElseThrow().begin().offset(), b.fragment().orElseThrow().begin().offset())).toList();
            assertEquals(3, stringsInOrder.size());
            assertEquals(List.of(0), CUSTOM.characterProfile().codes(stringsInOrder.get(0).value(), false));
            assertEquals(List.of(48), CUSTOM.characterProfile().codes(stringsInOrder.get(1).value(), false));
            assertTrue(stringsInOrder.getLast().wide());
            assertEquals(List.of(65), CUSTOM.characterProfile().codes(stringsInOrder.getLast().value(), true));
        }
    }

    @Test
    void partialAndInvalidMetadataNeverSilentlyFallBack() throws Exception {
        final var unit = new TranslationUnit(null, List.of());
        final var partial = Graph.builder().setRoot(unit)
            .addProperty(unit, Properties.CPP_WIDE_ENCODING, "UNICODE_BMP").create();
        for (final var graph : List.of(partial, roundTrip(partial))) {
            final var error = assertThrows(IllegalArgumentException.class,
                () -> CppTargetModels.forUnit(graph, (TranslationUnit) graph.root()));
            assertEquals("Incomplete C++ target metadata: cppNarrowEncoding", error.getMessage());
        }
        final var wrong = partial.edit().addProperty(unit, Properties.CPP_NARROW_ENCODING, "ASCII")
            .addProperty(unit, Properties.CPP_WCHAR_UNDERLYING, "SHORT").create();
        for (final var graph : List.of(wrong, roundTrip(wrong))) {
            final var error = assertThrows(IllegalArgumentException.class,
                () -> CppTargetModels.forUnit(graph, (TranslationUnit) graph.root()));
            assertEquals("wchar_t underlying type cannot represent the wide execution set", error.getMessage());
        }
    }

    @Test
    void recoveryPreservesDiagnosticAndFollowingCharacterData() throws Exception {
        final var input = new StringSource("Recovery.cpp",
            "int broken(int x) { int value = x + ; return value; }\nint f() { log(\"A\"); return 0; }\n");
        try (var parser = new Parser(Language.CPP03)) {
            final var parsed = parser.parse(input, TranslationUnitOptions.DEFAULT.withCppDataModel(CUSTOM));
            for (final var graph : List.of(parsed, roundTrip(parsed))) {
                final var reports = DiagnosticCollector.collect(graph);
                assertEquals(1, reports.size());
                final var diagnostic = reports.getFirst();
                assertEquals("missingExpression", diagnostic.code());
                assertEquals(List.of("SEMICOLON"), diagnostic.parameters());
                final var fragment = diagnostic.fragment().orElseThrow();
                assertEquals(new Position(1, 37, 36), fragment.begin());
                assertEquals(fragment.begin(), fragment.end());
                final var literal = graph.treeNodes().stream().filter(StringLiteral.class::isInstance)
                    .map(StringLiteral.class::cast).findFirst().orElseThrow();
                final var model = CppTargetModels.forNode(graph, literal).orElseThrow();
                assertEquals(CUSTOM, model);
                assertEquals(List.of(65), model.characterProfile().codes(literal.value(), literal.wide()));
                assertEquals(2, literal.fragment().orElseThrow().begin().line());
            }
        }
    }

    private static void check(final Graph graph, final CppTargetDataModel expected, final boolean typed) {
        final var unit = assertInstanceOf(TranslationUnit.class, graph.root());
        assertEquals("f", unit.functions().getFirst().name());
        final var call = graph.treeNodes().stream().filter(NamedCall.class::isInstance)
            .map(NamedCall.class::cast).findFirst().orElseThrow();
        assertEquals("log", call.name());
        final var string = assertInstanceOf(StringLiteral.class, call.arguments().getFirst());
        assertEquals("A", string.value());
        assertFalse(string.wide());
        assertEquals(new Position(1, 15, 14), string.fragment().orElseThrow().begin());
        assertEquals(new Position(1, 18, 17), string.fragment().orElseThrow().end());
        assertSame(call, graph.parent(string).orElseThrow());
        assertEquals(expected, CppTargetModels.forNode(graph, string).orElseThrow());
        assertEquals(List.of(65), expected.characterProfile().codes(string.value(), string.wide()));
        // No resolved function or new character/string type is fabricated.
        assertFalse(graph.edges(call).stream().anyMatch(edge -> edge.relation() == Relation.CALLS));
        assertTrue(CppIntegralType.forNode(graph, string).isEmpty());
        final var literal = returned(unit);
        assertEquals(0, literal.value());
        assertEquals(typed, CppIntegralType.layoutForNode(graph, literal).isPresent());
    }

    private static IntegerLiteral returned(final TranslationUnit unit) {
        final var statement = assertInstanceOf(Return.class, unit.functions().getFirst().body().statements().getLast());
        return assertInstanceOf(IntegerLiteral.class, statement.expression().orElseThrow());
    }

    private static boolean hasRelation(final Graph graph, final Relation relation) {
        return graph.nodes().stream().flatMap(node -> graph.edges(node).stream())
            .anyMatch(edge -> edge.relation() == relation);
    }

    private static Graph roundTrip(final Graph graph) throws Exception {
        return GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph));
    }
}
