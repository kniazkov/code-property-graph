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
import com.kniazkov.cpg.tree.ErrorExpression;
import com.kniazkov.cpg.tree.Diagnostic;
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
import com.kniazkov.cpg.tree.cpp.DivergentSizeof;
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
            final String typed = "typedef int T; int f(){return sizeof(T)[1];}";
            final var divergent = DirectiveLifecycleChecks.roundTrip(parser.parse(typed));
            final var invalid = assertInstanceOf(ErrorExpression.class, DirectiveLifecycleChecks.expression(divergent, "f"));
            assertEquals("sizeof(T)[1]", text(typed, invalid));
            assertEquals(List.of("[", "1", "]"), invalid.parameters());
            final var suffixRange = invalid.recoveryRange().orElseThrow();
            assertEquals("[1]", typed.substring(suffixRange.begin().offset(), suffixRange.end().offset()));
            assertEquals("[", typed.substring(invalid.diagnosticFragment().orElseThrow().begin().offset(),
                invalid.diagnosticFragment().orElseThrow().end().offset()));
            final var prefix = assertInstanceOf(Sizeof.class, invalid.children("recoveredArgument").getFirst());
            assertEquals("sizeof(T)", text(typed, prefix));
            final var alias = ((Declaration) ((TranslationUnit) divergent.root()).declarations().getFirst()).declarators().getFirst();
            assertTypeBinding(divergent, prefix, alias);
            assertEquals(BigInteger.valueOf(4), divergent.property(prefix, Properties.UNSIGNED_CONSTANT_VALUE).orElseThrow());
            assertNoExecutionOrValue(divergent, invalid);
            final var diagnostic = DiagnosticCollector.collect(divergent).getFirst();
            assertEquals("syntax.sizeofTypePostfix", diagnostic.code());
            assertEquals(Diagnostic.Phase.SYNTAX, diagnostic.phase());
            assertEquals("[", text(typed, diagnostic));
            assertTrue(com.kniazkov.cpg.analysis.DiagnosticMessages.forLocale(java.util.Locale.ENGLISH)
                .format(diagnostic).contains("Invalid operator ["));
            assertTrue(com.kniazkov.cpg.analysis.DiagnosticMessages.forLocale(java.util.Locale.forLanguageTag("ru"))
                .format(diagnostic).contains("Недопустимый оператор ["));
            assertEquals(1, DiagnosticCollector.collect(divergent).size());

            final var raw = parser.parse("#define F(x) 1\nint T; int f(){return F(sizeof(T),2);}");
            final var rawSizes = raw.treeNodes().stream().filter(Sizeof.class::isInstance).map(Sizeof.class::cast).toList();
            assertEquals(1, rawSizes.size());
            final var rawName = (Variable) ((Grouping) rawSizes.getFirst().expression().orElseThrow()).expression();
            assertTrue(rawName.property(Properties.TOKEN_ORDINAL).isEmpty());
            assertTrue(raw.treeNodes().stream().noneMatch(AmbiguousSizeof.class::isInstance));
            final var legacy = new ErrorExpression(null, "missing", List.of());
            final var old = assertInstanceOf(ErrorExpression.class,
                DirectiveLifecycleChecks.roundTrip(Graph.builder().setRoot(legacy).create()).root());
            assertTrue(old.recoveryRange().isEmpty());
            assertTrue(old.children(Identifiers.ERROR_LOCATION).isEmpty());
            assertTrue(old.children(Identifiers.RECOVERY_RANGE).isEmpty());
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


    @Test
    void divergentUnknownAndSyntaxOnlyKeepBothExactIndependentParses() throws Exception {
        final String source = "typedef int T; int f(){return sizeof(T)[1]+2;} int g(){return sizeof(U)[1];}";
        for (final var config : List.of(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build(),
            ParserConfiguration.builder(Language.CPP03).build())) {
            try (var parser = new Parser(config)) {
                final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(source));
                final var choice = assertInstanceOf(DivergentSizeof.class, DirectiveLifecycleChecks.expression(graph, "g"));
                assertEquals("sizeof(U)[1]", text(source, choice));
                assertEquals(choice.fragment(), choice.typeAlternative().fragment());
                assertEquals(choice.fragment(), choice.expressionAlternative().fragment());
                assertEquals("sizeof(U)", text(source, choice.typePrefix()));
                assertEquals(List.of("[", "1", "]"), choice.typeAlternative().parameters());
                final var postfix = assertInstanceOf(Subscript.class, choice.expressionAlternative().expression().orElseThrow());
                final var name = assertInstanceOf(Variable.class, ((Grouping) postfix.left()).expression());
                final var typeName = choice.typePrefix().typeId().orElseThrow().typeIdentifier().orElseThrow();
                assertNotSame(name, typeName);
                assertSame(choice.typeAlternative(), graph.parent(choice.typePrefix()).orElseThrow());
                assertSame(choice, graph.parent(choice.expressionAlternative()).orElseThrow());
                for (final var node : List.of(choice, choice.typeAlternative(), choice.typePrefix(),
                    choice.expressionAlternative(), name, typeName, postfix)) {
                    assertNoExecutionOrValue(graph, node);
                    assertTrue(DirectiveLifecycleChecks.targets(graph, node, Relation.REFERS_TO).isEmpty());
                }
                final var addition = assertInstanceOf(Addition.class, DirectiveLifecycleChecks.expression(graph, "f"));
                assertEquals("sizeof(T)[1]+2", text(source, addition));
                assertEquals("2", text(source, addition.right()));
                if (config.analysisMode() == ParserConfiguration.AnalysisMode.SYNTAX_ONLY) {
                    assertInstanceOf(DivergentSizeof.class, addition.left());
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                } else {
                    assertInstanceOf(ErrorExpression.class, addition.left());
                    assertEquals(1, DiagnosticCollector.collect(graph).size());
                }
                final var builder = DivergentSizeof.TYPE.builder();
                builder.setFragment(choice.fragment().orElseThrow());
                assertFalse(builder.setChildren(Identifiers.TYPE_ALTERNATIVE, List.of(choice.typePrefix())));
                assertTrue(builder.setChildren(Identifiers.TYPE_ALTERNATIVE, List.of(choice.typeAlternative())));
                assertFalse(builder.valid());
                assertFalse(builder.setChildren(Identifiers.EXPRESSION_ALTERNATIVE, List.of(choice.typePrefix())));
                assertTrue(builder.setChildren(Identifiers.EXPRESSION_ALTERNATIVE, List.of(choice.expressionAlternative())));
                assertTrue(builder.valid());
                final var copy = assertInstanceOf(DivergentSizeof.class, com.kniazkov.cpg.algorithms.TreeCloner.clone(choice));
                assertNotSame(choice.typePrefix(), copy.typePrefix());
                assertEquals(choice.typeAlternative().diagnosticFragment(), copy.typeAlternative().diagnosticFragment());
                assertEquals(choice.typeAlternative().recoveryRange(), copy.typeAlternative().recoveryRange());
                final var unlocated = new ErrorExpression(choice.fragment().orElseThrow(), choice.typeAlternative().code(),
                    choice.typeAlternative().parameters(), List.of(choice.typePrefix()));
                assertTrue(builder.setChildren(Identifiers.TYPE_ALTERNATIVE, List.of(unlocated)));
                assertFalse(builder.valid());
                final var errorBuilder = ErrorExpression.TYPE.builder();
                assertTrue(errorBuilder.setProperty(Properties.ERROR_CODE, choice.typeAlternative().code()));
                assertTrue(errorBuilder.setChildren(Identifiers.RECOVERY_RANGE,
                    choice.typeAlternative().children(Identifiers.RECOVERY_RANGE)));
                assertFalse(errorBuilder.valid());
                assertTrue(errorBuilder.setChildren(Identifiers.ERROR_LOCATION,
                    choice.typeAlternative().children(Identifiers.ERROR_LOCATION)));
                assertTrue(errorBuilder.valid());
                final var range = choice.typeAlternative().recoveryRange().orElseThrow();
                final var wrongSource = new com.kniazkov.cpg.tree.MetadataSource("wrong.cpp");
                final var wrongName = new com.kniazkov.cpg.tree.ErrorLocation(
                    new com.kniazkov.cpg.tree.Fragment(wrongSource, range.begin(), range.end()));
                assertTrue(errorBuilder.setChildren(Identifiers.RECOVERY_RANGE, List.of(wrongName)));
                assertFalse(errorBuilder.valid());
                final var wrongStart = new com.kniazkov.cpg.tree.ErrorLocation(
                    new com.kniazkov.cpg.tree.Fragment(range.source(), range.end(), range.end()));
                assertTrue(errorBuilder.setChildren(Identifiers.RECOVERY_RANGE, List.of(wrongStart)));
                assertFalse(errorBuilder.valid());
                final var tooShort = new com.kniazkov.cpg.tree.ErrorLocation(
                    new com.kniazkov.cpg.tree.Fragment(range.source(), range.begin(), range.begin()));
                assertTrue(errorBuilder.setChildren(Identifiers.RECOVERY_RANGE, List.of(tooShort)));
                assertFalse(errorBuilder.valid());
            }
        }
    }

    @Test
    void divergentProvedCategoriesPreserveNestedSuffixAndFollowingExpressions() throws Exception {
        final String source = """
            typedef int T;
            int g(){return 1;}
            int bad(){sizeof(sizeof(T)[g()]); sizeof(T)[1]+2; return g();}
            int good(int *T){sizeof(T)[g()]+2; return sizeof(T)[1];}
            int unknown(){sizeof(U)[g()]; return g();}
            """;
        for (final var config : List.of(ParserConfiguration.builder(Language.CPP03).build(),
            ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.HAS_TYPE, AnalysisResult.REFERS_TO, AnalysisResult.CONSTANTS).build())) {
            try (var parser = new Parser(config)) {
                final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(source));
                final var unit = (TranslationUnit) graph.root();
                final var bad = unit.functions().get(1).body().statements();
                final var outer = assertInstanceOf(Sizeof.class, expression(bad.getFirst()));
                final var error = assertInstanceOf(ErrorExpression.class, ((Grouping) outer.expression().orElseThrow()).expression());
                assertEquals(List.of("[", "g", "(", ")", "]"), error.parameters());
                assertEquals("sizeof(sizeof(T)[g()])", text(source, outer));
                assertEquals("sizeof(T)[g()]", text(source, error));
                assertTrue(graph.property(outer, Properties.UNSIGNED_CONSTANT_VALUE).isEmpty());
                final var added = assertInstanceOf(Addition.class, expression(bad.get(1)));
                assertInstanceOf(ErrorExpression.class, added.left());
                assertEquals("2", text(source, added.right()));
                final var good = unit.functions().get(2);
                final var value = assertInstanceOf(Sizeof.class, ((Addition) expression(good.body().statements().getFirst())).left());
                final var subscript = assertInstanceOf(Subscript.class, value.expression().orElseThrow());
                final var variable = assertInstanceOf(Variable.class, ((Grouping) subscript.left()).expression());
                assertEquals(List.of(good.parameters().getFirst()), DirectiveLifecycleChecks.targets(graph, variable, Relation.REFERS_TO));
                assertEquals(BigInteger.valueOf(4), graph.property(value, Properties.UNSIGNED_CONSTANT_VALUE).orElseThrow());
                assertTrue(DirectiveLifecycleChecks.targets(graph, subscript.right(), Relation.CALLS).isEmpty());
                final var unknown = assertInstanceOf(DivergentSizeof.class, expression(unit.functions().get(3).body().statements().getFirst()));
                final var unknownCall = ((Subscript) unknown.expressionAlternative().expression().orElseThrow()).right();
                assertTrue(DirectiveLifecycleChecks.targets(graph, unknownCall, Relation.CALLS).isEmpty());
                assertTrue(DirectiveLifecycleChecks.targets(graph, unknownCall, Relation.HAS_TYPE).isEmpty());
                assertNoExecutionOrValue(graph, unknown);
                if (config.analysisMode() == ParserConfiguration.AnalysisMode.FULL) {
                    for (final int function : List.of(1, 3)) {
                        final var actual = ((Return) unit.functions().get(function).body().statements().getLast()).expression().orElseThrow();
                        assertEquals(List.of(unit.functions().getFirst()), DirectiveLifecycleChecks.targets(graph, actual, Relation.CALLS));
                    }
                }
                assertEquals(2L, DiagnosticCollector.collect(graph).stream()
                    .filter(d -> d.code().equals("syntax.sizeofTypePostfix")).count());
            }
        }
    }

    @Test
    void divergentMacroAndHeaderKeepActualFirstSuffixLocation() throws Exception {
        final var configuration = ParserConfiguration.builder(Language.CPP03)
            .sourceProvider(SourceProvider.inMemory(Map.of("types.h", "typedef int T;\n", "suffix.h", "[1]\n", "index.h", "1\n"))).build();
        try (var parser = new Parser(configuration)) {
            final String source = "#include \"types.h\"\n#define TY T\n#define POST [1]\nint f(){return sizeof(TY) POST+2;}\n"
                + "int h(){return sizeof(T)\n#include \"suffix.h\"\n+3;}\n"
                + "int mixed(){return sizeof(T)[\n#include \"index.h\"\n]+4;}\n";
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("main.cpp", source)));
            final var f = assertInstanceOf(Addition.class, DirectiveLifecycleChecks.expression(graph, "f"));
            final var macro = assertInstanceOf(ErrorExpression.class, f.left());
            final var prefix = assertInstanceOf(Sizeof.class, macro.children("recoveredArgument").getFirst());
            final var identifier = prefix.typeId().orElseThrow().typeIdentifier().orElseThrow();
            assertEquals("TY", text(source, identifier));
            assertEquals(1, DirectiveLifecycleChecks.targets(graph, identifier, Relation.HAS_MACRO_EXPANSION).size());
            final var alias = ((Declaration) ((TranslationUnit) graph.root()).declarations().getFirst()).declarators().getFirst();
            assertTypeBinding(graph, prefix, alias);
            assertEquals("POST", source.substring(macro.diagnosticFragment().orElseThrow().begin().offset(),
                macro.diagnosticFragment().orElseThrow().end().offset()));
            assertEquals(List.of("[", "1", "]"), macro.parameters());
            assertEquals(macro.diagnosticFragment(), macro.recoveryRange());
            final var h = assertInstanceOf(Addition.class, DirectiveLifecycleChecks.expression(graph, "h"));
            final var header = assertInstanceOf(ErrorExpression.class, h.left());
            assertTrue(header.fragment().isEmpty());
            assertEquals("suffix.h", header.diagnosticFragment().orElseThrow().source().name());
            final var extent = header.recoveryRange().orElseThrow();
            assertEquals("suffix.h", extent.source().name());
            // JSON retains physical coordinates and source identity, not the
            // included file's text payload. Verify against the supplied header.
            assertEquals(0, extent.begin().offset());
            assertEquals(3, extent.end().offset());
            assertEquals("[1]", "[1]\n".substring(extent.begin().offset(), extent.end().offset()));
            final var mixed = assertInstanceOf(Addition.class, DirectiveLifecycleChecks.expression(graph, "mixed"));
            final var mixedError = assertInstanceOf(ErrorExpression.class, mixed.left());
            assertEquals(List.of("[", "1", "]"), mixedError.parameters());
            assertTrue(mixedError.recoveryRange().isEmpty());
            assertEquals("main.cpp", mixedError.diagnosticFragment().orElseThrow().source().name());
            assertEquals("2", text(source, f.right()));
            assertEquals("3", text(source, h.right()));
            assertEquals("4", text(source, mixed.right()));
            assertEquals(3, DiagnosticCollector.collect(graph).size());
        }
    }

    private static void assertNoExecutionOrValue(final Graph graph, final Node node) {
        assertTrue(DirectiveLifecycleChecks.targets(graph, node, Relation.HAS_TYPE).isEmpty());
        assertTrue(graph.property(node, Properties.UNSIGNED_CONSTANT_VALUE).isEmpty());
        assertTrue(graph.edges(node).stream().noneMatch(e -> e.relation().isDataFlow() || e.relation().name().startsWith("CFG_")
            || e.relation() == Relation.CALLS));
        for (final var relation : Relation.values()) {
            if (relation.isDataFlow() || relation.name().startsWith("CFG_") || relation == Relation.CALLS) {
                assertTrue(graph.incoming(node, relation).isEmpty(), relation.name());
            }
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
