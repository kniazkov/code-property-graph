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
import com.kniazkov.cpg.tree.AmbiguousCondition;
import com.kniazkov.cpg.tree.Assignment;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Dereference;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.For;
import com.kniazkov.cpg.tree.If;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.Multiplication;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.Switch;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.While;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppAmbiguousConditionTest {
    @Test
    void exactFixtureSeparatesConditionAlternativesAndProvesChosenDeclarations() throws Exception {
        final String source = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/lookup/ambiguous-condition.cpp"));
        assertEquals("typedef int T; int f(int *p) { if (T *x = p) return *x; for (; T *y = p; ) { return *y; } return 0; }\n", source);
        for (final var mode : List.of(ParserConfiguration.builder(Language.CPP03).build(),
            ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.REFERS_TO, AnalysisResult.HAS_TYPE).build(),
            ParserConfiguration.builder(Language.CPP03).syntaxOnly().build())) {
            try (var parser = new Parser(mode)) {
                final var original = parser.parse(source);
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var unit = (TranslationUnit) graph.root();
                    final var alias = ((Declaration) unit.declarations().getFirst()).declarators().getFirst();
                    final var f = unit.functions().getFirst();
                    final var branch = (If) f.body().statements().getFirst();
                    final var loop = (For) f.body().statements().get(1);
                    if (mode.analysisMode() == ParserConfiguration.AnalysisMode.SYNTAX_ONLY) {
                        final var first = branch.conditionAmbiguity().orElseThrow();
                        final var second = loop.conditionAmbiguity().orElseThrow();
                        checkChoice(graph, source, first, "T *x = p");
                        checkChoice(graph, source, second, "T *y = p");
                        assertTrue(branch.conditionExpression().isEmpty());
                        assertTrue(branch.conditionDeclaration().isEmpty());
                        assertTrue(loop.condition().isEmpty());
                        assertTrue(loop.conditionDeclaration().isEmpty());
                    } else {
                        assertTrue(branch.conditionAmbiguity().isEmpty());
                        assertTrue(loop.conditionAmbiguity().isEmpty());
                        final var x = branch.conditionDeclaration().orElseThrow();
                        final var y = loop.conditionDeclaration().orElseThrow();
                        for (final var declaration : List.of(x, y)) {
                            assertEquals(List.of(alias), DirectiveLifecycleChecks.targets(graph, declaration.typeIdentifier().orElseThrow(), Relation.REFERS_TO));
                            assertEquals(ComputedType.Kind.POINTER, CppCvQualifierTest.type(graph, declaration.declarators().getFirst()).kind());
                            assertEquals(List.of(f.parameters().getFirst()),
                                DirectiveLifecycleChecks.targets(graph, declaration.declarators().getFirst().initializer().orElseThrow(), Relation.REFERS_TO));
                            assertEquals(1, graph.incoming(declaration.declarators().getFirst(), Relation.DECLARES).size());
                        }
                        final var returnX = assertInstanceOf(Dereference.class, ((Return) branch.thenBranch()).expression().orElseThrow());
                        final var returnY = assertInstanceOf(Dereference.class, ((Return) ((Block) loop.body()).statements().getFirst()).expression().orElseThrow());
                        assertEquals(List.of(x.declarators().getFirst()), DirectiveLifecycleChecks.targets(graph, returnX.operand(), Relation.REFERS_TO));
                        assertEquals(List.of(y.declarators().getFirst()), DirectiveLifecycleChecks.targets(graph, returnY.operand(), Relation.REFERS_TO));
                        assertTrue(graph.treeNodes().stream().noneMatch(Multiplication.class::isInstance));
                    }
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
    }

    @Test
    void nestedOwnersPreserveResolvedChildrenAndLaterScopes() throws Exception {
        final String source = """
            typedef int T;
            int x,y,z;
            int f(int *p) {
                if (T*x=p) { T*z; while (T*y=p) return *y; }
                else { return *x; }
                for (; T*y=p; y=y) { if (T*x=p) return *x; }
                switch (T*z=p) { default: return *z; }
                return x;
            }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(source));
            final var unit = (TranslationUnit) graph.root();
            final var body = unit.functions().getFirst().body().statements();
            final var branch = (If) body.getFirst();
            final var positive = (Block) branch.thenBranch();
            assertInstanceOf(Declaration.class, positive.statements().getFirst());
            final var whileLoop = (While) positive.statements().getLast();
            assertTrue(whileLoop.conditionDeclaration().isPresent());
            final var loop = (For) body.get(1);
            final var nested = (If) ((Block) loop.body()).statements().getFirst();
            assertTrue(nested.conditionDeclaration().isPresent());
            final var step = (Assignment) loop.step().orElseThrow();
            assertEquals(List.of(loop.conditionDeclaration().orElseThrow().declarators().getFirst()),
                DirectiveLifecycleChecks.targets(graph, step.left(), Relation.REFERS_TO));
            final var selection = (Switch) body.get(2);
            assertTrue(selection.conditionDeclaration().isPresent());
            final var elseReturn = (Return) ((Block) branch.elseBranch().orElseThrow()).statements().getFirst();
            assertEquals(List.of(branch.conditionDeclaration().orElseThrow().declarators().getFirst()),
                DirectiveLifecycleChecks.targets(graph, ((Dereference) elseReturn.expression().orElseThrow()).operand(), Relation.REFERS_TO));
            final var last = (Return) body.getLast();
            assertEquals(List.of(((Declaration) unit.declarations().get(1)).declarators().getFirst()),
                DirectiveLifecycleChecks.targets(graph, last.expression().orElseThrow(), Relation.REFERS_TO));
            assertTrue(graph.treeNodes().stream().noneMatch(AmbiguousCondition.class::isInstance));
            assertTrue(graph.treeNodes().stream().noneMatch(com.kniazkov.cpg.tree.cpp.AmbiguousStatement.class::isInstance));
        }
    }

    @Test
    void valueShadowDoesNotCreateDeclarationAndVisibleClassMaySelectType() throws Exception {
        final String source = """
            typedef int T;
            class C {};
            int x,p;
            int f(int T) { if (T*x=p) return x; else return x; for (;T*x=p;) return x; return x; }
            int g(C *p) { if (C*x=p) return 1; while (C*x=p) return 2; return 0; }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(source));
            final var unit = (TranslationUnit) graph.root();
            final var f = unit.functions().getFirst();
            final var outerX = ((Declaration) unit.declarations().get(2)).declarators().getFirst();
            final var branch = (If) f.body().statements().getFirst();
            final var loop = (For) f.body().statements().get(1);
            for (final var condition : List.of(branch.conditionExpression().orElseThrow(), loop.condition().orElseThrow())) {
                final var product = assertInstanceOf(Multiplication.class, ((Assignment) condition).left());
                assertEquals(List.of(f.parameters().getFirst()), DirectiveLifecycleChecks.targets(graph, product.left(), Relation.REFERS_TO));
                assertEquals(List.of(outerX), DirectiveLifecycleChecks.targets(graph, product.right(), Relation.REFERS_TO));
                assertTrue(DirectiveLifecycleChecks.targets(graph, condition, Relation.HAS_TYPE).isEmpty());
            }
            assertTrue(branch.conditionDeclaration().isEmpty());
            assertTrue(loop.conditionDeclaration().isEmpty());
            final var g = unit.functions().getLast().body().statements();
            for (final var declaration : List.of(((If) g.getFirst()).conditionDeclaration().orElseThrow(),
                ((While) g.get(1)).conditionDeclaration().orElseThrow())) {
                assertEquals(List.of(unit.classes().getFirst()), DirectiveLifecycleChecks.targets(graph, declaration.typeIdentifier().orElseThrow(), Relation.REFERS_TO));
                final var pointer = CppCvQualifierTest.type(graph, declaration.declarators().getFirst());
                assertEquals(ComputedType.Kind.CLASS, CppCvQualifierTest.element(graph, pointer).kind());
            }
        }
    }

    @Test
    void unknownConditionKeepsPotentialScopeLocalWithoutInventedFlow() throws Exception {
        final String source = """
            #include "missing.h"
            int x;
            int f(int *p) {
                if (Missing*x=p) { x; { int x=1; x; } } else { x; }
                x;
                for (x; Missing*x=p; x) { x; }
                x;
                while (Missing*x=p) { x; }
                switch (Missing*x=p) { default: x; }
                return x;
            }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(source));
            final var unit = (TranslationUnit) graph.root();
            final var outer = ((Declaration) unit.declarations().getFirst()).declarators().getFirst();
            final var body = unit.functions().getFirst().body().statements();
            final var branch = (If) body.getFirst();
            final var loop = (For) body.get(2);
            final var whileLoop = (While) body.get(4);
            final var selection = (Switch) body.get(5);
            for (final var choice : List.of(branch.conditionAmbiguity().orElseThrow(), loop.conditionAmbiguity().orElseThrow(),
                whileLoop.conditionAmbiguity().orElseThrow(), selection.conditionAmbiguity().orElseThrow())) {
                assertTrue(graph.incoming(choice.declaration().declarators().getFirst(), Relation.DECLARES).isEmpty());
                assertTrue(graph.edges(choice.expression()).isEmpty());
                assertTrue(graph.edges(choice.declaration().typeIdentifier().orElseThrow()).isEmpty());
                assertTrue(graph.edges(choice).isEmpty());
            }
            assertTrue(DirectiveLifecycleChecks.targets(graph, branch, Relation.HAS_SCOPE).isEmpty());
            assertTrue(DirectiveLifecycleChecks.targets(graph, whileLoop, Relation.HAS_SCOPE).isEmpty());
            assertTrue(DirectiveLifecycleChecks.targets(graph, selection, Relation.HAS_SCOPE).isEmpty());
            final var positive = ((Block) branch.thenBranch()).statements();
            assertTrue(DirectiveLifecycleChecks.targets(graph, expression(positive.getFirst()), Relation.REFERS_TO).isEmpty());
            final var inner = ((Block) positive.getLast()).statements();
            assertEquals(List.of(((Declaration) inner.getFirst()).declarators().getFirst()),
                DirectiveLifecycleChecks.targets(graph, expression(inner.getLast()), Relation.REFERS_TO));
            assertTrue(DirectiveLifecycleChecks.targets(graph, expression(((Block) branch.elseBranch().orElseThrow()).statements().getFirst()), Relation.REFERS_TO).isEmpty());
            for (final var outside : List.of(expression(body.get(1)), expression(body.get(3)), expression(loop.initializer().orElseThrow()),
                ((Return) body.getLast()).expression().orElseThrow())) {
                assertEquals(List.of(outer), DirectiveLifecycleChecks.targets(graph, outside, Relation.REFERS_TO));
            }
            assertTrue(DirectiveLifecycleChecks.targets(graph, loop.step().orElseThrow(), Relation.REFERS_TO).isEmpty());
            assertTrue(DirectiveLifecycleChecks.targets(graph, expression(((Block) loop.body()).statements().getFirst()), Relation.REFERS_TO).isEmpty());
            assertTrue(graph.edges(loop).stream().noneMatch(edge -> edge.relation().name().startsWith("CFG_")));
            assertEquals(1, DiagnosticCollector.collect(graph).size());
        }
    }

    @Test
    void noInitializerIsNotInventedAndOmittedForRemainsSeparate() throws Exception {
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build())) {
            final String source = "void f(){ if(T*x) return; for(;;) return; if(T*x=) return; return; }";
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(source));
            final var body = ((TranslationUnit) graph.root()).functions().getFirst().body().statements();
            final var test = (If) body.getFirst();
            assertTrue(test.conditionAmbiguity().isEmpty());
            assertTrue(test.conditionDeclaration().isEmpty());
            assertInstanceOf(Multiplication.class, test.conditionExpression().orElseThrow());
            final var loop = (For) body.get(1);
            assertTrue(loop.condition().isEmpty());
            assertTrue(loop.conditionDeclaration().isEmpty());
            assertTrue(loop.conditionAmbiguity().isEmpty());
            assertInstanceOf(Return.class, body.getLast());
            final var errors = graph.treeNodes().stream().filter(com.kniazkov.cpg.tree.SyntaxError.class::isInstance)
                .map(com.kniazkov.cpg.tree.SyntaxError.class::cast).toList();
            assertEquals(1, errors.size());
            final var error = errors.getFirst();
            assertEquals("missingExpression", error.code());
            assertEquals(List.of("RIGHT_PAREN"), error.parameters());
            final var at = error.diagnosticFragment().orElseThrow();
            assertEquals(source.indexOf("=)") + 1, at.begin().offset());
            assertEquals(at.begin(), at.end());
        }
    }

    @Test
    void conditionBuildersRejectCompetingRolesAndPreserveGeneratedSpelling() throws Exception {
        final String source = "typedef int T;\n#define TY T\nint f(int *p){if(TY*x=p) return *x; return 0;}";
        try (var syntax = new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build());
             var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(syntax.parse(source));
            final var unit = (TranslationUnit) graph.root();
            final var branch = (If) unit.functions().getFirst().body().statements().getFirst();
            final var choice = branch.conditionAmbiguity().orElseThrow();
            checkChoice(graph, source, choice, "TY*x=p");
            final var builder = If.TYPE.builder();
            assertTrue(builder.setChildren(Identifiers.THEN, List.of(branch.thenBranch())));
            assertTrue(builder.setChildren(Identifiers.CONDITION_AMBIGUITY, List.of(choice)));
            assertTrue(builder.valid());
            assertTrue(builder.setChildren(Identifiers.CONDITION, List.of(choice.expression())));
            assertFalse(builder.valid());
            assertTrue(builder.setChildren(Identifiers.CONDITION, List.of()));
            assertTrue(builder.setChildren(Identifiers.CONDITION_DECLARATION, List.of(choice.declaration())));
            assertFalse(builder.valid());
            final var choiceBuilder = AmbiguousCondition.TYPE.builder();
            choiceBuilder.setFragment(choice.fragment().orElseThrow());
            assertTrue(choiceBuilder.setChildren(Identifiers.DECLARATION, List.of(choice.declaration())));
            assertTrue(choiceBuilder.setChildren(Identifiers.EXPRESSION, List.of(choice.expression())));
            assertTrue(choiceBuilder.valid());
            final var wrong = new com.kniazkov.cpg.tree.IntegerLiteral(null, 0);
            assertTrue(choiceBuilder.setChildren(Identifiers.EXPRESSION, List.of(wrong)));
            assertFalse(choiceBuilder.valid());
            final var full = DirectiveLifecycleChecks.roundTrip(parser.parse(source));
            final var typed = (If) ((TranslationUnit) full.root()).functions().getFirst().body().statements().getFirst();
            final var name = typed.conditionDeclaration().orElseThrow().typeIdentifier().orElseThrow();
            assertEquals("TY", CppMacroArgumentCountStatementTest.text(source, name));
            assertEquals("T", name.name());
        }
    }

    @Test
    void committedConditionRedeclarationsStillReportExactConflict() throws Exception {
        final String source = "typedef int T; int f(int *p){ if(T*x=p){ int x; return x; } else { int x; return x; } for(int *x=p; T*x=p;) return 0; return 1; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(source));
            final var reports = DiagnosticCollector.collect(graph);
            assertEquals(List.of("scope.controlledRedeclaration", "scope.controlledRedeclaration", "scope.conditionRedeclaration"),
                reports.stream().map(d -> d.code()).toList());
            assertTrue(reports.stream().allMatch(d -> d.parameters().equals(List.of("x"))));
            final var f = ((TranslationUnit) graph.root()).functions().getFirst();
            assertInstanceOf(Return.class, f.body().statements().getLast());
        }
    }

    @Test
    void unknownForAtEntryNeverActsLikeAnOmittedInfiniteTest() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse("void f(int *p){for(;Missing*x=p;) { return; } return;} void g(){for(;;) { return; }}");
            final var functions = ((TranslationUnit) graph.root()).functions();
            final var f = (For) functions.getFirst().body().statements().getFirst();
            final var g = (For) functions.getLast().body().statements().getFirst();
            assertTrue(f.conditionAmbiguity().isPresent());
            assertTrue(g.conditionAmbiguity().isEmpty());
            assertTrue(graph.edges(f).stream().noneMatch(e -> e.relation().name().startsWith("CFG_")));
            assertTrue(graph.incoming(f, Relation.CFG_NEXT).isEmpty());
            assertFalse(graph.incoming(g, Relation.CFG_NEXT).isEmpty());
        }
    }

    private static Node expression(final Node node) {
        return ((ExpressionStatement) node).expression().orElseThrow();
    }

    private static void checkChoice(final Graph graph, final String source, final AmbiguousCondition choice, final String text) {
        assertEquals(text, CppMacroArgumentCountStatementTest.text(source, choice));
        assertEquals(choice.fragment(), choice.declaration().fragment());
        assertEquals(choice.fragment(), choice.expression().fragment());
        assertSame(choice, graph.parent(choice.declaration()).orElseThrow());
        assertSame(choice, graph.parent(choice.expression()).orElseThrow());
        assertEquals(List.of(choice.declaration(), choice.expression()), choice.alternatives());
        assertTrue(choice.declaration().declarators().getFirst().initializer().isPresent());
        assertInstanceOf(Multiplication.class, ((Assignment) choice.expression()).left());
        if (text.startsWith("TY")) {
            assertEquals(1, DirectiveLifecycleChecks.targets(graph, choice, Relation.HAS_MACRO_EXPANSION).size());
            assertTrue(graph.edges(choice).stream().allMatch(edge -> edge.relation() == Relation.HAS_MACRO_EXPANSION));
        } else {
            assertTrue(graph.edges(choice).isEmpty());
        }
    }
}
