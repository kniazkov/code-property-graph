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
import com.kniazkov.cpg.tree.CaseLabel;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.DefaultLabel;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.Switch;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CppSwitchScopeTest {
    @Test
    void exactFixtureHasWrittenConditionLabelsAndBodyReference() throws Exception {
        final String source = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/lookup/switch-condition.cpp"));
        assertEquals("int f(int k) { switch (int v = k) { case 1: return v; default: return 0; } }\n", source);
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("switch.cpp", source));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var unit = (TranslationUnit) graph.root();
                final var function = unit.functions().getFirst();
                final var selection = assertInstanceOf(Switch.class, function.body().statements().getFirst());
                assertTrue(selection.conditionExpression().isEmpty());
                final var declaration = selection.conditionDeclaration().orElseThrow();
                final var v = declaration.declarators().getFirst();
                final var initializer = assertInstanceOf(Variable.class, v.initializer().orElseThrow());
                final var body = assertInstanceOf(Block.class, selection.body());
                final var label = assertInstanceOf(CaseLabel.class, body.statements().getFirst());
                final var fallback = assertInstanceOf(DefaultLabel.class, body.statements().getLast());
                final var use = ((Return) label.body()).expression().orElseThrow();
                assertEquals(1, assertInstanceOf(IntegerLiteral.class, label.expression()).value());
                assertEquals(0, assertInstanceOf(IntegerLiteral.class, ((Return) fallback.body()).expression().orElseThrow()).value());
                assertEquals("int v = k", CppMacroArgumentCountStatementTest.text(source, declaration));
                assertEquals("case 1: return v;", CppMacroArgumentCountStatementTest.text(source, label));
                assertEquals("default: return 0;", CppMacroArgumentCountStatementTest.text(source, fallback));
                refers(graph, initializer, function.parameters().getFirst());
                refers(graph, use, v);
                final var scope = graph.scope(selection).orElseThrow();
                assertEquals(List.of(v), DirectiveLifecycleChecks.targets(graph, scope, Relation.DECLARES));
                assertEquals(List.of(scope), DirectiveLifecycleChecks.targets(graph, graph.scope(body).orElseThrow(), Relation.PARENT_SCOPE));
                assertSame(graph.scope(body).orElseThrow(), graph.scope(label).orElseThrow());
                assertSame(graph.scope(body).orElseThrow(), graph.scope(fallback).orElseThrow());
                assertEquals(1, DirectiveLifecycleChecks.targets(graph, v, Relation.HAS_TYPE).size());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                for (final Node node : List.of(selection, declaration, label, fallback, initializer, use)) {
                    assertTrue(graph.edges(node).stream().noneMatch(edge -> edge.relation().name().startsWith("CFG_") || edge.relation().isDataFlow()));
                }
                final var replacement = new Variable(initializer.fragment().orElseThrow(), "k");
                final var clone = assertInstanceOf(TranslationUnit.class,
                    com.kniazkov.cpg.algorithms.NodeReplacer.replace(unit, Map.of(initializer, replacement)).orElseThrow());
                final var cloned = (Switch) clone.functions().getFirst().body().statements().getFirst();
                assertSame(replacement, cloned.conditionDeclaration().orElseThrow().declarators().getFirst().initializer().orElseThrow());
            }
        }
    }

    @Test
    void transparentLabelsDoNotHideOuterNameAcrossCasesAndNestedBlocksCanShadow() throws Exception {
        final String source = "int v; int f(int k){switch(int v=k){case 1: case 2: {int v=3; v;} default: v;} v; "
            + "switch(k){case 1: int q; default: q;} q; return k;}";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("cases.cpp", source)));
            final var unit = (TranslationUnit) graph.root();
            final var global = ((Declaration) unit.declarations().getFirst()).declarators().getFirst();
            final var statements = unit.functions().getFirst().body().statements();
            final var selection = (Switch) statements.getFirst();
            final var header = selection.conditionDeclaration().orElseThrow().declarators().getFirst();
            final var first = (CaseLabel) ((Block) selection.body()).statements().getFirst();
            final var second = (CaseLabel) first.body();
            final var nested = (Block) second.body();
            final var inner = ((Declaration) nested.statements().getFirst()).declarators().getFirst();
            assertSame(graph.scope(first).orElseThrow(), graph.scope(second).orElseThrow());
            assertNotSame(graph.scope(second).orElseThrow(), graph.scope(nested).orElseThrow());
            final var vs = uses(graph, "v");
            assertEquals(3, vs.size());
            refers(graph, vs.get(0), inner);
            refers(graph, vs.get(1), header);
            refers(graph, vs.get(2), global);
            final var expression = (Switch) statements.get(2);
            assertTrue(expression.conditionDeclaration().isEmpty());
            refers(graph, expression.conditionExpression().orElseThrow(), unit.functions().getFirst().parameters().getFirst());
            final var expressionBody = (Block) expression.body();
            final var label = (CaseLabel) expressionBody.statements().getFirst();
            final var q = ((Declaration) label.body()).declarators().getFirst();
            final var qs = uses(graph, "q");
            refers(graph, qs.getFirst(), q);
            refers(graph, qs.getLast(), null);
            assertEquals(Set.of(graph.scope(expressionBody).orElseThrow()), graph.incoming(q, Relation.DECLARES));
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());

            final var unbraced = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("unbraced.cpp",
                "int f(int k){switch(int v=k) case 1:{int v=3; return v;} return k;}")));
            final var fn = ((TranslationUnit) unbraced.root()).functions().getFirst();
            final var direct = (Switch) fn.body().statements().getFirst();
            final var block = (Block) ((CaseLabel) direct.body()).body();
            final var local = ((Declaration) block.statements().getFirst()).declarators().getFirst();
            refers(unbraced, uses(unbraced, "v").getFirst(), local);
            assertTrue(DiagnosticCollector.collect(unbraced).isEmpty());
        }
    }

    @Test
    void labeledDirectRedeclarationsAreErrorsEvenWithoutBraces() throws Exception {
        final String source = "int f(int k){switch(int v=k){ case 1: case 2: int v; default: v;} "
            + "switch(int q=k) case 1: int q; return k;}";
        for (final var level : List.of(DiagnosticLevel.ERROR, DiagnosticLevel.OFF)) {
            try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).diagnosticLevel(level).build())) {
                final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("conflict.cpp", source)));
                final var function = ((TranslationUnit) graph.root()).functions().getFirst();
                final var first = (Switch) function.body().statements().getFirst();
                final var nested = (CaseLabel) ((CaseLabel) ((Block) first.body()).statements().getFirst()).body();
                final var v = ((Declaration) nested.body()).declarators().getFirst();
                final var second = (Switch) function.body().statements().get(1);
                final var q = ((Declaration) ((CaseLabel) second.body()).body()).declarators().getFirst();
                final var reports = DiagnosticCollector.findings(graph);
                if (level == DiagnosticLevel.ERROR) {
                    assertEquals(List.of("scope.controlledRedeclaration", "scope.controlledRedeclaration"),
                        reports.stream().map(f -> f.diagnostic().code()).toList());
                    assertEquals(List.of("v", "q"), reports.stream().map(f -> f.diagnostic().parameters().getFirst()).toList());
                    for (int index = 0; index < reports.size(); index++) {
                        final var anchor = index == 0 ? v : q;
                        assertEquals(List.of(anchor), reports.get(index).anchors());
                        assertEquals(anchor.fragment().orElseThrow().begin(), reports.get(index).diagnostic().fragment().orElseThrow().begin());
                        assertEquals(anchor.fragment().orElseThrow().end(), reports.get(index).diagnostic().fragment().orElseThrow().end());
                    }
                } else {
                    assertTrue(reports.isEmpty());
                }
                refers(graph, uses(graph, "v").getFirst(), null);
                refers(graph, uses(graph, "k").getLast(), function.parameters().getFirst());
                assertEquals(Set.of(graph.scope((Block) first.body()).orElseThrow()), graph.incoming(v, Relation.DECLARES));
                assertEquals(Set.of(graph.scope(q).orElseThrow()), graph.incoming(q, Relation.DECLARES));
                assertNotSame(graph.scope(second).orElseThrow(), graph.scope(q).orElseThrow());
            }
        }
    }

    @Test
    void caseConstantContextDoesNotCreateRuntimeCallsButBodyBindingsRemain() throws Exception {
        final String source = "int target(); int f(int k){switch(k){ case target(): return target(); default: return 0;}}";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("label.cpp", source)));
            final var unit = (TranslationUnit) graph.root();
            final var target = unit.functions().getFirst();
            final var selection = (Switch) unit.functions().getLast().body().statements().getFirst();
            final var label = (CaseLabel) ((Block) selection.body()).statements().getFirst();
            final var constantCall = assertInstanceOf(NamedCall.class, label.expression());
            final var bodyCall = assertInstanceOf(NamedCall.class, ((Return) label.body()).expression().orElseThrow());
            // Constant-expression validity is later work; no executed call edge for the label expression.
            assertTrue(DirectiveLifecycleChecks.targets(graph, constantCall, Relation.CALLS).isEmpty());
            assertEquals(1, DirectiveLifecycleChecks.targets(graph, constantCall, Relation.HAS_TYPE).size());
            assertEquals(List.of(target), DirectiveLifecycleChecks.targets(graph, bodyCall, Relation.CALLS));
        }
    }

    @Test
    void malformedConditionsOrLabelsRecoverWithExactLocationsAndDepthDoesNotLeak() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            for (final String input : List.of("switch(int v){case 1:return 1;}", "switch(1){case 1 return 1; default:return 0;}",
                "switch(1){default return 1;}")) {
                final String source = "int f(){" + input + " return 2;} int g(){return 3;}";
                final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("bad.cpp", source)));
                final var unit = (TranslationUnit) graph.root();
                final var report = DiagnosticCollector.collect(graph);
                assertEquals(1, report.size());
                final var error = report.getFirst();
                assertEquals("expectedToken", error.code());
                assertEquals(input.contains("int v") ? List.of("ASSIGN", "RIGHT_PAREN") : List.of("COLON", "RETURN"), error.parameters());
                final var span = error.fragment().orElseThrow();
                assertEquals(input.contains("int v") ? ")" : "return", source.substring(span.begin().offset(), span.end().offset()));
                assertEquals(3, DirectiveLifecycleChecks.value(graph, "g").value());
                final var recovered = (Return) unit.functions().getFirst().body().statements().getLast();
                assertEquals(2, assertInstanceOf(IntegerLiteral.class, recovered.expression().orElseThrow()).value());
            }
            final var outside = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("outside.cpp",
                "int f(){switch(1){case 1:return 1;} case 2:return 2;} int g(){default:return 3;}")));
            final var reports = DiagnosticCollector.collect(outside);
            assertEquals(List.of("syntax.labelOutsideSwitch", "syntax.labelOutsideSwitch"),
                reports.stream().map(r -> r.code()).toList());
            assertEquals(List.of(List.of("CASE"), List.of("DEFAULT")), reports.stream().map(r -> r.parameters()).toList());

            final var good = parser.parse(new StringSource("shape.cpp", "int f(){switch(int v=1){default:return v;} return 0;}"));
            final var selection = (Switch) ((TranslationUnit) good.root()).functions().getFirst().body().statements().getFirst();
            final var builder = Switch.TYPE.builder();
            assertTrue(builder.setChildren(Identifiers.BODY, List.of(selection.body())));
            assertTrue(builder.setChildren(Identifiers.CONDITION_DECLARATION, List.of(selection.conditionDeclaration().orElseThrow())));
            assertTrue(builder.valid());
            assertTrue(builder.setChildren(Identifiers.CONDITION, List.of(new IntegerLiteral(null, 1))));
            assertFalse(builder.valid());
            assertTrue(builder.setChildren(Identifiers.CONDITION_DECLARATION, List.of()));
            assertTrue(builder.valid());
            assertTrue(builder.setChildren(Identifiers.CONDITION, List.of()));
            assertFalse(builder.valid());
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
