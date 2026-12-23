/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.algorithms.NodeReplacer;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.parser.SourceProvider;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.DeclarationOccurrenceType;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.NameOrder;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Position;
import com.kniazkov.cpg.tree.Property;
import com.kniazkov.json.Json;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import org.junit.jupiter.api.Test;

class CppTranslationUnitSequenceTest {
    private static final Path FIXTURES = Path.of("src/test/resources/fixtures/cpp/03/declarations");
    private static final String EXAMPLE = "int a(); class C {}; int b() { return 1; }\n";

    @Test
    void parsedAndArchivedMixedUnitsShareOneOrderAndProjectionInstances() throws Exception {
        final String text = Files.readString(FIXTURES.resolve("ordered.cpp"));
        assertEquals(EXAMPLE, text);
        final var old = GraphDeserializer.deserializeOrThrow(Files.readString(FIXTURES.resolve("legacy-order.full.json")));
        for (final var mode : List.of(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build(),
            ParserConfiguration.builder(Language.CPP03).build())) {
            try (var parser = new Parser(mode)) {
                final var fresh = parser.parse(new StringSource("ordered.cpp", text));
                final var oldRestored = roundTrip(old);
                final var freshRestored = roundTrip(fresh);
                for (final var graph : List.of(old, fresh, oldRestored, freshRestored)) {
                    final var unit = assertInstanceOf(TranslationUnit.class, graph.root());
                    checkUnit(graph, unit, List.of("a", "C", "b"), true);
                    assertEquals(List.of("a", "b"), unit.functions().stream().map(Function::name).toList());
                    assertEquals(List.of("C"), unit.classes().stream().map(CppClass::name).toList());
                    assertSame(unit.declarations().get(0), unit.functions().get(0));
                    assertSame(unit.declarations().get(1), unit.classes().getFirst());
                    assertSame(unit.declarations().get(2), unit.functions().get(1));
                    assertTrue(unit.functions().getFirst().bodyOptional().isEmpty());
                    final var b = unit.functions().getLast();
                    final var value = assertInstanceOf(IntegerLiteral.class,
                        assertInstanceOf(Return.class, b.body().statements().getFirst()).expression().orElseThrow());
                    assertEquals(1, value.value());
                    assertEquals(List.of("int a();", "class C {};", "int b() { return 1; }"),
                        unit.declarations().stream().map(node -> CppMacroArgumentCountStatementTest.text(text, node)).toList());
                    final boolean syntax = (graph == fresh || graph == freshRestored)
                        && mode.analysisMode() == ParserConfiguration.AnalysisMode.SYNTAX_ONLY;
                    if (syntax) {
                        assertTrue(DirectiveLifecycleChecks.targets(graph, value, Relation.HAS_TYPE).isEmpty());
                    } else {
                        assertEquals(ComputedType.Kind.INT, CppLiteralKindsStatementTest.kind(graph, value));
                    }
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                    assertEquivalent(graph, roundTrip(graph));
                }
            }
        }
    }

    @Test
    void includesAndGeneratedHeaderUsePreprocessedOrderNotPhysicalOffsets() throws Exception {
        final String input = """
            int a();
            #include "between.h"
            #define DECL class M {};
            DECL
            int b() { return 1; }
            """;
        final var config = ParserConfiguration.builder(Language.CPP03)
            .sourceProvider(SourceProvider.inMemory(Map.of("between.h", "class C {}; int h();\n"))).build();
        try (var parser = new Parser(config)) {
            final var original = parser.parse(new StringSource("main.cpp", input));
            for (final var graph : List.of(original, roundTrip(original))) {
                final var unit = assertInstanceOf(TranslationUnit.class, graph.root());
                checkUnit(graph, unit, List.of("a", "C", "h", "M", "b"), true);
                final var included = unit.declarations().get(1);
                assertEquals("between.h", included.fragment().orElseThrow().source().name());
                assertTrue(DirectiveLifecycleChecks.targets(graph, included, Relation.FROM_INCLUDE).size() == 1);
                final var generated = unit.declarations().get(3);
                assertEquals("DECL", CppMacroArgumentCountStatementTest.text(input, generated));
                assertFalse(DirectiveLifecycleChecks.targets(graph, generated, Relation.HAS_MACRO_EXPANSION).isEmpty());
                final var ordinals = unit.declarations().stream().map(node -> node.property(Properties.TOKEN_ORDINAL).orElseThrow()).toList();
                assertEquals(ordinals.stream().sorted().distinct().toList(), ordinals);
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void recoverableBodyErrorDoesNotRemoveOrReorderFollowingDeclarations() throws Exception {
        final String input = "int a() { return 1 + ; } class C {}; int b() { return 7; }";
        final var source = new StringSource("invalid.cpp", input);
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, roundTrip(original))) {
                final var unit = assertInstanceOf(TranslationUnit.class, graph.root());
                checkUnit(graph, unit, List.of("a", "C", "b"), true);
                final var reports = DiagnosticCollector.collect(graph);
                assertEquals(1, reports.size());
                final var diagnostic = reports.getFirst();
                assertEquals("missingExpression", diagnostic.code());
                final var position = source.positionAt(input.indexOf(";"));
                assertEquals(position, diagnostic.fragment().orElseThrow().begin());
                assertEquals(position, diagnostic.fragment().orElseThrow().end());
                assertEquals(7, DirectiveLifecycleChecks.value(graph, "b").value());
            }
        }
    }

    @Test
    void builderAndReplacementPreserveCanonicalOrderAndRejectDuplicateOrMixedRoles() throws Exception {
        final var a = function("a");
        final var c = new CppClass(null, "C", List.of());
        final var b = function("b");
        final var builder = new TranslationUnit.TranslationUnitBuilder().setDeclarations(List.of(a, c, b));
        assertFalse(builder.setChildren(Identifiers.DECLARATION, List.of(a, a)));
        assertFalse(builder.setChildren(Identifiers.DECLARATION, List.of(new IntegerLiteral(null, 1))));
        assertFalse(builder.setChildren(Identifiers.FUNCTION, List.of(a, b)));
        final var unit = builder.create();
        assertEquals(List.of(a, c, b), unit.declarations());
        assertThrows(UnsupportedOperationException.class, () -> unit.declarations().add(a));
        final var replacement = new CppClass(null, "D", List.of());
        final var changed = assertInstanceOf(TranslationUnit.class,
            NodeReplacer.replace(unit, Map.of(c, replacement)).orElseThrow());
        assertEquals(List.of(a, replacement, b), changed.declarations());
        assertSame(c, unit.classes().getFirst());
        assertSame(replacement, changed.classes().getFirst());
        assertTrue(changed.declarationSequenceKnown());
        assertTrue(NodeReplacer.replace(unit, Map.of(c, a)).isEmpty());
        assertEquals(List.of(a, c, b), unit.declarations());
    }

    @Test
    void legacyMissingCoordinatesNeverPretendAnInterleavingIsKnown() throws Exception {
        final String a = "{\"id\":1,\"type\":\"function\",\"properties\":{\"name\":\"a\",\"returnType\":\"int\"}}";
        final String b = "{\"id\":2,\"type\":\"function\",\"properties\":{\"name\":\"b\",\"returnType\":\"int\"}}";
        final String c = "{\"id\":3,\"type\":\"cpp.class\",\"properties\":{\"name\":\"C\"}}";
        final String legacy = """
            {"root":{"id":0,"type":"translationUnit","children":{"cpp.class":[%s],"function":[%s,%s]}}}
            """.formatted(c, a, b);
        final var graph = GraphDeserializer.deserializeOrThrow(legacy);
        final var unit = assertInstanceOf(TranslationUnit.class, graph.root());
        for (final var view : List.of(graph, roundTrip(graph))) {
            checkUnit(view, (TranslationUnit) view.root(), List.of("a", "b", "C"), false);
        }
        assertTrue(GraphSerializer.serialize(graph).contains("\"declarationSequenceKnown\": false"));
        final var changed = assertInstanceOf(TranslationUnit.class, NodeReplacer.replace(unit,
            Map.of(unit.classes().getFirst(), new CppClass(null, "D", List.of()))).orElseThrow());
        assertFalse(changed.declarationSequenceKnown());
        assertEquals(List.of("a", "b", "D"), names(changed));
        final String mixed = legacy.replace("\"cpp.class\":", "\"declaration\":[],\"cpp.class\":");
        assertTrue(GraphDeserializer.deserialize(mixed).isEmpty());
        final String single = legacy.replace("\"cpp.class\":[" + c + "],", "");
        final var singleGraph = GraphDeserializer.deserializeOrThrow(single);
        checkUnit(singleGraph, (TranslationUnit) singleGraph.root(), List.of("a", "b"), true);
    }

    @Test
    void legacyPhysicalFallbackRequiresSharedOccurrenceAndNonoverlappingRanges() throws Exception {
        final var source = new StringSource("same.cpp", EXAMPLE);
        final var a = new Function(source.fragment(0, 8), "a", "int", List.of(), false, null);
        final var b = new Function(source.fragment(21, 42), "b", "int", List.of(), false, null);
        final var c = new CppClass(source.fragment(9, 20), "C", List.of());
        final var recovered = new TranslationUnit(source.fragment(0, 43), List.of(a, b), List.of(c));
        assertTrue(recovered.declarationSequenceKnown());
        assertEquals(List.of(a, c, b), recovered.declarations());
        final var other = new StringSource("same.cpp", EXAMPLE);
        final var separatelyLoaded = new CppClass(other.fragment(9, 20), "C", List.of());
        final var uncertain = new TranslationUnit(null, List.of(a, b), List.of(separatelyLoaded));
        assertFalse(uncertain.declarationSequenceKnown());
        assertEquals(List.of(a, b, separatelyLoaded), uncertain.declarations());
        final var overlapping = new CppClass(source.fragment(1, 7), "C", List.of());
        assertFalse(new TranslationUnit(null, List.of(a, b), List.of(overlapping)).declarationSequenceKnown());
        final var logicalA = new Function(source.fragment(0, 8), "a", "int", List.of(), false, null, new NameOrder(1, 2));
        final var logicalB = new Function(source.fragment(21, 42), "b", "int", List.of(), false, null, new NameOrder(3, 4));
        final var logicalC = new CppClass(other.fragment(9, 20), "C", List.of(), new NameOrder(2, 3));
        final var byOrdinal = new TranslationUnit(null, List.of(logicalA, logicalB), List.of(logicalC));
        assertTrue(byOrdinal.declarationSequenceKnown());
        assertEquals(List.of(logicalA, logicalC, logicalB), byOrdinal.declarations());
        final var collision = new CppClass(source.fragment(9, 20), "C", List.of(), new NameOrder(1, 2));
        assertFalse(new TranslationUnit(null, List.of(logicalA, logicalB), List.of(collision)).declarationSequenceKnown());
    }

    @Test
    void allHistoricalSnapshotsLoadAndCanonicalRoundTripWithOriginalKinds() throws Exception {
        final Path archive = Path.of("src/test/resources/fixtures/cpp/03/contracts/historical");
        try (var files = Files.list(archive)) {
            final var snapshots = files.filter(path -> path.toString().endsWith(".json")).sorted().toList();
            assertEquals(12, snapshots.size());
            for (final Path path : snapshots) {
                final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(path));
                final var unit = assertInstanceOf(TranslationUnit.class, graph.root());
                assertTrue(unit.declarationSequenceKnown(), path.toString());
                if (path.getFileName().toString().startsWith("Counter.")) {
                    assertEquals(List.of("Counter", "main"), names(unit));
                }
                final var json = GraphSerializer.serialize(graph);
                assertEquivalent(graph, GraphDeserializer.deserializeOrThrow(json));
            }
        }
    }

    private record NodeFact(String type, Map<Property<?>, Object> properties, String source,
                            Position begin, Position end) { }
    private record EdgeFact(NodeFact source, Relation relation, NodeFact target) { }

    private static NodeFact fact(final Graph graph, final Node node) {
        final var range = node.fragment().orElse(null);
        return new NodeFact(node.type().name(), graph.properties(node), range == null ? null : range.source().name(),
            range == null ? null : range.begin(), range == null ? null : range.end());
    }

    private static Map<NodeFact, Integer> nodeFacts(final Graph graph) {
        final var facts = new HashMap<NodeFact, Integer>();
        for (final Node node : graph.nodes()) {
            facts.merge(fact(graph, node), 1, Integer::sum);
        }
        return facts;
    }

    private static Map<EdgeFact, Integer> edgeFacts(final Graph graph) {
        final var facts = new HashMap<EdgeFact, Integer>();
        for (final Node node : graph.nodes()) {
            for (final var edge : graph.edges(node)) {
                facts.merge(new EdgeFact(fact(graph, node), edge.relation(), fact(graph, edge.node())), 1, Integer::sum);
            }
        }
        return facts;
    }

    private static void assertEquivalent(final Graph left, final Graph right) throws Exception {
        // Structural IDs are assigned in declaration order; detached IDs are not stable across reads.
        final var first = Json.parse(GraphSerializer.serialize(left)).objectValueOrThrow().element("root").orElseThrow();
        final var second = Json.parse(GraphSerializer.serialize(right)).objectValueOrThrow().element("root").orElseThrow();
        assertEquals(Json.serialize(first, "  "), Json.serialize(second, "  "));
        assertEquals(nodeFacts(left), nodeFacts(right));
        assertEquals(edgeFacts(left), edgeFacts(right));
    }

    private static Function function(final String name) {
        return new Function(null, name, "int", List.of(), false, null);
    }

    private static Graph roundTrip(final Graph graph) throws Exception {
        return GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph));
    }

    private static List<String> names(final TranslationUnit unit) {
        return unit.declarations().stream().map(node -> node.property(Properties.NAME).orElseThrow()).toList();
    }

    private static void checkUnit(final Graph graph, final TranslationUnit unit, final List<String> expected,
                                  final boolean known) {
        assertEquals(expected, names(unit));
        assertEquals(known, unit.declarationSequenceKnown());
        assertEquals(1, unit.type().children().size());
        final var role = unit.type().children().iterator().next();
        assertEquals(Identifiers.DECLARATION, role.tag());
        assertSame(DeclarationOccurrenceType.INSTANCE, role.type());
        assertSame(unit.declarations(), unit.children(role.tag()));
        for (final Node declaration : unit.declarations()) {
            assertSame(unit, graph.parent(declaration).orElseThrow());
            assertTrue(declaration.type().isSubtypeOf(role.type()));
        }
        assertEquals(unit.functions(), unit.children(Identifiers.FUNCTION));
        assertEquals(unit.classes(), unit.children(Identifiers.CPP_CLASS));
    }
}
