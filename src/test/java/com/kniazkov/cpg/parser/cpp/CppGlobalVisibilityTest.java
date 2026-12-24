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
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.parser.SourceProvider;
import com.kniazkov.cpg.tree.BinaryOperator;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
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

class CppGlobalVisibilityTest {
    @Test
    void exactFixtureAndHeaderPlacementPreserveOnlyVisibleTargets() throws Exception {
        final String source = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/lookup/global-visibility.cpp"));
        assertEquals("int n; int f() { int x = n; int n = 4; return x + n; }\n", source);
        final String function = source.substring("int n; ".length());
        final String header = " ".repeat(200) + "int n;\n";
        final var configuration = ParserConfiguration.builder(Language.CPP03)
            .sourceProvider(SourceProvider.inMemory(Map.of("global.h", header))).build();
        try (var parser = new Parser(configuration)) {
            for (final String input : List.of(source, function + "int n;\n",
                "#include \"global.h\"\n" + function, function + "#include \"global.h\"\n")) {
                final var original = parser.parse(new StringSource("lookup.cpp", input));
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var unit = (TranslationUnit) graph.root();
                    final var outer = item(unit.declarations().stream().filter(Declaration.class::isInstance).findFirst().orElseThrow());
                    final var f = unit.functions().getFirst();
                    final var statements = f.body().statements();
                    final var x = item(statements.getFirst());
                    final var local = item(statements.get(1));
                    final var first = assertInstanceOf(Variable.class, x.initializer().orElseThrow());
                    final var sum = assertInstanceOf(BinaryOperator.class, ((Return) statements.getLast()).expression().orElseThrow());
                    final var last = assertInstanceOf(Variable.class, sum.right());
                    final boolean before = input.startsWith("int n;") || input.startsWith("#include");
                    assertEquals(before, order(graph, outer) <= ordinal(graph, first));
                    assertTrue(ordinal(graph, first) < order(graph, local));
                    assertTrue(order(graph, local) <= ordinal(graph, last));
                    assertNotSame(outer, local);
                    refers(graph, first, before ? outer : null);
                    refers(graph, sum.left(), x);
                    refers(graph, last, local);
                    assertEquals("n", CppMacroArgumentCountStatementTest.text(input, first));
                    assertEquals("n", CppMacroArgumentCountStatementTest.text(input, last));
                    assertEquals("n = 4", CppMacroArgumentCountStatementTest.text(input, local));
                    if (input.contains("#include")) {
                        assertEquals("global.h", outer.fragment().orElseThrow().source().name());
                        assertEquals(200, outer.fragment().orElseThrow().begin().offset() - "int ".length());
                        assertEquals(1, DirectiveLifecycleChecks.targets(graph, outer, Relation.FROM_INCLUDE).size());
                    }
                    final var globalScope = graph.scope(unit).orElseThrow();
                    assertEquals(Set.of(outer, f), Set.copyOf(DirectiveLifecycleChecks.targets(graph, globalScope, Relation.DECLARES)));
                    assertTrue(DirectiveLifecycleChecks.targets(graph, globalScope, Relation.PARENT_SCOPE).isEmpty());
                    assertSame(globalScope, graph.scope(outer).orElseThrow());
                    assertEquals(1, DirectiveLifecycleChecks.targets(graph, outer, Relation.HAS_TYPE).size());
                    assertEquals(1, DirectiveLifecycleChecks.targets(graph, local, Relation.HAS_TYPE).size());
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
    }

    @Test
    void globalInitializersAndUndefinedNamesDoNotGetLaterOrInventedTargets() throws Exception {
        final var configuration = ParserConfiguration.builder(Language.CPP03)
            .sourceProvider(SourceProvider.inMemory(Map.of("headers/cassert", "void assert(int);\n")))
            .translationUnit(new com.kniazkov.cpg.parser.TranslationUnitOptions(Path.of(""), List.of(Path.of("headers")), List.of())).build();
        try (var parser = new Parser(configuration)) {
            for (final String file : List.of("3.4.1-4/t_3_4_1_4_001.cpp", "3.4.1-4/t_3_4_1_4_002.fail.cpp")) {
                final String source = Files.readString(Path.of("specifications/cpp/03/tests", file));
                final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("global.cpp", source)));
                final var first = declaration(graph, "first");
                final var second = declaration(graph, "second");
                final var use = assertInstanceOf(Variable.class,
                    assertInstanceOf(BinaryOperator.class, second.initializer().orElseThrow()).left());
                final boolean before = !file.contains(".fail.");
                assertEquals(before, order(graph, first) <= ordinal(graph, use));
                refers(graph, use, before ? first : null);
                assertEquals("first", CppMacroArgumentCountStatementTest.text(source, use));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
            final String undefined = Files.readString(Path.of("specifications/cpp/03/tests/3.4.1-1/t_3_4_1_1_002.fail.cpp"));
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("undefined.cpp", undefined)));
            final var use = assertInstanceOf(Variable.class, DirectiveLifecycleChecks.expression(graph, "main"));
            assertEquals("missing_name", use.name());
            refers(graph, use, null);
            // An incomplete translation context is not by itself proof of a mandatory diagnostic.
            assertEquals("missing_name", CppMacroArgumentCountStatementTest.text(undefined, use));
        }
    }

    @Test
    void firstMatchingScopeStopsEvenForIncompatibleOrAmbiguousCandidates() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            for (final String inner : List.of("int *n;", "typedef int n;", "int n; int n;")) {
                final String source = "int n; int f(){ { " + inner + " n; } return n; }";
                final var original = parser.parse(new StringSource("hiding.cpp", source));
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var unit = (TranslationUnit) graph.root();
                    final var global = item(unit.declarations().getFirst());
                    final var uses = graph.treeNodes().stream().filter(Variable.class::isInstance).map(Variable.class::cast)
                        .filter(v -> v.name().equals("n")).sorted(Comparator.comparingInt(v -> ordinal(graph, v))).toList();
                    assertEquals(2, uses.size());
                    final var scope = graph.scope(uses.getFirst()).orElseThrow();
                    final var candidates = DirectiveLifecycleChecks.targets(graph, scope, Relation.DECLARES);
                    assertEquals(inner.equals("int n; int n;") ? 2 : 1, candidates.size());
                    assertFalse(candidates.contains(global));
                    refers(graph, uses.getFirst(), inner.equals("int *n;") ? candidates.getFirst() : null);
                    refers(graph, uses.getLast(), global);
                }
            }
            final String source = "int target(int p); int f(){ {int target; target(1);} return target(1); }";
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("call.cpp", source)));
            final var calls = graph.treeNodes().stream().filter(com.kniazkov.cpg.tree.NamedCall.class::isInstance)
                .map(com.kniazkov.cpg.tree.NamedCall.class::cast).sorted(Comparator.comparingInt(c -> ordinal(graph, c))).toList();
            assertEquals(2, calls.size());
            final var unit = (TranslationUnit) graph.root();
            final var target = unit.functions().stream().filter(f -> f.name().equals("target")).findFirst().orElseThrow();
            assertTrue(DirectiveLifecycleChecks.targets(graph, calls.getFirst(), Relation.CALLS).isEmpty());
            assertEquals(List.of(target), DirectiveLifecycleChecks.targets(graph, calls.getLast(), Relation.CALLS));
        }
    }

    @Test
    void failedTypeCheckDoesNotRetryOuterLookupAndLaterUseRecovers() throws Exception {
        final String source = "int *n; int f(){ { int n; *n; } return *n; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("incompatible.cpp", source));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var unit = (TranslationUnit) graph.root();
                final var outer = item(unit.declarations().stream().filter(Declaration.class::isInstance).findFirst().orElseThrow());
                final var innerBlock = assertInstanceOf(com.kniazkov.cpg.tree.Block.class,
                    unit.functions().getFirst().body().statements().getFirst());
                final var local = item(innerBlock.statements().getFirst());
                final var uses = graph.treeNodes().stream().filter(Variable.class::isInstance).map(Variable.class::cast)
                    .sorted(Comparator.comparingInt(v -> ordinal(graph, v))).toList();
                assertEquals(2, uses.size());
                refers(graph, uses.getFirst(), local);
                refers(graph, uses.getLast(), outer);
                final var diagnostics = DiagnosticCollector.collect(graph);
                assertEquals(1, diagnostics.size());
                final var error = diagnostics.getFirst();
                assertEquals("type.invalidDereference", error.code());
                assertEquals(List.of("INT"), error.parameters());
                final var span = error.fragment().orElseThrow();
                assertEquals(source.indexOf("*n; }"), span.begin().offset());
                assertEquals(span.begin().offset() + 2, span.end().offset());
                final var returned = ((Return) unit.functions().getFirst().body().statements().getLast()).expression().orElseThrow();
                assertEquals(1, DirectiveLifecycleChecks.targets(graph, returned, Relation.HAS_TYPE).size());
            }
        }
    }

    @Test
    void corpusGlobalNameHasRootScopeAndInnerNameHidesGlobal() throws Exception {
        final var configuration = ParserConfiguration.builder(Language.CPP03)
            .sourceProvider(SourceProvider.inMemory(Map.of("headers/cassert", "void assert(int);\n")))
            .translationUnit(new com.kniazkov.cpg.parser.TranslationUnitOptions(Path.of(""), List.of(Path.of("headers")), List.of())).build();
        try (var parser = new Parser(configuration)) {
            for (final String file : List.of("3.3.5-3/t_3_3_5_3_001.cpp", "3.4.1-1/t_3_4_1_1_001.cpp")) {
                final String source = Files.readString(Path.of("specifications/cpp/03/tests", file));
                final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("corpus.cpp", source)));
                final boolean counter = file.startsWith("3.3.5");
                final String name = counter ? "counter" : "x";
                final var unit = (TranslationUnit) graph.root();
                final var global = declaration(graph, name);
                final var scope = graph.scope(unit).orElseThrow();
                assertSame(scope, graph.scope(global).orElseThrow());
                assertTrue(DirectiveLifecycleChecks.targets(graph, scope, Relation.PARENT_SCOPE).isEmpty());
                final var use = graph.treeNodes().stream().filter(Variable.class::isInstance).map(Variable.class::cast)
                    .filter(v -> v.name().equals(name)).findFirst().orElseThrow();
                assertTrue(order(graph, global) <= ordinal(graph, use));
                final var target = counter ? global : item(unit.functions().stream().filter(f -> f.name().equals("main"))
                    .findFirst().orElseThrow().body().statements().getFirst());
                refers(graph, use, target);
                assertEquals(counter, target == global);
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    private static Declarator declaration(final Graph graph, final String name) {
        return graph.treeNodes().stream().filter(Declarator.class::isInstance).map(Declarator.class::cast)
            .filter(d -> d.name().equals(name)).min(Comparator.comparingInt(d -> ordinal(graph, d))).orElseThrow();
    }
    private static Declarator item(final Node declaration) {
        return assertInstanceOf(Declaration.class, declaration).declarators().getFirst();
    }
    private static int order(final Graph graph, final Node node) {
        return graph.property(node, Properties.DECLARATION_ORDER).orElseThrow();
    }
    private static int ordinal(final Graph graph, final Node node) {
        return graph.property(node, Properties.TOKEN_ORDINAL).orElseThrow();
    }
    private static void refers(final Graph graph, final Node use, final Node target) {
        assertEquals(target == null ? List.of() : List.of(target), DirectiveLifecycleChecks.targets(graph, use, Relation.REFERS_TO));
        if (target != null) {
            assertEquals(1, DirectiveLifecycleChecks.targets(graph, use, Relation.REFERS_TO).size());
        }
    }
}
