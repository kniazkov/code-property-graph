/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.parser.SourceProvider;
import com.kniazkov.cpg.parser.TranslationUnitOptions;
import com.kniazkov.cpg.parser.cpp.CppTargetDataModel;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.For;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Grouping;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.Subscript;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import com.kniazkov.cpg.tree.cpp.AmbiguousSizeof;
import com.kniazkov.cpg.tree.cpp.Sizeof;
import com.kniazkov.cpg.tree.cpp.StaticCast;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CppContextualSizeofTest {
    @Test
    void exactParentFixtureRetainsDefiniteNamedTypeAndCastOperand() throws Exception {
        final String source = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/lookup/contextual-sizeof.cpp"));
        assertEquals("typedef int T; int f() { return sizeof(T*) + static_cast<int>(2); }\n", source);
        for (final var mode : List.of(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build(),
            ParserConfiguration.builder(Language.CPP03).build(),
            ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.HAS_TYPE, AnalysisResult.REFERS_TO, AnalysisResult.CONSTANTS).build())) {
            try (var parser = new Parser(mode)) {
                for (final var model : List.of(CppTargetDataModel.ILP32, CppTargetDataModel.LP64)) {
                    final var original = parser.parse(new StringSource("exact.cpp", source), TranslationUnitOptions.DEFAULT.withCppDataModel(model));
                    for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                        final var unit = (TranslationUnit) graph.root();
                        final var alias = ((Declaration) unit.declarations().getFirst()).declarators().getFirst();
                        final var addition = assertInstanceOf(Addition.class, DirectiveLifecycleChecks.expression(graph, "f"));
                        final var size = assertInstanceOf(Sizeof.class, addition.left());
                        final var cast = assertInstanceOf(StaticCast.class, addition.right());
                        final var typeId = size.typeId().orElseThrow();
                        assertTrue(size.expression().isEmpty());
                        assertEquals("sizeof(T*)", text(source, size));
                        assertEquals("T*", text(source, typeId));
                        assertEquals("T", text(source, typeId.typeIdentifier().orElseThrow()));
                        assertEquals("int", cast.target().typeName());
                        assertEquals("2", text(source, cast.operand()));
                        if (mode.analysisMode() != ParserConfiguration.AnalysisMode.SYNTAX_ONLY) {
                            assertEquals(List.of(alias), DirectiveLifecycleChecks.targets(graph, typeId.typeIdentifier().orElseThrow(), Relation.REFERS_TO));
                            final var pointer = CppCvQualifierTest.type(graph, typeId);
                            assertEquals(ComputedType.Kind.POINTER, pointer.kind());
                            assertSame(CppCvQualifierTest.type(graph, alias), CppCvQualifierTest.element(graph, pointer));
                            assertEquals(BigInteger.valueOf(model.pointerBits()/model.charBits()), graph.property(size, Properties.UNSIGNED_CONSTANT_VALUE).orElseThrow());
                        }
                        assertTrue(DirectiveLifecycleChecks.targets(graph, cast, Relation.HAS_TYPE).isEmpty());
                        assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                    }
                }
            }
        }
    }

    @Test
    void sameSpanAlternativesAreIndependentAndOnlyActualCategoryBinds() throws Exception {
        final String source = "typedef int T; int f(){sizeof(T); { int T; sizeof(T); } return sizeof(T);}";
        for (final var config : List.of(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build(),
            ParserConfiguration.builder(Language.CPP03).build())) {
            try (var parser = new Parser(config)) {
                final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(source));
                final var unit = (TranslationUnit) graph.root();
                final var alias = ((Declaration) unit.declarations().getFirst()).declarators().getFirst();
                final var body = unit.functions().getFirst().body().statements();
                final var inner = ((Block) body.get(1)).statements();
                final var local = ((Declaration) inner.getFirst()).declarators().getFirst();
                final Node first = expression(body.getFirst()), second = expression(inner.getLast()),
                    last = ((Return) body.getLast()).expression().orElseThrow();
                if (config.analysisMode() == ParserConfiguration.AnalysisMode.SYNTAX_ONLY) {
                    for (final Node node : List.of(first, second, last)) {
                        final var choice = assertInstanceOf(AmbiguousSizeof.class, node);
                        assertEquals("sizeof(T)", text(source, choice));
                        assertEquals(choice.fragment(), choice.typeAlternative().fragment());
                        assertEquals(choice.fragment(), choice.expressionAlternative().fragment());
                        assertNotSame(choice.typeAlternative().typeId().orElseThrow().typeIdentifier().orElseThrow(),
                            ((Grouping) choice.expressionAlternative().expression().orElseThrow()).expression());
                        assertSame(choice, graph.parent(choice.typeAlternative()).orElseThrow());
                        assertSame(choice, graph.parent(choice.expressionAlternative()).orElseThrow());
                        assertTrue(graph.edges(choice).isEmpty());
                    }
                } else {
                    assertTypeBinding(graph, (Sizeof) first, alias);
                    assertTypeBinding(graph, (Sizeof) last, alias);
                    assertValueBinding(graph, (Sizeof) second, local);
                    for (final Node node : List.of(first, second, last)) {
                        assertEquals(BigInteger.valueOf(4), graph.property(node, Properties.UNSIGNED_CONSTANT_VALUE).orElseThrow());
                    }
                }
            }
        }
    }

    @Test
    void declarationsAndParametersUseActualBoundaryBeforeAndAfterTheirName() throws Exception {
        final String source = """
            typedef int T;
            unsigned long global=sizeof(T);
            int f(){ int T[sizeof(T)]; return sizeof(T); }
            int g(){ int T=sizeof(T), n=sizeof(T); return sizeof(T); }
            int h(int T, int a[sizeof(T)]) { return sizeof(T); }
            int k(int T[sizeof(T)]) { return 0; }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(source));
            final var unit = (TranslationUnit) graph.root();
            final var alias = ((Declaration) unit.declarations().getFirst()).declarators().getFirst();
            final var global = ((Declaration) unit.declarations().get(1)).declarators().getFirst();
            assertTypeBinding(graph, (Sizeof) global.initializer().orElseThrow(), alias);
            final var f = unit.functions().getFirst();
            final var local = ((Declaration) f.body().statements().getFirst()).declarators().getFirst();
            assertTypeBinding(graph, (Sizeof) local.arrays().getFirst().bound().orElseThrow(), alias);
            assertValueBinding(graph, (Sizeof) ((Return) f.body().statements().getLast()).expression().orElseThrow(), local);
            final var g = unit.functions().get(1);
            final var items = ((Declaration) g.body().statements().getFirst()).declarators();
            for (final var item : items) assertValueBinding(graph, (Sizeof) item.initializer().orElseThrow(), items.getFirst());
            final var h = unit.functions().get(2);
            final var hBound = h.parameters().getLast().declarator().orElseThrow().arrays().getFirst().bound().orElseThrow();
            assertValueBinding(graph, (Sizeof) hBound, h.parameters().getFirst());
            final var k = unit.functions().getLast();
            final var kBound = k.parameters().getFirst().declarator().orElseThrow().arrays().getFirst().bound().orElseThrow();
            assertTypeBinding(graph, (Sizeof) kBound, alias);
        }
    }

    @Test
    void controlledClausesAndNestedReplacementsPreserveChosenChildren() throws Exception {
        final String source = """
            typedef int T;
            int f(int *p) {
                T*x=0;
                if (T*y=p) { sizeof(T); sizeof(y); } else { sizeof(T); }
                for (int T=sizeof(T); sizeof(T); sizeof(T)) { sizeof(T); }
                while (sizeof(T)) { sizeof(T); }
                switch (sizeof(T)) { case sizeof(T): return sizeof(sizeof(T)); }
                return sizeof(T);
            }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(source));
            final var unit = (TranslationUnit) graph.root();
            final var alias = ((Declaration) unit.declarations().getFirst()).declarators().getFirst();
            final var body = unit.functions().getFirst().body().statements();
            final var branch = (com.kniazkov.cpg.tree.If) body.get(1);
            assertTrue(branch.conditionDeclaration().isPresent());
            final var controlled = ((Block) branch.thenBranch()).statements();
            assertTypeBinding(graph, (Sizeof) expression(controlled.getFirst()), alias);
            assertValueBinding(graph, (Sizeof) expression(controlled.getLast()), branch.conditionDeclaration().orElseThrow().declarators().getFirst());
            final var loop = (For) body.get(2);
            final var local = ((Declaration) loop.initializer().orElseThrow()).declarators().getFirst();
            for (final var size : List.of((Sizeof) local.initializer().orElseThrow(), (Sizeof) loop.condition().orElseThrow(),
                (Sizeof) loop.step().orElseThrow(), (Sizeof) expression(((Block) loop.body()).statements().getFirst()))) {
                assertValueBinding(graph, size, local);
            }
            final var wh = (com.kniazkov.cpg.tree.While) body.get(3);
            assertTypeBinding(graph, (Sizeof) wh.conditionExpression().orElseThrow(), alias);
            final var sw = (com.kniazkov.cpg.tree.Switch) body.get(4);
            final var label = (com.kniazkov.cpg.tree.CaseLabel) ((Block) sw.body()).statements().getFirst();
            assertTypeBinding(graph, (Sizeof) label.expression(), alias);
            final var outer = (Sizeof) ((Return) label.body()).expression().orElseThrow();
            final var nested = (Sizeof) ((Grouping) outer.expression().orElseThrow()).expression();
            assertTypeBinding(graph, nested, alias);
            assertTypeBinding(graph, (Sizeof) ((Return) body.getLast()).expression().orElseThrow(), alias);
            assertTrue(graph.treeNodes().stream().noneMatch(AmbiguousSizeof.class::isInstance));
        }
    }

    @Test
    void unknownAndProvedInvalidTypeNeverInventValueFallbackOrExecution() throws Exception {
        final String source = "typedef int T; int f(){sizeof(T[0]); sizeof(Missing*); return sizeof(U);}";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(source));
            final var body = ((TranslationUnit) graph.root()).functions().getFirst().body().statements();
            final var invalid = assertInstanceOf(Sizeof.class, expression(body.getFirst()));
            assertTrue(invalid.typeId().isPresent());
            assertTrue(invalid.expression().isEmpty());
            assertTrue(graph.property(invalid, Properties.UNSIGNED_CONSTANT_VALUE).isEmpty());
            final var reports = DiagnosticCollector.collect(graph);
            assertEquals(1, reports.size());
            assertEquals("type.invalidArrayBound", reports.getFirst().code());
            final var definiteUnknown = assertInstanceOf(Sizeof.class, expression(body.get(1)));
            assertTrue(definiteUnknown.typeId().isPresent());
            assertTrue(DirectiveLifecycleChecks.targets(graph, definiteUnknown.typeId().orElseThrow(), Relation.HAS_TYPE).isEmpty());
            final var unknown = assertInstanceOf(AmbiguousSizeof.class, ((Return) body.getLast()).expression().orElseThrow());
            assertTrue(graph.edges(unknown).isEmpty());
            assertTrue(graph.edges(unknown.typeAlternative().typeId().orElseThrow().typeIdentifier().orElseThrow()).isEmpty());
            assertTrue(graph.edges(unknown.expressionAlternative()).isEmpty());
            assertTrue(graph.property(unknown, Properties.UNSIGNED_CONSTANT_VALUE).isEmpty());
            final var independent = parser.parse("int f(){return sizeof(U);}");
            final var choice = (AmbiguousSizeof) DirectiveLifecycleChecks.expression(independent, "f");
            assertTrue(independent.incoming(choice, Relation.CFG_NEXT).isEmpty());
        }
    }

    @Test
    void includesMacroOriginsCrossSourceAndMissingHeaderRemainHonest() throws Exception {
        final var configuration = ParserConfiguration.builder(Language.CPP03)
            .sourceProvider(SourceProvider.inMemory(Map.of("types.h", "typedef int T;\n",
                "prefix.h", "sizeof(T\n"))).build();
        try (var parser = new Parser(configuration)) {
            final String known = "#include \"types.h\"\n#define TY T\nint f(){return sizeof(TY);}";
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("main.cpp", known)));
            final var unit = (TranslationUnit) graph.root();
            final var alias = ((Declaration) unit.declarations().getFirst()).declarators().getFirst();
            final var size = (Sizeof) DirectiveLifecycleChecks.expression(graph, "f");
            final var name = size.typeId().orElseThrow().typeIdentifier().orElseThrow();
            assertEquals("TY", text(known, name));
            assertEquals("types.h", alias.fragment().orElseThrow().source().name());
            assertEquals(1, DirectiveLifecycleChecks.targets(graph, name, Relation.HAS_MACRO_EXPANSION).size());
            assertTypeBinding(graph, size, alias);
            for (final String unknown : List.of("int f(){return sizeof(T);}\n#include \"types.h\"\n",
                "#include \"missing.h\"\nint f(){return sizeof(T);}")) {
                final var partial = parser.parse(new StringSource("main.cpp", unknown));
                assertInstanceOf(AmbiguousSizeof.class, DirectiveLifecycleChecks.expression(partial, "f"));
                assertEquals(unknown.contains("missing.h") ? 1 : 0, DiagnosticCollector.collect(partial).size());
            }
            final var crossing = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("main.cpp",
                "#include \"types.h\"\nint f(){return\n#include \"prefix.h\"\n)+1;}")));
            final var addition = assertInstanceOf(Addition.class, DirectiveLifecycleChecks.expression(crossing, "f"));
            final var mixed = assertInstanceOf(Sizeof.class, addition.left());
            assertTrue(mixed.fragment().isEmpty());
            assertTrue(addition.fragment().isEmpty());
            assertEquals("prefix.h", mixed.typeId().orElseThrow().typeIdentifier().orElseThrow().fragment().orElseThrow().source().name());
        }
    }

    @Test
    void differingPostfixExtentIsNotTruncatedAndRawRecoveryHasNoInventedOrdinal() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final String source = "int *T; int f(){return sizeof(T)[1];}";
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(source));
            final var size = (Sizeof) DirectiveLifecycleChecks.expression(graph, "f");
            assertEquals("sizeof(T)[1]", text(source, size));
            assertInstanceOf(Subscript.class, size.expression().orElseThrow());
            assertEquals(BigInteger.valueOf(4), graph.property(size, Properties.UNSIGNED_CONSTANT_VALUE).orElseThrow());
            final var divergent = parser.parse("typedef int T; int f(){return sizeof(T)[1];}");
            final var unresolved = (Sizeof) DirectiveLifecycleChecks.expression(divergent, "f");
            final var postfix = (Subscript) unresolved.expression().orElseThrow();
            final var name = (Variable) ((Grouping) postfix.left()).expression();
            assertTrue(DirectiveLifecycleChecks.targets(divergent, name, Relation.REFERS_TO).isEmpty());
            assertTrue(divergent.property(unresolved, Properties.UNSIGNED_CONSTANT_VALUE).isEmpty());

            final var raw = parser.parse("#define F(x) 1\nint T; int f(){return F(sizeof(T),2);}");
            final var rawSizes = raw.treeNodes().stream().filter(Sizeof.class::isInstance).map(Sizeof.class::cast).toList();
            assertEquals(1, rawSizes.size());
            final var rawName = (Variable) ((Grouping) rawSizes.getFirst().expression().orElseThrow()).expression();
            assertTrue(rawName.property(Properties.TOKEN_ORDINAL).isEmpty());
            assertTrue(raw.treeNodes().stream().noneMatch(AmbiguousSizeof.class::isInstance));
        }
    }

    @Test
    void nestedSizeofInsideCommittedAlternativesAndConstructorInitializerIsRetained() throws Exception {
        final String source = """
            typedef int T;
            class C { int n; C(int T):n(sizeof(T)){} };
            int f(int *p){ T*x=p+sizeof(T); if(T*y=p+sizeof(T)) return sizeof(y); return 0; }
            int g(int T,int x){T*x=sizeof(T); return 0;}
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(source));
            final var unit = (TranslationUnit) graph.root();
            final var alias = ((Declaration) unit.declarations().getFirst()).declarators().getFirst();
            final var ctor = (com.kniazkov.cpg.tree.Constructor) unit.classes().getFirst().members().getLast();
            assertValueBinding(graph, (Sizeof) ctor.initializers().getFirst().arguments().getFirst(), ctor.parameters().getFirst());
            final var f = unit.functions().getFirst().body().statements();
            final var declared = ((Declaration) f.getFirst()).declarators().getFirst();
            assertTypeBinding(graph, (Sizeof) ((Addition) declared.initializer().orElseThrow()).right(), alias);
            final var condition = ((com.kniazkov.cpg.tree.If) f.get(1)).conditionDeclaration().orElseThrow().declarators().getFirst();
            assertTypeBinding(graph, (Sizeof) ((Addition) condition.initializer().orElseThrow()).right(), alias);
            final var g = unit.functions().getLast();
            final var assign = (com.kniazkov.cpg.tree.Assignment) expression(g.body().statements().getFirst());
            assertValueBinding(graph, (Sizeof) assign.right(), g.parameters().getFirst());
            assertTrue(graph.treeNodes().stream().noneMatch(AmbiguousSizeof.class::isInstance));
        }
    }

    @Test
    void conflictingAliasesAndUnknownAlternativeCallsRemainUnexecuted() throws Exception {
        final String source = "typedef int T; typedef double T; int g(){return 1;} int f(){sizeof(T); sizeof(U[g()]); return g();}";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(source));
            final var unit = (TranslationUnit) graph.root();
            final var body = unit.functions().getLast().body().statements();
            final var selected = (Sizeof) expression(body.getFirst());
            assertTrue(selected.typeId().isPresent());
            assertTrue(DirectiveLifecycleChecks.targets(graph, selected.typeId().orElseThrow().typeIdentifier().orElseThrow(), Relation.REFERS_TO).isEmpty());
            assertTrue(graph.property(selected, Properties.UNSIGNED_CONSTANT_VALUE).isEmpty());
            final var unknown = (AmbiguousSizeof) expression(body.get(1));
            final var calls = graph.treeNodes().stream().filter(com.kniazkov.cpg.tree.NamedCall.class::isInstance)
                .map(com.kniazkov.cpg.tree.NamedCall.class::cast).toList();
            final var real = ((Return) body.getLast()).expression().orElseThrow();
            assertEquals(3, calls.size());
            for (final var call : calls) {
                if (call == real) {
                    assertEquals(List.of(unit.functions().getFirst()), DirectiveLifecycleChecks.targets(graph, call, Relation.CALLS));
                } else {
                    assertTrue(DirectiveLifecycleChecks.targets(graph, call, Relation.CALLS).isEmpty());
                    assertTrue(graph.edges(call).stream().noneMatch(e -> e.relation().isDataFlow() || e.relation().name().startsWith("CFG_")));
                }
            }
            assertTrue(graph.edges(unknown).isEmpty());
            assertEquals(1, DiagnosticCollector.collect(graph).size());
        }
    }

    @Test
    void exactRecoveryAndAlternativeBuilderKeepLegacySizeofSchema() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final String source = "typedef int T; int f(){sizeof(T x); return 2;} int g(){return 3;}";
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(source));
            final var reports = DiagnosticCollector.collect(graph);
            assertEquals(1, reports.size());
            assertEquals("expectedToken", reports.getFirst().code());
            assertEquals(List.of("RIGHT_PAREN", "IDENTIFIER"), reports.getFirst().parameters());
            assertEquals("x", text(source, reports.getFirst()));
            final var f = ((TranslationUnit) graph.root()).functions().getFirst();
            assertEquals(2, ((com.kniazkov.cpg.tree.IntegerLiteral) ((Return) f.body().statements().getLast()).expression().orElseThrow()).value());
            assertEquals(3, DirectiveLifecycleChecks.value(graph, "g").value());
        }
        try (var syntax = new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build())) {
            final var graph = syntax.parse("int f(){return sizeof(T);}");
            final var choice = (AmbiguousSizeof) DirectiveLifecycleChecks.expression(graph, "f");
            final var builder = AmbiguousSizeof.TYPE.builder();
            builder.setFragment(choice.fragment().orElseThrow());
            assertTrue(builder.setChildren(Identifiers.TYPE_ALTERNATIVE, List.of(choice.typeAlternative())));
            assertFalse(builder.valid());
            assertFalse(builder.setChildren(Identifiers.EXPRESSION_ALTERNATIVE, List.of(choice.typeAlternative())));
            assertTrue(builder.setChildren(Identifiers.EXPRESSION_ALTERNATIVE, List.of(choice.expressionAlternative())));
            assertTrue(builder.valid());
            final var clone = com.kniazkov.cpg.algorithms.TreeCloner.clone(choice);
            assertInstanceOf(AmbiguousSizeof.class, clone);
            assertNotSame(choice, clone);
            final var legacy = DirectiveLifecycleChecks.roundTrip(Graph.builder().setRoot(choice.expressionAlternative()).create());
            assertTrue(((Sizeof) legacy.root()).expression().isPresent());
            assertTrue(((Sizeof) legacy.root()).typeId().isEmpty());
        }
    }

    private static void assertTypeBinding(final Graph graph, final Sizeof size, final Node declaration) {
        final var id = size.typeId().orElseThrow().typeIdentifier().orElseThrow();
        assertEquals(List.of(declaration), DirectiveLifecycleChecks.targets(graph, id, Relation.REFERS_TO));
        assertTrue(size.expression().isEmpty());
    }

    private static void assertValueBinding(final Graph graph, final Sizeof size, final Node declaration) {
        final var name = assertInstanceOf(Variable.class, ((Grouping) size.expression().orElseThrow()).expression());
        assertEquals(List.of(declaration), DirectiveLifecycleChecks.targets(graph, name, Relation.REFERS_TO));
        assertTrue(size.typeId().isEmpty());
    }

    private static Node expression(final Node node) {
        return ((ExpressionStatement) node).expression().orElseThrow();
    }

    private static String text(final String source, final Node node) {
        return CppMacroArgumentCountStatementTest.text(source, node);
    }
}
