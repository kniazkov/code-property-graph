/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.graph.CppTargetModels;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.parser.TranslationUnitOptions;
import com.kniazkov.cpg.parser.cpp.CppTargetDataModel;
import com.kniazkov.cpg.tree.AddressOf;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Dereference;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.PointerSpecifier;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.ComputedType.Kind;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Position;
import com.kniazkov.cpg.tree.Project;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(30)
class CppTypeIdentityTest {
    private static final CppTargetDataModel NARROW = new CppTargetDataModel(8, 16, 16, 32, 32, true);
    private static final CppTargetDataModel WIDE_BYTE = new CppTargetDataModel(16, 16, 32, 64, 64, true);
    private static final CppTargetDataModel UNSIGNED_CHAR = new CppTargetDataModel(8, 16, 32, 64, 64, false);
    private static final String COMPLEX = """
        class Same {};
        int f(int x, int y) {
            int *p, *q;
            Same a, b, *c;
            return x + 1;
        }
        bool ready(int n) { return n > 0; }
        double sum(double n) { return n + 1; }
        """;

    @Test
    void exampleSharesSemanticIntAcrossSyntaxNodesAndRoundTrip() throws Exception {
        final var input = new StringSource("TypeIdentity.cpp", Files.readString(
            Path.of("src/test/resources/fixtures/cpp/03/contracts/TypeIdentity.cpp")), "type-identity");
        final var configuration = ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.HAS_TYPE).build();
        assertEquals(Set.of(AnalysisResult.HAS_TYPE), configuration.analysisResults(Set.of(
            AnalysisResult.HAS_TYPE, AnalysisResult.CFG, AnalysisResult.DFG, AnalysisResult.CALLS)));
        try (var full = new Parser(Language.CPP03); var selected = new Parser(configuration);
             var syntax = new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build())) {
            final var original = full.parse(input);
            final var requested = selected.parse(input);
            for (final var graph : List.of(original, snapshot(original), requested, snapshot(requested))) {
                final var unit = assertInstanceOf(TranslationUnit.class, graph.root());
                final var function = unit.functions().getFirst();
                final var x = function.parameters().getFirst();
                final var y = function.parameters().getLast();
                final var use = assertInstanceOf(Variable.class, returned(function));
                assertEquals("x", x.name().orElseThrow());
                assertEquals("y", y.name().orElseThrow());
                assertEquals("x", use.name());
                assertNotSame(x, y);
                assertNotSame(x, use);
                assertNotSame(x.type(), use.type());
                final var integer = type(graph, function, Kind.INT);
                assertSame(integer, type(graph, x, Kind.INT));
                assertSame(integer, type(graph, y, Kind.INT));
                assertSame(integer, type(graph, use, Kind.INT));
                assertSame(ComputedType.TYPE, integer.type());
                assertTrue(integer.fragment().isEmpty());
                assertFalse(graph.treeNodes().contains(integer));
                assertSame(x, only(graph, use, Relation.REFERS_TO));
                assertEquals(new Position(1, 1, 0), function.fragment().orElseThrow().begin());
                assertEquals(input.text().indexOf("return x") + 7, use.fragment().orElseThrow().begin().offset());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
            assertTrue(original.nodes().stream().anyMatch(node -> graphHas(original, node, Relation.CFG_NEXT)));
            assertFalse(requested.nodes().stream().anyMatch(node -> graphHas(requested, node, Relation.CFG_NEXT)));
            assertFalse(requested.nodes().stream().anyMatch(node -> graphHas(requested, node, Relation.DFG_READ)));
            final var plain = syntax.parse(input);
            assertTrue(plain.nodes().stream().noneMatch(ComputedType.class::isInstance));
            assertEquals("x", assertInstanceOf(Variable.class,
                returned(((TranslationUnit) plain.root()).functions().getFirst())).name());
        }
    }

    @Test
    void mixedProfilesShareOnlyCompatibleTypesAndRetainDistinctDeclaringEntities() throws Exception {
        final var source = new StringSource("same.cpp", COMPLEX);
        final var models = List.of(CppTargetDataModel.ILP32, CppTargetDataModel.LP64, NARROW,
            UNSIGNED_CHAR, CppTargetDataModel.ILP32, WIDE_BYTE);
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03)
            .analysis(AnalysisResult.HAS_TYPE).maxWorkers(2).build())) {
            final var input = models.stream().map(model -> new Parser.ProjectInput(source, options(model))).toList();
            final var graph = parser.parseProjectUnits(input);
            for (final var copy : List.of(graph, snapshot(graph))) {
                final var units = assertInstanceOf(Project.class, copy.root()).translationUnits();
                assertEquals(models.size(), units.size());
                final var facts = units.stream().map(unit -> checkComplex(copy, unit)).toList();
                for (int index = 0; index < units.size(); index++) {
                    assertEquals(models.get(index), CppTargetModels.forUnit(copy, units.get(index)));
                }
                final var a = facts.get(0);
                final var b = facts.get(1);
                final var narrow = facts.get(2);
                final var unsignedChar = facts.get(3);
                final var aAgain = facts.get(4);
                final var wideByte = facts.get(5);
                assertSame(a.integer(), b.integer()); // ILP32/LP64 have equal int representation.
                assertSame(a.integer(), unsignedChar.integer()); // Plain char sign is irrelevant to int.
                assertSame(a.integer(), aAgain.integer());
                assertNotSame(a.integer(), narrow.integer());
                assertNotSame(a.pointer(), b.pointer()); // Same pointee, different pointer widths.
                assertSame(b.pointer(), unsignedChar.pointer());
                assertSame(a.pointer(), aAgain.pointer());
                assertNotSame(a.pointer(), narrow.pointer()); // Same pointer width, distinct pointee.
                assertSame(a.bool(), b.bool());
                assertSame(a.real(), b.real());
                // Equal bits alone are not equal target-byte representations.
                assertNotSame(b.integer(), wideByte.integer());
                assertNotSame(b.pointer(), wideByte.pointer());
                assertNotSame(b.bool(), wideByte.bool());
                assertNotSame(b.real(), wideByte.real());
                assertEquals(facts.size(), facts.stream().map(Facts::clazz).distinct().count());
                assertEquals(facts.size(), facts.stream().map(Facts::classPointer).distinct().count());
            }
            // Reusing a prepared deserialized graph must not intern a literal as the first
            // int from some different unit. All existing HAS_TYPE facts remain unique.
            final Graph prepared = snapshot(graph);
            try (var workers = Executors.newSingleThreadExecutor()) {
                final var recomputed = GraphPassGroup.run(prepared, List.of(new ExpressionTypePass()), workers);
                for (final var unit : ((Project) recomputed.root()).translationUnits()) {
                    final var facts = checkComplex(recomputed, unit);
                    assertSame(type(prepared, unit.functions().getFirst(), Kind.INT), facts.integer());
                }
            }
        }
    }

    @Test
    void addressesReusePointerIdentityWithinButNotAcrossIncompatibleTargetModels() throws Exception {
        final var source = new StringSource("addresses.cpp", "int x; int* p=&x;");
        final var models = List.of(CppTargetDataModel.ILP32, CppTargetDataModel.LP64, CppTargetDataModel.ILP32);
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.HAS_TYPE)
            .maxWorkers(2).build()); var workers = Executors.newSingleThreadExecutor()) {
            final var original = parser.parseProjectUnits(models.stream().map(model -> new Parser.ProjectInput(source, options(model))).toList());
            final var restored = snapshot(original);
            final var retyped = GraphPassGroup.run(restored, List.of(new ExpressionTypePass()), workers);
            for (final var graph : List.of(original, restored, retyped)) {
                final var pointerTypes = new java.util.ArrayList<ComputedType>();
                final var integerTypes = new java.util.ArrayList<ComputedType>();
                for (final var unit : ((Project) graph.root()).translationUnits()) {
                    final var x = assertInstanceOf(Declaration.class, unit.declarations().getFirst()).declarators().getFirst();
                    final var p = assertInstanceOf(Declaration.class, unit.declarations().getLast()).declarators().getFirst();
                    final var address = assertInstanceOf(AddressOf.class, p.initializer().orElseThrow());
                    final var pointer = type(graph, p, Kind.POINTER);
                    assertSame(pointer, type(graph, address, Kind.POINTER));
                    assertEquals(List.of(x), graph.edges(address.operand()).stream().filter(edge -> edge.relation() == Relation.REFERS_TO)
                        .map(com.kniazkov.cpg.graph.Edge::node).toList());
                    pointerTypes.add(pointer);
                    integerTypes.add(type(graph, x, Kind.INT));
                }
                assertSame(pointerTypes.get(0), pointerTypes.get(2));
                assertNotSame(pointerTypes.get(0), pointerTypes.get(1));
                assertSame(integerTypes.get(0), integerTypes.get(1));
            }
        }
    }

    @Test
    void referenceIdentityFollowsReferentWithoutInventingPointerRepresentation() throws Exception {
        final var source = new StringSource("references.cpp", "int x; int&r=x; int*p; int*(&s)=p;");
        final var models = List.of(CppTargetDataModel.ILP32, CppTargetDataModel.LP64, CppTargetDataModel.ILP32);
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.HAS_TYPE)
            .maxWorkers(2).build())) {
            final var original = parser.parseProjectUnits(models.stream().map(model -> new Parser.ProjectInput(source, options(model))).toList());
            for (final var graph : List.of(original, snapshot(original))) {
                final var scalarRefs = new java.util.ArrayList<ComputedType>();
                final var pointerRefs = new java.util.ArrayList<ComputedType>();
                for (final var unit : ((Project) graph.root()).translationUnits()) {
                    final var r = assertInstanceOf(Declaration.class, unit.declarations().get(1)).declarators().getFirst();
                    final var s = assertInstanceOf(Declaration.class, unit.declarations().get(3)).declarators().getFirst();
                    scalarRefs.add(type(graph, r, Kind.REFERENCE));
                    pointerRefs.add(type(graph, s, Kind.REFERENCE));
                }
                assertSame(scalarRefs.get(0), scalarRefs.get(1));
                assertSame(scalarRefs.get(0), scalarRefs.get(2));
                assertSame(pointerRefs.get(0), pointerRefs.get(2));
                assertNotSame(pointerRefs.get(0), pointerRefs.get(1));
            }
        }
    }

    @Test
    void simultaneousIndependentRunsDoNotShareNodesOrMutateEarlierGraphs() throws Exception {
        final var input = new StringSource("same.cpp", COMPLEX);
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03)
            .analysis(AnalysisResult.HAS_TYPE).maxWorkers(2).build());
             var callers = Executors.newFixedThreadPool(2)) {
            final var ready = new CountDownLatch(2);
            final var first = callers.submit(() -> {
                ready.countDown();
                assertTrue(ready.await(5, TimeUnit.SECONDS));
                return parser.parse(input, options(CppTargetDataModel.ILP32));
            });
            final var second = callers.submit(() -> {
                ready.countDown();
                assertTrue(ready.await(5, TimeUnit.SECONDS));
                return parser.parse(input, options(CppTargetDataModel.LP64));
            });
            final var a = first.get(15, TimeUnit.SECONDS);
            final var b = second.get(15, TimeUnit.SECONDS);
            final var one = checkComplex(a, (TranslationUnit) a.root());
            final var two = checkComplex(b, (TranslationUnit) b.root());
            assertNotSame(one.integer(), two.integer());
            assertNotSame(one.pointer(), two.pointer());
            assertNotSame(one.clazz(), two.clazz());
            assertFalse(a.nodes().contains(two.integer()));
            assertFalse(b.nodes().contains(one.pointer()));
            final var before = GraphSerializer.serialize(a);
            final var next = parser.parse(input, options(CppTargetDataModel.ILP32));
            final var again = checkComplex(next, (TranslationUnit) next.root());
            assertNotSame(one.integer(), again.integer());
            assertEquals(before, GraphSerializer.serialize(a));
            final var restored = snapshot(a);
            checkComplex(restored, (TranslationUnit) restored.root());
        }
    }

    @Test
    void preparedPointerChainSeedsTheExactBuiltinEvenWithoutDirectIntDeclaration() throws Exception {
        final var declaration = new Declarator(null, "p", List.of(new PointerSpecifier(null, false),
            new PointerSpecifier(null, false)), null);
        final var use = new Variable(null, "p");
        final var dereference = new Dereference(null, new Dereference(null, use));
        final var literal = new IntegerLiteral(null, 1);
        final var sum = new Addition(null, dereference, literal);
        final var root = new Block(null, List.of(new Declaration(null, "int", List.of(declaration)),
            new ExpressionStatement(null, sum)));
        final var integer = new ComputedType(Kind.INT);
        final var pointer = new ComputedType(Kind.POINTER);
        final var doublePointer = new ComputedType(Kind.POINTER);
        final var graph = Graph.builder().setRoot(root).addEdge(use, declaration, Relation.REFERS_TO)
            .addEdge(declaration, doublePointer, Relation.HAS_TYPE)
            .addEdge(doublePointer, pointer, Relation.TYPE_ELEMENT)
            .addEdge(pointer, integer, Relation.TYPE_ELEMENT).create();
        try (var workers = Executors.newSingleThreadExecutor()) {
            for (final var prepared : List.of(graph, snapshot(graph))) {
                final var syntax = (Block) prepared.root();
                final var declared = ((Declaration) syntax.statements().getFirst()).declarators().getFirst();
                final var expression = (Addition) ((ExpressionStatement) syntax.statements().getLast()).expression().orElseThrow();
                final var originalPointee = only(prepared,
                    only(prepared, type(prepared, declared, Kind.POINTER), Relation.TYPE_ELEMENT), Relation.TYPE_ELEMENT);
                final var result = GraphPassGroup.run(prepared, List.of(new ExpressionTypePass()), workers);
                assertSame(originalPointee, type(result, expression.left(), Kind.INT));
                assertSame(originalPointee, type(result, expression.right(), Kind.INT));
                assertSame(originalPointee, type(result, expression, Kind.INT));
            }
            final var ambiguous = graph.edit().addEdge(doublePointer, integer, Relation.TYPE_ELEMENT).create();
            final var result = GraphPassGroup.run(ambiguous, List.of(new ExpressionTypePass()), workers);
            assertNotSame(integer, type(result, literal, Kind.INT));
            assertFalse(graphHas(result, sum, Relation.HAS_TYPE));

            // A unique but cyclic pointer chain cannot supply a builtin, either.
            final var cyclic = Graph.builder().setRoot(root).addEdge(use, declaration, Relation.REFERS_TO)
                .addEdge(declaration, doublePointer, Relation.HAS_TYPE)
                .addEdge(doublePointer, pointer, Relation.TYPE_ELEMENT)
                .addEdge(pointer, doublePointer, Relation.TYPE_ELEMENT).create();
            final var cycleResult = GraphPassGroup.run(cyclic, List.of(new ExpressionTypePass()), workers);
            assertEquals(Kind.INT, type(cycleResult, literal, Kind.INT).kind());
            assertFalse(graphHas(cycleResult, sum, Relation.HAS_TYPE));
        }
    }

    @Test
    void unresolvedNameNeverAcquiresATypeAndDiagnosticKeepsItsPhysicalRange() throws Exception {
        final String text = "int bad() { Missing value; return unknown; }\nint wrong() { return *1; }\nint good() { return 7; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("unknown.cpp", text), options(NARROW));
            for (final var graph : List.of(original, snapshot(original))) {
                final var functions = ((TranslationUnit) graph.root()).functions();
                final var unresolved = assertInstanceOf(Variable.class, returned(functions.getFirst()));
                assertEquals("unknown", unresolved.name());
                assertFalse(graphHas(graph, unresolved, Relation.HAS_TYPE));
                assertFalse(graphHas(graph, unresolved, Relation.REFERS_TO));
                final var value = assertInstanceOf(Declaration.class, functions.getFirst().body().statements().getFirst())
                    .declarators().getFirst();
                assertFalse(graphHas(graph, value, Relation.HAS_TYPE));
                final var diagnostic = DiagnosticCollector.collect(graph);
                assertEquals(List.of("type.invalidDereference"), diagnostic.stream().map(item -> item.code()).toList());
                final var bad = assertInstanceOf(com.kniazkov.cpg.tree.Dereference.class, returned(functions.get(1)));
                assertSame(type(graph, functions.get(1), Kind.INT), type(graph, bad.operand(), Kind.INT));
                assertEquals("Cannot dereference an operand of type INT",
                    DiagnosticMessages.forLocale(java.util.Locale.ENGLISH).format(diagnostic.getFirst()));
                assertEquals("Нельзя разыменовать операнд типа INT",
                    DiagnosticMessages.forLocale(java.util.Locale.forLanguageTag("ru")).format(diagnostic.getFirst()));
                assertFalse(graphHas(graph, bad, Relation.HAS_TYPE));
                final var failure = diagnostic.getFirst().fragment().orElseThrow();
                assertEquals("unknown.cpp", failure.source().name());
                assertEquals(text.indexOf("*1"), failure.begin().offset());
                assertEquals(text.indexOf("*1")+2, failure.end().offset());
                final var good = functions.getLast();
                final var literal = assertInstanceOf(IntegerLiteral.class, returned(good));
                assertEquals(7, literal.value());
                assertSame(type(graph, good, Kind.INT), type(graph, literal, Kind.INT));
                assertSame(type(graph, good, Kind.INT), type(graph, bad.operand(), Kind.INT));
            }
        }
    }

    private record Facts(ComputedType integer, ComputedType pointer, ComputedType clazz,
                         ComputedType classPointer, ComputedType bool, ComputedType real) { }

    private static Facts checkComplex(final Graph graph, final TranslationUnit unit) {
        final var function = unit.functions().getFirst();
        final var integer = type(graph, function, Kind.INT);
        for (final var parameter : function.parameters()) {
            assertSame(integer, type(graph, parameter, Kind.INT));
        }
        final var p = declarators(function, 0);
        final var pointer = type(graph, p.getFirst(), Kind.POINTER);
        assertSame(pointer, type(graph, p.getLast(), Kind.POINTER));
        assertSame(integer, only(graph, pointer, Relation.TYPE_ELEMENT));
        final var clazz = type(graph, unit.classes().getFirst(), Kind.CLASS);
        assertSame(unit.classes().getFirst(), only(graph, clazz, Relation.TYPE_DECLARATION));
        final var c = declarators(function, 1);
        assertSame(clazz, type(graph, c.get(0), Kind.CLASS));
        assertSame(clazz, type(graph, c.get(1), Kind.CLASS));
        final var classPointer = type(graph, c.get(2), Kind.POINTER);
        assertSame(clazz, only(graph, classPointer, Relation.TYPE_ELEMENT));
        final var sum = assertInstanceOf(Addition.class, returned(function));
        assertSame(integer, type(graph, sum, Kind.INT));
        assertSame(integer, type(graph, sum.left(), Kind.INT));
        assertSame(integer, type(graph, sum.right(), Kind.INT));
        assertSame(function.parameters().getFirst(), only(graph, sum.left(), Relation.REFERS_TO));
        final var ready = unit.functions().get(1);
        final var bool = type(graph, ready, Kind.BOOL);
        assertSame(bool, type(graph, returned(ready), Kind.BOOL));
        final var real = unit.functions().get(2);
        final var doubleType = type(graph, real, Kind.DOUBLE);
        assertSame(doubleType, type(graph, real.parameters().getFirst(), Kind.DOUBLE));
        assertSame(doubleType, type(graph, returned(real), Kind.DOUBLE));
        return new Facts(integer, pointer, clazz, classPointer, bool, doubleType);
    }

    private static List<Declarator> declarators(final Function function, final int statement) {
        return assertInstanceOf(Declaration.class, function.body().statements().get(statement)).declarators();
    }

    private static Node returned(final Function function) {
        return assertInstanceOf(Return.class, function.body().statements().getLast()).expression().orElseThrow();
    }

    private static boolean graphHas(final Graph graph, final Node node, final Relation relation) {
        return graph.edges(node).stream().anyMatch(edge -> edge.relation() == relation);
    }

    private static Node only(final Graph graph, final Node node, final Relation relation) {
        final var edges = graph.edges(node).stream().filter(edge -> edge.relation() == relation).toList();
        assertEquals(1, edges.size(), () -> relation + " for " + node.type().name());
        return edges.getFirst().node();
    }

    private static ComputedType type(final Graph graph, final Node node, final Kind kind) {
        final var result = assertInstanceOf(ComputedType.class, only(graph, node, Relation.HAS_TYPE));
        assertEquals(kind, result.kind());
        return result;
    }

    private static TranslationUnitOptions options(final CppTargetDataModel model) {
        return TranslationUnitOptions.DEFAULT.withCppDataModel(model);
    }

    private static Graph snapshot(final Graph graph) throws Exception {
        return GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph));
    }
}
