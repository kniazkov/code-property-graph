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
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import com.kniazkov.cpg.tree.While;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CppWhileScopeTest {
    @Test
    void exactFixtureHasDeclarationConditionAndBodyReferenceWithoutInventedFlow() throws Exception {
        final String source = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/lookup/while-condition.cpp"));
        assertEquals("int f(int k) { while (int v = k) { return v; } return 0; }\n", source);
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("while.cpp", source));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var unit = (TranslationUnit) graph.root();
                final var function = unit.functions().getFirst();
                final var loop = assertInstanceOf(While.class, function.body().statements().getFirst());
                assertTrue(loop.conditionExpression().isEmpty());
                final var declaration = loop.conditionDeclaration().orElseThrow();
                final var v = declaration.declarators().getFirst();
                final var initializer = assertInstanceOf(Variable.class, v.initializer().orElseThrow());
                final var returned = ((Return) ((Block) loop.body()).statements().getFirst()).expression().orElseThrow();
                assertEquals("int v = k", CppMacroArgumentCountStatementTest.text(source, declaration));
                assertEquals("v = k", CppMacroArgumentCountStatementTest.text(source, v));
                assertEquals("v", CppMacroArgumentCountStatementTest.text(source, returned));
                refers(graph, initializer, function.parameters().getFirst());
                refers(graph, returned, v);
                final var scope = graph.scope(loop).orElseThrow();
                assertEquals(List.of(v), DirectiveLifecycleChecks.targets(graph, scope, Relation.DECLARES));
                assertEquals(List.of(graph.scope(function.body()).orElseThrow()), DirectiveLifecycleChecks.targets(graph, scope, Relation.PARENT_SCOPE));
                assertEquals(1, DirectiveLifecycleChecks.targets(graph, v, Relation.HAS_TYPE).size());
                assertTrue(graph.property(v, Properties.DECLARATION_ORDER).orElseThrow() <= graph.property(initializer, Properties.TOKEN_ORDINAL).orElseThrow());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                for (final Node node : List.of(loop, v, initializer, returned)) {
                    // While execution is not modeled, including neither branch nor repeated reaching definitions.
                    assertTrue(graph.edges(node).stream().noneMatch(e -> e.relation().isDataFlow() || e.relation().name().startsWith("CFG_")));
                }
                assertTrue(graph.incoming(returned, Relation.DFG_READ).isEmpty());
                final var replacement = new Variable(initializer.fragment().orElseThrow(), "k");
                final var cloned = assertInstanceOf(TranslationUnit.class,
                    com.kniazkov.cpg.algorithms.NodeReplacer.replace(unit, Map.of(initializer, replacement)).orElseThrow());
                final var clonedLoop = (While) cloned.functions().getFirst().body().statements().getFirst();
                assertSame(replacement, clonedLoop.conditionDeclaration().orElseThrow().declarators().getFirst().initializer().orElseThrow());
            }
        }
    }

    @Test
    void nestedShadowUnbracedBodyAndOuterNameRestorationAreDistinct() throws Exception {
        final String source = "int v; int f(int k){while(int v=k){ {int v=2; v;} v; } v; "
            + "while(int q=k) q; q; while(k) int p=2; p; return k;}";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("visibility.cpp", source)));
            final var unit = (TranslationUnit) graph.root();
            final var global = ((Declaration) unit.declarations().getFirst()).declarators().getFirst();
            final var statements = unit.functions().getFirst().body().statements();
            final var loop = (While) statements.getFirst();
            final var v = loop.conditionDeclaration().orElseThrow().declarators().getFirst();
            final var inner = (Block) ((Block) loop.body()).statements().getFirst();
            final var shadow = ((Declaration) inner.statements().getFirst()).declarators().getFirst();
            final var vs = uses(graph, "v");
            assertEquals(3, vs.size());
            refers(graph, vs.get(0), shadow);
            refers(graph, vs.get(1), v);
            refers(graph, vs.get(2), global);
            final var second = (While) statements.get(2);
            final var q = second.conditionDeclaration().orElseThrow().declarators().getFirst();
            final var qs = uses(graph, "q");
            assertEquals(2, qs.size());
            refers(graph, qs.getFirst(), q);
            refers(graph, qs.getLast(), null);
            final var expression = (While) statements.get(4);
            assertTrue(expression.conditionDeclaration().isEmpty());
            final var k = expression.conditionExpression().orElseThrow();
            refers(graph, k, unit.functions().getFirst().parameters().getFirst());
            final var body = assertInstanceOf(Declaration.class, expression.body());
            assertNotSame(graph.scope(body).orElseThrow(), graph.scope(expression).orElseThrow());
            refers(graph, uses(graph, "p").getFirst(), null);
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        }
    }

    @Test
    void directControlledRedeclarationReportsConflictAndDoesNotChooseAnInvalidShadow() throws Exception {
        final String source = "int f(int k){while(int v=k){int v; v;} while(int q=k) int q; return k;}";
        for (final var level : List.of(DiagnosticLevel.ERROR, DiagnosticLevel.OFF)) {
            try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).diagnosticLevel(level).build())) {
                final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("conflict.cpp", source)));
                final var function = ((TranslationUnit) graph.root()).functions().getFirst();
                final var first = ((Declaration) ((Block) ((While) function.body().statements().getFirst()).body())
                    .statements().getFirst()).declarators().getFirst();
                final var second = ((Declaration) ((While) function.body().statements().get(1)).body()).declarators().getFirst();
                final var findings = DiagnosticCollector.findings(graph);
                if (level == DiagnosticLevel.ERROR) {
                    assertEquals(List.of("scope.controlledRedeclaration", "scope.controlledRedeclaration"),
                        findings.stream().map(f -> f.diagnostic().code()).toList());
                    assertEquals(List.of("v", "q"), findings.stream().map(f -> f.diagnostic().parameters().getFirst()).toList());
                    for (int i = 0; i < findings.size(); i++) {
                        final var anchor = i == 0 ? first : second;
                        assertEquals(List.of(anchor), findings.get(i).anchors());
                        final var expected = anchor.fragment().orElseThrow();
                        final var actual = findings.get(i).diagnostic().fragment().orElseThrow();
                        assertEquals(expected.begin(), actual.begin());
                        assertEquals(expected.end(), actual.end());
                        assertEquals(expected.source().name(), actual.source().name());
                    }
                } else {
                    assertTrue(findings.isEmpty());
                }
                refers(graph, uses(graph, "v").getFirst(), null);
                refers(graph, uses(graph, "k").getLast(), function.parameters().getFirst());
                assertEquals(1, graph.incoming(first, Relation.DECLARES).size());
                assertEquals(1, graph.incoming(second, Relation.DECLARES).size());
            }
        }
    }

    @Test
    void malformedConditionRecoveryAndExclusiveBuilderRoles() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            for (final String header : List.of("while(int v){return 1;}", "while(int v=1, p=2){return 1;}")) {
                final String source = "int f(){" + header + " return 2;} int g(){return 3;}";
                final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("bad.cpp", source)));
                final var unit = (TranslationUnit) graph.root();
                final var report = DiagnosticCollector.collect(graph);
                assertEquals(1, report.size());
                final var diagnostic = report.getFirst();
                assertEquals("expectedToken", diagnostic.code());
                assertEquals(header.contains(",") ? List.of("RIGHT_PAREN", "COMMA") : List.of("ASSIGN", "RIGHT_PAREN"),
                    diagnostic.parameters());
                final var span = diagnostic.fragment().orElseThrow();
                assertEquals(header.contains(",") ? "," : ")", source.substring(span.begin().offset(), span.end().offset()));
                assertTrue(graph.treeNodes().stream().noneMatch(com.kniazkov.cpg.tree.Declarator.class::isInstance));
                final var retained = (Return) unit.functions().getFirst().body().statements().getLast();
                assertEquals(2, assertInstanceOf(IntegerLiteral.class, retained.expression().orElseThrow()).value());
                assertEquals(3, DirectiveLifecycleChecks.value(graph, "g").value());
            }

            final var graph = parser.parse(new StringSource("shape.cpp", "int f(){while(int v=1)return v;return 0;}"));
            final var loop = (While) ((TranslationUnit) graph.root()).functions().getFirst().body().statements().getFirst();
            final var builder = While.TYPE.builder();
            assertTrue(builder.setChildren(Identifiers.BODY, List.of(loop.body())));
            assertTrue(builder.setChildren(Identifiers.CONDITION_DECLARATION, List.of(loop.conditionDeclaration().orElseThrow())));
            assertTrue(builder.valid());
            assertTrue(builder.setChildren(Identifiers.CONDITION, List.of(new IntegerLiteral(null, 1))));
            assertFalse(builder.valid());
            assertTrue(builder.setChildren(Identifiers.CONDITION_DECLARATION, List.of()));
            assertTrue(builder.valid());
            assertTrue(builder.setChildren(Identifiers.CONDITION, List.of()));
            assertFalse(builder.valid());
        }
    }

    @Test
    void generatedDeclarationConditionPreservesTokenOrderAndProvenance() throws Exception {
        final String source = "#define COND int v = k\nint f(int k){while(COND){return v;} return 0;}";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("macro.cpp", source)));
            final var function = ((TranslationUnit) graph.root()).functions().getFirst();
            final var loop = (While) function.body().statements().getFirst();
            final var declarator = loop.conditionDeclaration().orElseThrow().declarators().getFirst();
            final var initializer = declarator.initializer().orElseThrow();
            assertEquals(declarator.fragment().orElseThrow().begin(), initializer.fragment().orElseThrow().begin());
            assertTrue(graph.property(declarator, Properties.DECLARATION_ORDER).orElseThrow()
                <= graph.property(initializer, Properties.TOKEN_ORDINAL).orElseThrow());
            assertEquals(1, DirectiveLifecycleChecks.targets(graph, declarator, Relation.HAS_MACRO_EXPANSION).size());
            assertEquals(1, DirectiveLifecycleChecks.targets(graph, initializer, Relation.HAS_MACRO_EXPANSION).size());
            refers(graph, initializer, function.parameters().getFirst());
            final var returned = ((Return) ((Block) loop.body()).statements().getFirst()).expression().orElseThrow();
            refers(graph, returned, declarator);
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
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
