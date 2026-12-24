/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.analysis.DiagnosticCodes;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.parser.SourceProvider;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.CvQualifiers;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.ErrorExpression;
import com.kniazkov.cpg.tree.ErrorStatement;
import com.kniazkov.cpg.tree.ExpressionCall;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import com.kniazkov.cpg.tree.cpp.NewExpression;
import com.kniazkov.cpg.tree.cpp.NewInitializer;
import com.kniazkov.cpg.tree.cpp.AmbiguousNew;
import com.kniazkov.cpg.tree.cpp.OpaquePlacementNew;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CppNewTypeIdTest {
    @Test
    void explicitNewTargetsPreserveTypeIdAndInitializerShapeAcrossProducts() throws Exception {
        final String source = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/lookup/new-type-id.cpp"));
        for (final var configuration : List.of(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build(),
            ParserConfiguration.builder(Language.CPP03).build(),
            ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.HAS_TYPE, AnalysisResult.REFERS_TO,
                AnalysisResult.CONSTANTS).build())) {
            try (var parser = new Parser(configuration)) {
                final Graph original = parser.parse(new StringSource("new-type-id.cpp", source));
                for (final Graph graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var unit = (TranslationUnit) graph.root();
                    final var alias = ((Declaration) unit.declarations().getFirst()).declarators().getFirst();
                    final var f = unit.functions().getFirst();
                    final var body = f.body().statements();
                    final var allocations = body.stream().map(CppNewTypeIdTest::allocation).toList();
                    assertEquals(List.of("new (T)", "new (int*)", "new (T)(1)", "new (T)()",
                        "new (const T *)(0)", "new (T*)(x)", "new (int (*)[3])", "new (int[3])",
                        "new (T)(1+2)"), allocations.stream().map(n -> text(source, n)).toList());
                    final var omitted = allocations.getFirst();
                    assertEquals("T", text(source, omitted.target()));
                    assertTrue(omitted.initializer().isEmpty());
                    assertTrue(allocations.get(1).initializer().isEmpty());
                    final var one = allocations.get(2).initializer().orElseThrow();
                    assertEquals("(1)", text(source, one));
                    assertEquals(1, assertInstanceOf(IntegerLiteral.class, one.arguments().getFirst()).value());
                    final var empty = allocations.get(3).initializer().orElseThrow();
                    assertEquals("()", text(source, empty));
                    assertTrue(empty.arguments().isEmpty());
                    final var qualified = allocations.get(4).target();
                    assertEquals("const T *", text(source, qualified));
                    assertEquals(CvQualifiers.CONST, qualified.baseQualifiers());
                    assertTrue(qualified.declarator().isPresent());
                    final var pointerInitializer = allocations.get(5).initializer().orElseThrow();
                    assertEquals("(x)", text(source, pointerInitializer));
                    assertInstanceOf(Variable.class, pointerInitializer.arguments().getFirst());
                    assertEquals("int (*)[3]", text(source, allocations.get(6).target()));
                    assertEquals("int[3]", text(source, allocations.get(7).target()));
                    assertEquals("(1+2)", text(source, allocations.get(8).initializer().orElseThrow()));
                    assertTrue(graph.treeNodes().stream().noneMatch(ExpressionCall.class::isInstance));
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                    for (final var value : allocations) {
                        assertNoRuntimeResult(graph, value);
                        assertSame(value, graph.parent(value.target()).orElseThrow());
                        value.initializer().ifPresent(i -> assertSame(value, graph.parent(i).orElseThrow()));
                    }
                    if (configuration.analysisMode() != ParserConfiguration.AnalysisMode.SYNTAX_ONLY) {
                        for (final int i : List.of(0, 2, 3, 4, 5, 8)) {
                            final var id = allocations.get(i).target().typeIdentifier().orElseThrow();
                            assertEquals("T", text(source, id));
                            assertEquals(List.of(alias), DirectiveLifecycleChecks.targets(graph, id, Relation.REFERS_TO));
                            assertTrue(id.property(Properties.TOKEN_ORDINAL).isPresent());
                        }
                        final var intType = CppCvQualifierTest.type(graph, alias);
                        assertSame(intType, CppCvQualifierTest.type(graph, omitted.target()));
                        final var pointer = CppCvQualifierTest.type(graph, allocations.get(1).target());
                        assertEquals(ComputedType.Kind.POINTER, pointer.kind());
                        assertSame(intType, CppCvQualifierTest.element(graph, pointer));
                        final var constPointer = CppCvQualifierTest.type(graph, qualified);
                        assertEquals(CvQualifiers.CONST, CppCvQualifierTest.element(graph, constPointer).qualifiers());
                        assertEquals(List.of(f.parameters().getFirst()),
                            DirectiveLifecycleChecks.targets(graph, pointerInitializer.arguments().getFirst(), Relation.REFERS_TO));
                        final var nestedPointer = CppCvQualifierTest.type(graph, allocations.get(6).target());
                        assertEquals(ComputedType.Kind.ARRAY, CppCvQualifierTest.element(graph, nestedPointer).kind());
                        assertEquals(ComputedType.Kind.ARRAY, CppCvQualifierTest.type(graph, allocations.get(7).target()).kind());
                    }
                }
            }
        }
    }

    @Test
    void potentialPlacementKeepsIndependentSyntaxOrProvedCategoryWithoutRuntimeFacts() throws Exception {
        final String source = """
            typedef int T; int x; void *p;
            void named(){new(T)(x); new(T[1])(x); return;}
            void value(){new(p)(T); return;}
            void unknown(){new(U)(V); return;}
            void ordinary(){new(T)(1); new(T)(); new(const T)(x); return;}
            """;
        for (final var configuration : List.of(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build(),
            ParserConfiguration.builder(Language.CPP03).build())) {
            try (var parser = new Parser(configuration)) {
                final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(source));
                final var unit = (TranslationUnit) graph.root();
                final var nodes = unit.functions().subList(0, 3).stream().flatMap(f -> f.body().statements().stream())
                    .filter(ExpressionStatement.class::isInstance).map(CppNewTypeIdTest::expression).toList();
                final var spellings = List.of(List.of("new", "(", "T", ")", "(", "x", ")"),
                    List.of("new", "(", "T", "[", "1", "]", ")", "(", "x", ")"),
                    List.of("new", "(", "p", ")", "(", "T", ")"),
                    List.of("new", "(", "U", ")", "(", "V", ")"));
                assertEquals(4, nodes.size());
                for (int i = 0; i < nodes.size(); i++) {
                    final Node node = nodes.get(i);
                    assertEquals(String.join("", spellings.get(i)), text(source, node));
                    assertNoRuntimeResult(graph, node);
                    if (configuration.analysisMode() == ParserConfiguration.AnalysisMode.SYNTAX_ONLY || i == 3) {
                        final var choice = assertInstanceOf(AmbiguousNew.class, node);
                        final var placement = choice.placementAlternative();
                        final var real = assertInstanceOf(NewExpression.class, choice.typeAlternative());
                        assertNotSame(real.target(), placement.target());
                        assertSame(choice, graph.parent(real).orElseThrow());
                        assertSame(choice, graph.parent(placement).orElseThrow());
                        assertEquals(spellings.get(i), placement.opaqueError().parameters());
                        assertTrue(DirectiveLifecycleChecks.targets(graph, real.target(), Relation.HAS_TYPE).isEmpty());
                        assertTrue(DirectiveLifecycleChecks.targets(graph, placement.target(), Relation.HAS_TYPE).isEmpty());
                        assertTrue(DirectiveLifecycleChecks.targets(graph, real.target().typeIdentifier().orElseThrow(), Relation.REFERS_TO).isEmpty());
                    } else if (i == 2) {
                        final var error = assertInstanceOf(ErrorExpression.class, node);
                        assertEquals(DiagnosticCodes.UNSUPPORTED_PLACEMENT_NEW, error.code());
                        assertEquals(spellings.get(i), error.parameters());
                        final var location = error.diagnosticFragment().orElseThrow();
                        assertEquals("p", source.substring(location.begin().offset(), location.end().offset()));
                        final var opaque = assertInstanceOf(OpaquePlacementNew.class, error.children("recoveredArgument").getFirst());
                        assertEquals("(p)", text(source, opaque.placementGroup()));
                        assertEquals("(T)", text(source, opaque.targetGroup()));
                        assertTrue(opaque.initializerGroup().isEmpty());
                        assertTrue(DirectiveLifecycleChecks.targets(graph, opaque, Relation.HAS_TYPE).isEmpty());
                    } else {
                        final var owner = assertInstanceOf(NewExpression.class, node);
                        final var alias = ((Declaration) unit.declarations().getFirst()).declarators().getFirst();
                        assertEquals(List.of(alias), DirectiveLifecycleChecks.targets(graph,
                            owner.target().typeIdentifier().orElseThrow(), Relation.REFERS_TO));
                        final var x = ((Declaration) unit.declarations().get(1)).declarators().getFirst();
                        assertEquals(List.of(x), DirectiveLifecycleChecks.targets(graph,
                            owner.initializer().orElseThrow().arguments().getFirst(), Relation.REFERS_TO));
                    }
                }
                for (final var f : unit.functions()) {
                    assertInstanceOf(Return.class, f.body().statements().getLast());
                }
                assertEquals(3, unit.functions().getLast().body().statements().stream()
                    .filter(ExpressionStatement.class::isInstance).map(CppNewTypeIdTest::allocation).count());
                assertEquals(configuration.analysisMode() == ParserConfiguration.AnalysisMode.SYNTAX_ONLY ? 0 : 1,
                    DiagnosticCollector.collect(graph).size());
            }
        }
    }

    @Test
    void unmodeledInitializationDoesNotPublishAllocationOrCallFlow() throws Exception {
        final String source = "int g(){return 1;} int f(){new (int)(g()); return g();} int h(){return 2;}";
        try (var parser = new Parser(Language.CPP03)) {
            final Graph graph = DirectiveLifecycleChecks.roundTrip(parser.parse(source));
            final var unit = (TranslationUnit) graph.root();
            final var f = unit.functions().get(1);
            final var owner = allocation(f.body().statements().getFirst());
            final var call = assertInstanceOf(NamedCall.class, owner.initializer().orElseThrow().arguments().getFirst());
            final var later = ((Return) f.body().statements().getLast()).expression().orElseThrow();
            assertEquals("g()", text(source, call));
            assertTrue(DirectiveLifecycleChecks.targets(graph, call, Relation.CALLS).isEmpty());
            assertTrue(graph.edges(call).stream().noneMatch(e -> e.relation().isDataFlow() || e.relation().name().startsWith("CFG_")));
            assertNoRuntimeResult(graph, owner);
            assertEquals(List.of(unit.functions().getFirst()), DirectiveLifecycleChecks.targets(graph, later, Relation.CALLS));
            assertEquals(2, DirectiveLifecycleChecks.value(graph, "h").value());
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        }
    }

    @Test
    void unknownMacroAndIncludedTypeIdKeepRealNameAndPhysicalRanges() throws Exception {
        final var configuration = ParserConfiguration.builder(Language.CPP03)
            .sourceProvider(SourceProvider.inMemory(Map.of("types.h", "typedef int T;\n", "target.h", "T*\n"))).build();
        final String source = "#include \"types.h\"\n#define TY T\nvoid f(){new (TY); new (Missing); new (\n"
            + "#include \"target.h\"\n)(0); return;}\n";
        try (var parser = new Parser(configuration)) {
            final Graph graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("main.cpp", source)));
            final var unit = (TranslationUnit) graph.root();
            final var alias = ((Declaration) unit.declarations().getFirst()).declarators().getFirst();
            final var body = unit.functions().getFirst().body().statements();
            final var macro = allocation(body.getFirst());
            final var name = macro.target().typeIdentifier().orElseThrow();
            assertEquals("TY", text(source, name));
            assertEquals(1, DirectiveLifecycleChecks.targets(graph, name, Relation.HAS_MACRO_EXPANSION).size());
            assertEquals(List.of(alias), DirectiveLifecycleChecks.targets(graph, name, Relation.REFERS_TO));
            final var unknown = allocation(body.get(1));
            assertEquals("Missing", text(source, unknown.target()));
            assertTrue(DirectiveLifecycleChecks.targets(graph, unknown.target().typeIdentifier().orElseThrow(), Relation.REFERS_TO).isEmpty());
            assertTrue(DirectiveLifecycleChecks.targets(graph, unknown.target(), Relation.HAS_TYPE).isEmpty());
            final var included = allocation(body.get(2));
            final var target = included.target().fragment().orElseThrow();
            assertEquals("target.h", target.source().name());
            assertEquals(0, target.begin().offset());
            assertEquals(2, target.end().offset());
            assertEquals(List.of(alias), DirectiveLifecycleChecks.targets(graph, included.target().typeIdentifier().orElseThrow(), Relation.REFERS_TO));
            assertEquals(ComputedType.Kind.POINTER, CppCvQualifierTest.type(graph, included.target()).kind());
            assertEquals("(0)", text(source, included.initializer().orElseThrow()));
            for (final var n : List.of(macro, unknown, included)) assertNoRuntimeResult(graph, n);
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        }
    }

    @Test
    void damagedExplicitFormsAndUnsupportedBareNewRecoverFollowingStatements() throws Exception {
        final String source = """
            typedef int T;
            int broken(){new (T x); return 2;}
            int init(){new (int)(1,); return 3;}
            int bare(){new int; return 4;}
            int placement(){new (p) T; return 5;}
            int qualifiedBare(){new unsigned int(1); return 6;}
            int boundary(){new int x; return x;}
            int control(){new return 7;}
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final Graph graph = DirectiveLifecycleChecks.roundTrip(parser.parse(source));
            final var unit = (TranslationUnit) graph.root();
            final var broken = unit.functions().getFirst().body().statements();
            assertInstanceOf(ErrorStatement.class, broken.getFirst());
            final var init = allocation(unit.functions().get(1).body().statements().getFirst());
            assertInstanceOf(ErrorExpression.class, init.initializer().orElseThrow().arguments().getLast());
            assertInstanceOf(ErrorStatement.class, unit.functions().get(2).body().statements().getFirst());
            assertInstanceOf(ErrorStatement.class, unit.functions().get(3).body().statements().getFirst());
            assertInstanceOf(ErrorStatement.class, unit.functions().get(4).body().statements().getFirst());
            for (int i = 0; i < 5; i++) {
                assertEquals(i + 2, assertInstanceOf(IntegerLiteral.class,
                    ((Return) unit.functions().get(i).body().statements().getLast()).expression().orElseThrow()).value());
            }
            final var boundary = unit.functions().get(5).body().statements();
            assertInstanceOf(ErrorStatement.class, boundary.getFirst());
            final var declared = assertInstanceOf(Declaration.class, boundary.get(1)).declarators().getFirst();
            final var returned = ((Return) boundary.getLast()).expression().orElseThrow();
            assertEquals(List.of(declared), DirectiveLifecycleChecks.targets(graph, returned, Relation.REFERS_TO));
            final var control = unit.functions().get(6).body().statements();
            assertInstanceOf(ErrorStatement.class, control.getFirst());
            assertEquals(7, assertInstanceOf(IntegerLiteral.class,
                ((Return) control.getLast()).expression().orElseThrow()).value());
            final var reports = DiagnosticCollector.collect(graph);
            assertEquals(7, reports.size());
            assertEquals("x", text(source, reports.getFirst()));
            assertEquals("missingExpression", reports.get(1).code());
            assertEquals("int", text(source, reports.get(2)));
            assertEquals("T", text(source, reports.get(3)));
            assertEquals("unsigned", text(source, reports.get(4)));
            assertEquals("int", text(source, reports.get(5)));
            assertEquals("return", text(source, reports.get(6)));
        }
    }

    @Test
    void descriptorKeepsOptionalEmptyInitializerDistinctAndRejectsWrongShapes() throws Exception {
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build())) {
            final Graph graph = parser.parse("void f(){new (int)();}");
            final var owner = allocation(((TranslationUnit) graph.root()).functions().getFirst().body().statements().getFirst());
            final var builder = NewExpression.TYPE.builder();
            builder.setFragment(owner.fragment().orElseThrow());
            assertFalse(builder.setChildren(Identifiers.CPP_TYPE_ID, List.of(owner.initializer().orElseThrow())));
            assertFalse(builder.valid());
            assertTrue(builder.setChildren(Identifiers.CPP_TYPE_ID, List.of(owner.target())));
            assertTrue(builder.valid());
            assertTrue(((NewExpression) builder.create()).initializer().isEmpty());
            assertFalse(builder.setChildren(Identifiers.INITIALIZER, List.of(owner.target())));
            assertTrue(builder.setChildren(Identifiers.INITIALIZER, List.of(owner.initializer().orElseThrow())));
            assertTrue(((NewExpression) builder.create()).initializer().isPresent());
            final var clone = assertInstanceOf(NewExpression.class, com.kniazkov.cpg.algorithms.TreeCloner.clone(owner));
            assertNotSame(owner.target(), clone.target());
            assertTrue(clone.initializer().orElseThrow().arguments().isEmpty());
            final var initBuilder = NewInitializer.TYPE.builder();
            assertFalse(initBuilder.setChildren(Identifiers.ARGUMENT, List.of(owner.target())));
            assertTrue(initBuilder.setChildren(Identifiers.ARGUMENT, List.of()));
            assertTrue(initBuilder.valid());
        }
    }

    private static Node expression(final Node statement) {
        return ((ExpressionStatement) statement).expression().orElseThrow();
    }

    private static NewExpression allocation(final Node statement) {
        return assertInstanceOf(NewExpression.class, expression(statement));
    }

    private static String text(final String source, final Node node) {
        return CppMacroArgumentCountStatementTest.text(source, node);
    }

    private static void assertNoRuntimeResult(final Graph graph, final Node value) {
        assertTrue(DirectiveLifecycleChecks.targets(graph, value, Relation.HAS_TYPE).isEmpty());
        assertTrue(graph.property(value, Properties.CONSTANT_VALUE).isEmpty());
        assertTrue(graph.property(value, Properties.UNSIGNED_CONSTANT_VALUE).isEmpty());
        for (final var relation : Relation.values()) {
            if (relation.isDataFlow() || relation.name().startsWith("CFG_") || relation == Relation.CALLS) {
                assertTrue(DirectiveLifecycleChecks.targets(graph, value, relation).isEmpty());
                assertTrue(graph.incoming(value, relation).isEmpty());
            }
        }
    }
}
