/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.analysis.DiagnosticMessages;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.DiagnosticLevel;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Parameter;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CppParameterScopeTest {
    @Test
    void exactFixtureAndUnnamedParameterHaveIndependentFunctionScopes() throws Exception {
        final String source = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/lookup/parameter-scope.cpp"));
        assertEquals("int x; int f(int x); int g() { return x; } int f(int y) { return y; }\n", source);
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("parameter.cpp", source));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var unit = (TranslationUnit) graph.root();
                final var global = ((Declaration) unit.declarations().getFirst()).declarators().getFirst();
                final var prototype = unit.functions().getFirst();
                final var g = unit.functions().get(1);
                final var f = unit.functions().getLast();
                final var px = prototype.parameters().getFirst();
                final var py = f.parameters().getFirst();
                assertTrue(prototype.bodyOptional().isEmpty());
                assertNotSame(px, global);
                assertNotSame(px, py);
                final var globalScope = graph.scope(unit).orElseThrow();
                final var prototypeScope = graph.scope(prototype).orElseThrow();
                final var definitionScope = graph.scope(f).orElseThrow();
                assertNotSame(prototypeScope, definitionScope);
                assertEquals(Set.of(global, prototype, g, f),
                    Set.copyOf(DirectiveLifecycleChecks.targets(graph, globalScope, Relation.DECLARES)));
                assertEquals(List.of(px), DirectiveLifecycleChecks.targets(graph, prototypeScope, Relation.DECLARES));
                assertEquals(List.of(py), DirectiveLifecycleChecks.targets(graph, definitionScope, Relation.DECLARES));
                assertEquals("int x", CppMacroArgumentCountStatementTest.text(source, px));
                assertEquals("int y", CppMacroArgumentCountStatementTest.text(source, py));
                refers(graph, ((Return) g.body().statements().getFirst()).expression().orElseThrow(), global);
                refers(graph, ((Return) f.body().statements().getFirst()).expression().orElseThrow(), py);
                assertEquals(1, DirectiveLifecycleChecks.targets(graph, py, Relation.HAS_TYPE).size());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
            final var unnamed = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("unnamed.cpp",
                "int f(int); int g(int){return 1;} int h(){return p;}")));
            final var unit = (TranslationUnit) unnamed.root();
            for (final var function : unit.functions().subList(0, 2)) {
                final Parameter parameter = function.parameters().getFirst();
                assertTrue(parameter.name().isEmpty());
                assertTrue(unnamed.incoming(parameter, Relation.DECLARES).isEmpty());
                assertEquals(1, DirectiveLifecycleChecks.targets(unnamed, parameter, Relation.HAS_TYPE).size());
            }
            refers(unnamed, DirectiveLifecycleChecks.expression(unnamed, "h"), null);
        }
    }

    @Test
    void duplicateParametersAndOutermostRedeclarationAreDiagnosedWithoutGuessing() throws Exception {
        final String source = "int global; int duplicate(int x, int x){return x;} "
            + "int conflict(int p){int q=p; int p; return p;} int after(){return global;}";
        for (final var level : List.of(DiagnosticLevel.ERROR, DiagnosticLevel.WARNING, DiagnosticLevel.OFF)) {
            final var configuration = ParserConfiguration.builder(Language.CPP03).diagnosticLevel(level).build();
            try (var parser = new Parser(configuration)) {
                final var original = parser.parse(new StringSource("conflict.cpp", source));
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var unit = (TranslationUnit) graph.root();
                    final var global = ((Declaration) unit.declarations().getFirst()).declarators().getFirst();
                    final var duplicate = unit.functions().getFirst();
                    final var conflict = unit.functions().get(1);
                    final var x = duplicate.parameters().getLast();
                    final var p = conflict.parameters().getFirst();
                    final var local = ((Declaration) conflict.body().statements().get(1)).declarators().getFirst();
                    final var initializer = ((Declaration) conflict.body().statements().getFirst()).declarators()
                        .getFirst().initializer().orElseThrow();
                    assertEquals(Set.copyOf(duplicate.parameters()),
                        Set.copyOf(DirectiveLifecycleChecks.targets(graph, graph.scope(duplicate).orElseThrow(), Relation.DECLARES)));
                    assertEquals(Set.of(graph.scope(conflict.body()).orElseThrow()), graph.incoming(local, Relation.DECLARES));
                    refers(graph, DirectiveLifecycleChecks.expression(graph, "duplicate"), null);
                    refers(graph, initializer, p);
                    refers(graph, ((Return) conflict.body().statements().getLast()).expression().orElseThrow(), null);
                    refers(graph, DirectiveLifecycleChecks.expression(graph, "after"), global);
                    final var findings = DiagnosticCollector.findings(graph);
                    if (level == DiagnosticLevel.OFF) {
                        assertTrue(findings.isEmpty());
                    } else {
                        assertEquals(2, findings.size());
                        assertEquals(List.of("scope.duplicateParameterName", "scope.parameterRedeclaration"),
                            findings.stream().map(f -> f.diagnostic().code()).toList());
                        for (int i = 0; i < findings.size(); i++) {
                            final var finding = findings.get(i);
                            final var anchor = i == 0 ? x : local;
                            assertEquals(List.of(anchor), finding.anchors());
                            final var expected = anchor.fragment().orElseThrow();
                            final var actual = finding.diagnostic().fragment().orElseThrow();
                            // JSON intentionally reconstructs source metadata objects; compare physical coordinates.
                            assertEquals(expected.source().name(), actual.source().name());
                            assertEquals(expected.begin(), actual.begin());
                            assertEquals(expected.end(), actual.end());
                            assertEquals(List.of(i == 0 ? "x" : "p"), finding.diagnostic().parameters());
                            assertEquals(i == 0 ? "int x" : "p", CppMacroArgumentCountStatementTest.text(source, anchor));
                            assertNotEquals(finding.diagnostic().code(), DiagnosticMessages.forLocale(Locale.ENGLISH).format(finding.diagnostic()));
                            assertNotEquals(finding.diagnostic().code(), DiagnosticMessages.forLocale(Locale.forLanguageTag("ru")).format(finding.diagnostic()));
                        }
                    }
                }
            }
        }
    }

    @Test
    void nestedShadowIsLegalAndPrototypeNameDoesNotEscape() throws Exception {
        final String source = "int n; int f(int n){int q=n; {int n=2; n;} return n;}";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("nested.cpp", source)));
            final var unit = (TranslationUnit) graph.root();
            final var f = unit.functions().getFirst();
            final var parameter = f.parameters().getFirst();
            final var nested = assertInstanceOf(Block.class, f.body().statements().get(1));
            final var local = ((Declaration) nested.statements().getFirst()).declarators().getFirst();
            final var uses = graph.treeNodes().stream().filter(Variable.class::isInstance).map(Variable.class::cast)
                .sorted(Comparator.comparingInt(v -> graph.property(v, Properties.TOKEN_ORDINAL).orElseThrow())).toList();
            assertEquals(3, uses.size());
            refers(graph, uses.getFirst(), parameter);
            refers(graph, uses.get(1), local);
            refers(graph, uses.getLast(), parameter);
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());

            // The prototype's named parameter never escapes, even without a global name to fall back to.
            final String undefined = Files.readString(Path.of("specifications/cpp/03/tests/3.3.3-1/t_3_3_3_1_002.fail.cpp"));
            final var missing = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("outside.cpp", undefined)));
            final var escaped = assertInstanceOf(Variable.class, DirectiveLifecycleChecks.expression(missing, "g"));
            assertEquals("p", escaped.name());
            refers(missing, escaped, null);
        }
    }

    @Test
    void prototypeBoundSeesEarlierParameterAndNameDoesNotEscape() throws Exception {
        final String source = "int n; int f(int n, int a[sizeof(n)]); int g(){return n;}";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("boundary.cpp", source)));
            final var unit = (TranslationUnit) graph.root();
            final var global = ((Declaration) unit.declarations().getFirst()).declarators().getFirst();
            final var params = unit.functions().getFirst().parameters();
            final var param = params.getFirst();
            final var size = assertInstanceOf(com.kniazkov.cpg.tree.cpp.Sizeof.class, graph.treeNodes().stream()
                .filter(com.kniazkov.cpg.tree.ArraySpecifier.class::isInstance).map(com.kniazkov.cpg.tree.ArraySpecifier.class::cast)
                .findFirst().orElseThrow().bound().orElseThrow());
            final var bound = assertInstanceOf(Variable.class, DirectiveLifecycleChecks.ungroup(size.expression().orElseThrow()));
            assertTrue(graph.property(param, Properties.DECLARATION_ORDER).orElseThrow()
                <= graph.property(bound, Properties.TOKEN_ORDINAL).orElseThrow());
            refers(graph, bound, param);
            refers(graph, DirectiveLifecycleChecks.expression(graph, "g"), global);
        }
    }

    @Test
    void repeatedPrototypeNameAndConstructorBodyConflictAreSeparateDiagnostics() throws Exception {
        final String source = "int f(int p, int p); class C { public: C(int x){int x; x;} }; int g(){return 1;}";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("constructor.cpp", source)));
            final var unit = (TranslationUnit) graph.root();
            final var constructor = unit.classes().getFirst().members().stream()
                .filter(com.kniazkov.cpg.tree.Constructor.class::isInstance).map(com.kniazkov.cpg.tree.Constructor.class::cast)
                .findFirst().orElseThrow();
            final var report = DiagnosticCollector.findings(graph);
            assertEquals(List.of("scope.duplicateParameterName", "scope.parameterRedeclaration"),
                report.stream().map(f -> f.diagnostic().code()).toList());
            assertEquals(List.of(unit.functions().getFirst().parameters().getLast()), report.getFirst().anchors());
            assertEquals(List.of(((Declaration) constructor.body().statements().getFirst()).declarators().getFirst()),
                report.getLast().anchors());
            final var use = graph.treeNodes().stream().filter(Variable.class::isInstance).map(Variable.class::cast)
                .filter(v -> v.name().equals("x")).findFirst().orElseThrow();
            refers(graph, use, null);
            assertInstanceOf(com.kniazkov.cpg.tree.IntegerLiteral.class, DirectiveLifecycleChecks.expression(graph, "g"));
        }
    }

    @Test
    void exactCorpusParameterScopeExamples() throws Exception {
        final var configuration = ParserConfiguration.builder(Language.CPP03)
            .sourceProvider(com.kniazkov.cpg.parser.SourceProvider.inMemory(java.util.Map.of("headers/cassert", "void assert(int);\n")))
            .translationUnit(new com.kniazkov.cpg.parser.TranslationUnitOptions(Path.of(""), List.of(Path.of("headers")), List.of())).build();
        try (var parser = new Parser(configuration)) {
            for (final String file : List.of("3.3.2-2/t_3_3_2_2_001.cpp", "3.3.3-1/t_3_3_3_1_001.cpp", "8.3.5-8/t_8_3_5_8_001.cpp")) {
                final String source = Files.readString(Path.of("specifications/cpp/03/tests", file));
                final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("corpus.cpp", source)));
                final var unit = (TranslationUnit) graph.root();
                final String name = file.startsWith("3.3.2") ? "value" : "x";
                final var use = graph.treeNodes().stream().filter(Variable.class::isInstance).map(Variable.class::cast)
                    .filter(v -> v.name().equals(name)).findFirst().orElseThrow();
                final Node target = file.startsWith("3.3.3")
                    ? unit.declarations().stream().filter(Declaration.class::isInstance).map(Declaration.class::cast)
                        .findFirst().orElseThrow().declarators().getFirst()
                    : unit.functions().stream().filter(f -> f.bodyOptional().isPresent()).findFirst().orElseThrow().parameters().getFirst();
                refers(graph, use, target);
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
            final String invalid = Files.readString(Path.of("specifications/cpp/03/tests/3.3.2-2/t_3_3_2_2_002.fail.cpp"));
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("conflict-corpus.cpp", invalid)));
            final var reports = DiagnosticCollector.collect(graph);
            assertEquals(1, reports.size());
            assertEquals("scope.parameterRedeclaration", reports.getFirst().code());
            assertEquals(List.of("x"), reports.getFirst().parameters());
            assertEquals(2, reports.getFirst().fragment().orElseThrow().begin().line());
        }
    }

    private static void refers(final Graph graph, final Node use, final Node declaration) {
        assertEquals(declaration == null ? List.of() : List.of(declaration),
            DirectiveLifecycleChecks.targets(graph, use, Relation.REFERS_TO));
    }
}
