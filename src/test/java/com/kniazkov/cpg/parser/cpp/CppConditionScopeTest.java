/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.DiagnosticLevel;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.For;
import com.kniazkov.cpg.tree.If;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CppConditionScopeTest {
    @Test
    void exactFixtureRetainsDeclarationConditionAndBothReturnBindings() throws Exception {
        final String source = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/lookup/condition-scope.cpp"));
        assertEquals("int f(int k) { if (int v = k) return v; else return v; }\n", source);
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("condition.cpp", source));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var unit = (TranslationUnit) graph.root();
                final var function = unit.functions().getFirst();
                final var branch = assertInstanceOf(If.class, function.body().statements().getFirst());
                assertTrue(branch.conditionExpression().isEmpty());
                assertThrows(IllegalStateException.class, branch::condition);
                final var declaration = branch.conditionDeclaration().orElseThrow();
                final var v = declaration.declarators().getFirst();
                final var initializer = assertInstanceOf(Variable.class, v.initializer().orElseThrow());
                final var positive = ((Return) branch.thenBranch()).expression().orElseThrow();
                final var negative = ((Return) branch.elseBranch().orElseThrow()).expression().orElseThrow();
                assertEquals("int v = k", CppMacroArgumentCountStatementTest.text(source, declaration));
                assertEquals("v = k", CppMacroArgumentCountStatementTest.text(source, v));
                refers(graph, initializer, function.parameters().getFirst());
                refers(graph, positive, v);
                refers(graph, negative, v);
                assertTrue(graph.property(v, Properties.DECLARATION_ORDER).orElseThrow()
                    <= graph.property(initializer, Properties.TOKEN_ORDINAL).orElseThrow());
                final var scope = graph.scope(branch).orElseThrow();
                assertEquals(List.of(v), DirectiveLifecycleChecks.targets(graph, scope, Relation.DECLARES));
                assertEquals(List.of(graph.scope(function.body()).orElseThrow()), DirectiveLifecycleChecks.targets(graph, scope, Relation.PARENT_SCOPE));
                assertEquals(1, DirectiveLifecycleChecks.targets(graph, v, Relation.HAS_TYPE).size());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                // A declaration-condition is not yet an executed CFG test region.
                assertTrue(graph.incoming(initializer, Relation.DFG_READ).isEmpty());
                assertTrue(graph.edges(branch).stream().noneMatch(e -> e.relation().name().startsWith("CFG_")));
                final var replacement = new Variable(initializer.fragment().orElseThrow(), "k");
                final var cloned = assertInstanceOf(TranslationUnit.class,
                    com.kniazkov.cpg.algorithms.NodeReplacer.replace(unit, Map.of(initializer, replacement)).orElseThrow());
                final var clonedIf = (If) cloned.functions().getFirst().body().statements().getFirst();
                assertSame(replacement, clonedIf.conditionDeclaration().orElseThrow().declarators().getFirst().initializer().orElseThrow());
            }
        }
    }

    @Test
    void headerNamesStayInBothBranchesAndAllForClausesButNotAfter() throws Exception {
        final String source = "int f(int k){if(int v=k) { {int v=2; v;} v; } else v; v; "
            + "for(int i=0;int v=i;++i){i;v;} i; v; return k;}";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("scopes.cpp", source)));
            final var unit = (TranslationUnit) graph.root();
            final var statements = unit.functions().getFirst().body().statements();
            final var branch = (If) statements.getFirst();
            final var v = branch.conditionDeclaration().orElseThrow().declarators().getFirst();
            final var nested = (Block) ((Block) branch.thenBranch()).statements().getFirst();
            final var shadow = ((Declaration) nested.statements().getFirst()).declarators().getFirst();
            final var loop = (For) statements.get(2);
            final var i = ((Declaration) loop.initializer().orElseThrow()).declarators().getFirst();
            final var test = loop.conditionDeclaration().orElseThrow().declarators().getFirst();
            assertTrue(loop.condition().isEmpty());
            assertTrue(loop.step().isPresent());
            assertNotSame(graph.scope(branch).orElseThrow(), graph.scope(loop).orElseThrow());
            assertEquals(Set.of(i, test), Set.copyOf(DirectiveLifecycleChecks.targets(graph, graph.scope(loop).orElseThrow(), Relation.DECLARES)));
            final var vs = uses(graph, "v");
            assertEquals(6, vs.size());
            refers(graph, vs.get(0), shadow);
            refers(graph, vs.get(1), v);
            refers(graph, vs.get(2), v);
            refers(graph, vs.get(3), null);
            refers(graph, vs.get(4), test);
            refers(graph, vs.get(5), null);
            final var is = uses(graph, "i");
            assertEquals(4, is.size());
            refers(graph, is.get(0), i);
            refers(graph, is.get(1), i);
            refers(graph, is.get(2), i);
            refers(graph, is.get(3), null);
            assertTrue(graph.edges(loop).stream().noneMatch(e -> e.relation() == Relation.CFG_TRUE));
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        }
    }

    @Test
    void controlledOutermostRedeclarationAndRepeatedForConditionAreErrors() throws Exception {
        final String source = "int f(int k){ if(int v=k){int v;v;} else {int v;v;} "
            + "for(int i=0;i<1;++i){int i;i;} for(int j=0;int j=1;++j){j;} return k;}";
        for (final var level : List.of(DiagnosticLevel.ERROR, DiagnosticLevel.OFF)) {
            try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).diagnosticLevel(level).build())) {
                final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("conflicts.cpp", source)));
                final var findings = DiagnosticCollector.findings(graph);
                if (level == DiagnosticLevel.ERROR) {
                    assertEquals(List.of("scope.controlledRedeclaration", "scope.controlledRedeclaration",
                        "scope.controlledRedeclaration", "scope.conditionRedeclaration"),
                        findings.stream().map(f -> f.diagnostic().code()).toList());
                    assertEquals(List.of("v", "v", "i", "j"), findings.stream().map(f -> f.diagnostic().parameters().getFirst()).toList());
                    for (final var finding : findings) {
                        final var anchor = assertInstanceOf(Declarator.class, finding.anchors().getFirst());
                        final var actual = finding.diagnostic().fragment().orElseThrow();
                        final var expected = anchor.fragment().orElseThrow();
                        assertEquals(expected.begin(), actual.begin());
                        assertEquals(expected.end(), actual.end());
                        assertEquals(expected.source().name(), actual.source().name());
                    }
                } else {
                    assertTrue(findings.isEmpty());
                }
                for (final var use : uses(graph, "v")) refers(graph, use, null);
                final var is = uses(graph, "i");
                assertEquals(3, is.size());
                final var unit = (TranslationUnit) graph.root();
                final var loop = (For) unit.functions().getFirst().body().statements().get(1);
                final var init = ((Declaration) loop.initializer().orElseThrow()).declarators().getFirst();
                refers(graph, is.getFirst(), init);
                refers(graph, is.get(1), init);
                refers(graph, is.getLast(), null);
                for (final var use : uses(graph, "j")) refers(graph, use, null);
                refers(graph, uses(graph, "k").getLast(), unit.functions().getFirst().parameters().getFirst());
            }
        }
    }

    @Test
    void unbracedControlledDeclarationDoesNotLeakAndLegacyForConditionIsDistinct() throws Exception {
        final String source = "int f(int k){if(int v=k) int w=1; else int q=2; w;q;v; "
            + "for(int i=0;i<1;++i) int p=2; p; i; for(;;) return k;}";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("unbraced.cpp", source)));
            final var statements = ((TranslationUnit) graph.root()).functions().getFirst().body().statements();
            final var branch = (If) statements.getFirst();
            final var w = (Declaration) branch.thenBranch();
            final var q = (Declaration) branch.elseBranch().orElseThrow();
            assertNotSame(graph.scope(w).orElseThrow(), graph.scope(q).orElseThrow());
            assertNotSame(graph.scope(w).orElseThrow(), graph.scope(branch).orElseThrow());
            for (final String name : List.of("w", "q", "v", "p")) refers(graph, uses(graph, name).getLast(), null);
            final var loop = (For) statements.get(4);
            assertTrue(loop.condition().isPresent());
            assertTrue(loop.conditionDeclaration().isEmpty());
            final var omitted = (For) statements.getLast();
            assertTrue(omitted.condition().isEmpty());
            assertTrue(omitted.conditionDeclaration().isEmpty());
            refers(graph, uses(graph, "i").getLast(), null);
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        }
    }

    @Test
    void malformedConditionShapeDoesNotCreateAnUninitializedOrMultipleDeclaration() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            for (final String header : List.of("if(int v) return 1;", "for(;int v;){return 1;}",
                "if(int v=1, w=2)return 1;")) {
                final String source = "int f(){" + header + " return 2;} int g(){return 3;}";
                final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("bad.cpp", source)));
                final var root = (TranslationUnit) graph.root();
                assertEquals(2, root.functions().size());
                final var diagnostics = DiagnosticCollector.collect(graph);
                assertEquals(1, diagnostics.size());
                final var diagnostic = diagnostics.getFirst();
                assertEquals("expectedToken", diagnostic.code());
                final String delimiter = header.startsWith("for") ? "SEMICOLON"
                    : header.contains(",") ? "COMMA" : "RIGHT_PAREN";
                assertEquals(List.of(header.contains(",") ? "RIGHT_PAREN" : "ASSIGN", delimiter), diagnostic.parameters());
                final var range = diagnostic.fragment().orElseThrow();
                final String at = delimiter.equals("SEMICOLON") ? ";" : delimiter.equals("COMMA") ? "," : ")";
                assertEquals(at, source.substring(range.begin().offset(), range.end().offset()));
                assertTrue(graph.treeNodes().stream().noneMatch(n -> n instanceof Declarator));
                final var recovered = assertInstanceOf(Return.class, root.functions().getFirst().body().statements().getLast());
                assertEquals(2, assertInstanceOf(IntegerLiteral.class, recovered.expression().orElseThrow()).value());
                assertEquals(3, DirectiveLifecycleChecks.value(graph, "g").value());
            }

            final var good = parser.parse(new StringSource("shape.cpp", "int f(){if(int v=1)return v; return 0;}"));
            final var branch = (If) ((TranslationUnit) good.root()).functions().getFirst().body().statements().getFirst();
            final var builder = If.TYPE.builder();
            assertTrue(builder.setChildren(Identifiers.THEN, List.of(branch.thenBranch())));
            assertTrue(builder.setChildren(Identifiers.CONDITION_DECLARATION, List.of(branch.conditionDeclaration().orElseThrow())));
            assertTrue(builder.valid());
            assertTrue(builder.setChildren(Identifiers.CONDITION, List.of(new IntegerLiteral(null, 1))));
            assertFalse(builder.valid());
            assertTrue(builder.setChildren(Identifiers.CONDITION, List.of()));
            assertTrue(builder.setChildren(Identifiers.CONDITION_DECLARATION, List.of()));
            assertFalse(builder.valid());
        }
    }

    @Test
    void conditionNameControlsExistingTypeValueAlternativeInBranch() throws Exception {
        final String source = "int f(int k){typedef int v; if(int v=k){int w; v*w;} return k;}";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("alternative.cpp", source)));
            final var function = ((TranslationUnit) graph.root()).functions().getFirst();
            final var branch = assertInstanceOf(If.class, function.body().statements().get(1));
            final var v = branch.conditionDeclaration().orElseThrow().declarators().getFirst();
            final var body = (Block) branch.thenBranch();
            final var w = ((Declaration) body.statements().getFirst()).declarators().getFirst();
            final var expression = assertInstanceOf(com.kniazkov.cpg.tree.ExpressionStatement.class, body.statements().getLast());
            final var product = assertInstanceOf(com.kniazkov.cpg.tree.Multiplication.class, expression.expression().orElseThrow());
            refers(graph, product.left(), v);
            refers(graph, product.right(), w);
        }
    }

    @Test
    void exactCorpusLoopAndConditionNamesAndControlledConflict() throws Exception {
        final var base = Path.of("specifications/cpp/03/tests/3.3.2-4");
        final var configuration = ParserConfiguration.builder(Language.CPP03)
            .sourceProvider(com.kniazkov.cpg.parser.SourceProvider.inMemory(Map.of("headers/cassert", "void assert(int);\n")))
            .translationUnit(new com.kniazkov.cpg.parser.TranslationUnitOptions(Path.of(""), List.of(Path.of("headers")), List.of())).build();
        try (var parser = new Parser(configuration)) {
            final String source = Files.readString(base.resolve("t_3_3_2_4_001.cpp"));
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("corpus.cpp", source)));
            final var statements = ((TranslationUnit) graph.root()).functions().stream()
                .filter(f -> f.bodyOptional().isPresent()).findFirst().orElseThrow().body().statements();
            final var loop = assertInstanceOf(For.class, statements.get(1));
            final var branch = assertInstanceOf(If.class, statements.get(2));
            final var i = ((Declaration) loop.initializer().orElseThrow()).declarators().getFirst();
            final var k = branch.conditionDeclaration().orElseThrow().declarators().getFirst();
            for (final var use : uses(graph, "i")) refers(graph, use, i);
            refers(graph, uses(graph, "k").getFirst(), k);
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            final String invalid = Files.readString(base.resolve("t_3_3_2_4_002.fail.cpp"));
            final var rejected = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("invalid.cpp", invalid)));
            final var reports = DiagnosticCollector.collect(rejected);
            assertEquals(1, reports.size());
            assertEquals("scope.controlledRedeclaration", reports.getFirst().code());
            assertEquals(List.of("i"), reports.getFirst().parameters());
            assertEquals(3, reports.getFirst().fragment().orElseThrow().begin().line());
        }
    }

    private static List<Variable> uses(final Graph graph, final String name) {
        return graph.treeNodes().stream().filter(Variable.class::isInstance).map(Variable.class::cast)
            .filter(v -> v.name().equals(name)).sorted(Comparator.comparingInt(v ->
                graph.property(v, Properties.TOKEN_ORDINAL).orElseThrow())).toList();
    }

    private static void refers(final Graph graph, final Node use, final Node target) {
        assertEquals(target == null ? List.of() : List.of(target), DirectiveLifecycleChecks.targets(graph, use, Relation.REFERS_TO));
    }
}
