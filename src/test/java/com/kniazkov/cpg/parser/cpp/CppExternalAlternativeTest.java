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
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.Multiplication;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Project;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import com.kniazkov.cpg.tree.cpp.AmbiguousStatement;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CppExternalAlternativeTest {
    @Test
    void exactIssueAndGlobalValuesResolveOnlyTheProvenCategory() throws Exception {
        final String source = java.nio.file.Files.readString(java.nio.file.Path.of("src/test/resources/fixtures/cpp/03/lookup/external-alternative.cpp"));
        assertEquals("typedef int T; int f() { T * x; return 0; }\n", source);
        for (final var mode : List.of(ParserConfiguration.builder(Language.CPP03).build(),
            ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.REFERS_TO, AnalysisResult.HAS_TYPE).build(),
            ParserConfiguration.builder(Language.CPP03).syntaxOnly().build())) {
            try (var parser = new Parser(mode)) {
                final var original = parser.parse(source);
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var unit = (TranslationUnit) graph.root();
                    final var statement = unit.functions().getFirst().body().statements().getFirst();
                    if (mode.analysisMode() == ParserConfiguration.AnalysisMode.SYNTAX_ONLY) {
                        final var choice = assertInstanceOf(AmbiguousStatement.class, statement);
                        assertEquals("T * x;", CppMacroArgumentCountStatementTest.text(source, choice));
                        assertEquals(2, choice.alternatives().size());
                    } else {
                        final var declaration = assertInstanceOf(Declaration.class, statement);
                        final var alias = ((Declaration) unit.declarations().getFirst()).declarators().getFirst();
                        final var use = declaration.typeIdentifier().orElseThrow();
                        assertEquals("T", CppMacroArgumentCountStatementTest.text(source, use));
                        assertEquals(List.of(alias), DirectiveLifecycleChecks.targets(graph, use, Relation.REFERS_TO));
                        final var x = declaration.declarators().getFirst();
                        final var type = CppCvQualifierTest.type(graph, x);
                        assertEquals(ComputedType.Kind.POINTER, type.kind());
                        assertSame(CppCvQualifierTest.type(graph, alias), CppCvQualifierTest.element(graph, type));
                        assertEquals(1, graph.incoming(x, Relation.DECLARES).size());
                        assertTrue(graph.treeNodes().stream().noneMatch(Multiplication.class::isInstance));
                    }
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
                final var values = DirectiveLifecycleChecks.roundTrip(parser.parse("int T, x; int f() { T * x; return 0; }"));
                final var unit = (TranslationUnit) values.root();
                final var statement = unit.functions().getFirst().body().statements().getFirst();
                if (mode.analysisMode() != ParserConfiguration.AnalysisMode.SYNTAX_ONLY) {
                    final var product = assertInstanceOf(Multiplication.class,
                        assertInstanceOf(ExpressionStatement.class, statement).expression().orElseThrow());
                    final var declarations = ((Declaration) unit.declarations().getFirst()).declarators();
                    assertEquals(List.of(declarations.getFirst()), DirectiveLifecycleChecks.targets(values, product.left(), Relation.REFERS_TO));
                    assertEquals(List.of(declarations.getLast()), DirectiveLifecycleChecks.targets(values, product.right(), Relation.REFERS_TO));
                    assertTrue(values.treeNodes().stream().noneMatch(AmbiguousStatement.class::isInstance));
                }
            }
        }
    }

    @Test
    void globalOrderIncludeOrderAndIndependentTranslationUnits() throws Exception {
        final var mode = ParserConfiguration.builder(Language.CPP03)
            .sourceProvider(SourceProvider.inMemory(Map.of("type.h", "typedef int T;\n", "value.h", "int T, x;\n"))).build();
        final String f = "int f() { T * x; return 0; }\n";
        try (var parser = new Parser(mode)) {
            for (final String source : List.of("typedef int T;\n"+f, "#include \"type.h\"\n"+f, "class T {};\n"+f,
                "int T, x;\n"+f, "#include \"value.h\"\n"+f, f+"typedef int T;", f+"int T,x;",
                f+"class T {};", f+"#include \"type.h\"\n", f+"#include \"value.h\"\n", "#include \"missing.h\"\n"+f)) {
                final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("order.cpp", source)));
                final var unit = (TranslationUnit) graph.root();
                final var statement = unit.functions().getFirst().body().statements().getFirst();
                if (source.startsWith("typedef") || source.startsWith("#include \"type.h") || source.startsWith("class")) {
                    final var declaration = assertInstanceOf(Declaration.class, statement);
                    final var target = source.startsWith("class") ? unit.classes().getFirst()
                        : ((Declaration) unit.declarations().getFirst()).declarators().getFirst();
                    assertEquals(List.of(target), DirectiveLifecycleChecks.targets(graph, declaration.typeIdentifier().orElseThrow(), Relation.REFERS_TO));
                    if (source.startsWith("#include")) {
                        assertEquals("type.h", target.fragment().orElseThrow().source().name());
                        assertEquals("order.cpp", declaration.fragment().orElseThrow().source().name());
                    }
                    assertEquals(ComputedType.Kind.POINTER, CppCvQualifierTest.type(graph, declaration.declarators().getFirst()).kind());
                } else if (source.startsWith("int T") || source.startsWith("#include \"value.h")) {
                    assertInstanceOf(ExpressionStatement.class, statement);
                } else {
                    final var choice = assertInstanceOf(AmbiguousStatement.class, statement);
                    assertTrue(graph.incoming(choice.declaration().declarators().getFirst(), Relation.DECLARES).isEmpty());
                    assertTrue(DirectiveLifecycleChecks.targets(graph, choice.declaration().typeIdentifier().orElseThrow(), Relation.REFERS_TO).isEmpty());
                }
                assertEquals(source.contains("missing.h") ? 1 : 0, DiagnosticCollector.collect(graph).size());
            }
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parseProject(List.of(
                new StringSource("a.cpp", "typedef int T;\n"+f), new StringSource("b.cpp", f))));
            final var project = (Project) graph.root();
            assertInstanceOf(Declaration.class, project.translationUnits().getFirst().functions().getFirst().body().statements().getFirst());
            assertInstanceOf(AmbiguousStatement.class, project.translationUnits().getLast().functions().getFirst().body().statements().getFirst());
        }
    }

    @Test
    void nearestCategoriesAndUnresolvedPotentialNamesDoNotLeak() throws Exception {
        final String source = """
            typedef int T;
            int x, y;
            int f(int T) { T*x; return x; }
            int g() { T*x; { int T; T*x; } return 0; }
            int h() { int T; typedef int T; T*x; return 0; }
            int r() { x; Missing*x; x; y; return 0; }
            int s() { { Missing*x; x; } return x; }
            int t() { Missing*T; T n; return 0; }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(source));
            final var unit = (TranslationUnit) graph.root();
            final var vars = ((Declaration) unit.declarations().get(1)).declarators();
            final var f = unit.functions().getFirst();
            final var product = (Multiplication) ((ExpressionStatement) f.body().statements().getFirst()).expression().orElseThrow();
            assertEquals(List.of(f.parameters().getFirst()), DirectiveLifecycleChecks.targets(graph, product.left(), Relation.REFERS_TO));
            assertEquals(List.of(vars.getFirst()), DirectiveLifecycleChecks.targets(graph, product.right(), Relation.REFERS_TO));
            final var g = unit.functions().get(1);
            assertInstanceOf(Declaration.class, g.body().statements().getFirst());
            assertInstanceOf(ExpressionStatement.class, ((Block) g.body().statements().get(1)).statements().getLast());
            assertInstanceOf(AmbiguousStatement.class, unit.functions().get(2).body().statements().get(2));
            final var r = unit.functions().get(3).body().statements();
            assertEquals(List.of(vars.getFirst()), DirectiveLifecycleChecks.targets(graph, expression(r.getFirst()), Relation.REFERS_TO));
            assertInstanceOf(AmbiguousStatement.class, r.get(1));
            assertTrue(DirectiveLifecycleChecks.targets(graph, expression(r.get(2)), Relation.REFERS_TO).isEmpty());
            assertEquals(List.of(vars.getLast()), DirectiveLifecycleChecks.targets(graph, expression(r.get(3)), Relation.REFERS_TO));
            final var s = unit.functions().get(4).body().statements();
            assertTrue(DirectiveLifecycleChecks.targets(graph, expression(((Block) s.getFirst()).statements().getLast()), Relation.REFERS_TO).isEmpty());
            assertEquals(List.of(vars.getFirst()), DirectiveLifecycleChecks.targets(graph, ((Return) s.getLast()).expression().orElseThrow(), Relation.REFERS_TO));
            final var t = unit.functions().get(5).body().statements();
            assertInstanceOf(AmbiguousStatement.class, t.getFirst());
            final var named = (Declaration) t.get(1);
            assertTrue(DirectiveLifecycleChecks.targets(graph, named.typeIdentifier().orElseThrow(), Relation.REFERS_TO).isEmpty());
            assertTrue(DirectiveLifecycleChecks.targets(graph, named.declarators().getFirst(), Relation.HAS_TYPE).isEmpty());
        }
    }

    @Test
    void legacyOrderAndRecoveryDoNotInventContext() throws Exception {
        final String source = "typedef int T; int f() { T*x; return 0; }";
        try (var syntax = new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build());
             var parser = new Parser(Language.CPP03)) {
            final var unit = (TranslationUnit) syntax.parse(source).root();
            final var builder = new TranslationUnit.TranslationUnitBuilder();
            builder.setDeclarations(unit.declarations());
            assertTrue(builder.setProperty(com.kniazkov.cpg.tree.Properties.DECLARATION_SEQUENCE_KNOWN, false));
            final var legacy = DirectiveLifecycleChecks.roundTrip(Graph.builder().setRoot(builder.create()).create());
            final var preserved = com.kniazkov.cpg.analysis.CppAlternativeResolver.resolve(legacy);
            assertSame(legacy, preserved);
            assertInstanceOf(AmbiguousStatement.class, ((TranslationUnit) preserved.root()).functions().getFirst().body().statements().getFirst());

            final var recovered = parser.parse("typedef int T; int f() { T*x; int broken = ; T*y; return 0; }");
            final var statements = ((TranslationUnit) recovered.root()).functions().getFirst().body().statements();
            assertInstanceOf(Declaration.class, statements.getFirst());
            assertInstanceOf(Declaration.class, statements.get(2));
            assertInstanceOf(Return.class, statements.getLast());
            assertEquals(1, DiagnosticCollector.collect(recovered).size());
        }
    }

    @Test
    void sameCategoryDoesNotImplyAUniqueTarget() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final String source = "typedef int T; typedef double T; int f(){T*x; return 0;}";
            final var graph = parser.parse(source);
            final var use = assertInstanceOf(Declaration.class, ((TranslationUnit) graph.root()).functions().getFirst().body().statements().getFirst());
            assertTrue(DirectiveLifecycleChecks.targets(graph, use.typeIdentifier().orElseThrow(), Relation.REFERS_TO).isEmpty());
            assertTrue(DirectiveLifecycleChecks.targets(graph, use.declarators().getFirst(), Relation.HAS_TYPE).isEmpty());
            final var compatible = parser.parse("typedef int T; typedef int T; int f(){T*x; return 0;}");
            final var unit = (TranslationUnit) compatible.root();
            final var alias = ((Declaration) unit.declarations().getFirst()).declarators().getFirst();
            final var declaration = (Declaration) unit.functions().getFirst().body().statements().getFirst();
            assertEquals(List.of(alias), DirectiveLifecycleChecks.targets(compatible, declaration.typeIdentifier().orElseThrow(), Relation.REFERS_TO));
            assertEquals(ComputedType.Kind.POINTER, CppCvQualifierTest.type(compatible, declaration.declarators().getFirst()).kind());
        }
    }

    @Test
    void constructorsAndSupportedCompleteClassValueLookupUseActualEnclosingScope() throws Exception {
        final String source = """
            typedef int T;
            class C { C() { T*x; } void f() { K*x; } typedef int K; };
            class D { void f() { T*x; } int T,x; };
            class E { typedef int K; void f() { K*x; } };
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(source));
            final var unit = (TranslationUnit) graph.root();
            final var alias = ((Declaration) unit.declarations().getFirst()).declarators().getFirst();
            final var c = unit.classes().getFirst();
            final var ctor = (com.kniazkov.cpg.tree.Constructor) c.members().getFirst();
            final var decl = assertInstanceOf(Declaration.class, ctor.body().statements().getFirst());
            assertEquals(List.of(alias), DirectiveLifecycleChecks.targets(graph, decl.typeIdentifier().orElseThrow(), Relation.REFERS_TO));
            final var late = (com.kniazkov.cpg.tree.Function) c.members().get(1);
            assertInstanceOf(AmbiguousStatement.class, late.body().statements().getFirst());
            final var d = unit.classes().get(1);
            final var method = (com.kniazkov.cpg.tree.Function) d.members().getFirst();
            final var product = (Multiplication) ((ExpressionStatement) method.body().statements().getFirst()).expression().orElseThrow();
            final var fields = ((Declaration) d.members().getLast()).declarators();
            assertEquals(List.of(fields.getFirst()), DirectiveLifecycleChecks.targets(graph, product.left(), Relation.REFERS_TO));
            assertEquals(List.of(fields.getLast()), DirectiveLifecycleChecks.targets(graph, product.right(), Relation.REFERS_TO));
            final var e = unit.classes().getLast();
            final var preceding = ((Declaration) e.members().getFirst()).declarators().getFirst();
            final var chosen = (Declaration) ((com.kniazkov.cpg.tree.Function) e.members().getLast()).body().statements().getFirst();
            assertEquals(List.of(preceding), DirectiveLifecycleChecks.targets(graph, chosen.typeIdentifier().orElseThrow(), Relation.REFERS_TO));
        }
    }

    private static Node expression(final Node node) {
        return assertInstanceOf(Variable.class, ((ExpressionStatement) node).expression().orElseThrow());
    }
}
