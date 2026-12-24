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
import com.kniazkov.cpg.parser.TranslationUnitOptions;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.ErrorDeclarator;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Project;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.Scope;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CppBlockScopesTest {
    @Test
    void exactFixtureIndexesOnlyImmediateDeclarationsAndRestoresOuterName() throws Exception {
        final String source = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/lookup/block-scopes.cpp"));
        assertEquals("int a; int f() { int a = 1; { int a = 2; log(a); } return a; }\n", source);
        for (final var configuration : List.of(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build(),
            ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.REFERS_TO).build(),
            ParserConfiguration.builder(Language.CPP03).build())) {
            try (var parser = new Parser(configuration)) {
                final var original = parser.parse(new StringSource("scopes.cpp", source));
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var unit = (TranslationUnit) graph.root();
                    final var global = item(unit.declarations().getFirst());
                    final var f = unit.functions().getFirst();
                    final var body = f.body();
                    final var local = item(body.statements().getFirst());
                    final var nested = assertInstanceOf(Block.class, body.statements().get(1));
                    final var inner = item(nested.statements().getFirst());
                    final var call = assertInstanceOf(NamedCall.class, ((ExpressionStatement) nested.statements().getLast()).expression().orElseThrow());
                    final var innerUse = assertInstanceOf(Variable.class, call.arguments().getFirst());
                    final var outerUse = assertInstanceOf(Variable.class, ((Return) body.statements().getLast()).expression().orElseThrow());
                    assertNotSame(global, local);
                    assertNotSame(local, inner);
                    assertEquals(List.of("a", "a = 1", "a = 2"),
                        List.of(global, local, inner).stream().map(node -> CppMacroArgumentCountStatementTest.text(source, node)).toList());
                    assertEquals("a", CppMacroArgumentCountStatementTest.text(source, innerUse));
                    assertEquals("a", CppMacroArgumentCountStatementTest.text(source, outerUse));
                    if (configuration.analysisMode() == ParserConfiguration.AnalysisMode.SYNTAX_ONLY) {
                        assertTrue(graph.nodes().stream().noneMatch(Scope.class::isInstance));
                        assertTrue(DirectiveLifecycleChecks.targets(graph, innerUse, Relation.REFERS_TO).isEmpty());
                        assertTrue(DirectiveLifecycleChecks.targets(graph, outerUse, Relation.REFERS_TO).isEmpty());
                    } else {
                        final var rootScope = scope(graph, unit, null);
                        final var functionScope = scope(graph, f, rootScope);
                        final var bodyScope = scope(graph, body, functionScope);
                        final var innerScope = scope(graph, nested, bodyScope);
                        assertEquals(Set.of(rootScope, functionScope, bodyScope, innerScope),
                            Set.copyOf(graph.nodes().stream().filter(Scope.class::isInstance).map(Scope.class::cast).toList()));
                        declares(graph, rootScope, global, f);
                        declares(graph, functionScope);
                        declares(graph, bodyScope, local);
                        declares(graph, innerScope, inner);
                        assertSame(rootScope, graph.scope(global).orElseThrow());
                        assertSame(bodyScope, graph.scope(outerUse).orElseThrow());
                        assertSame(innerScope, graph.scope(innerUse).orElseThrow());
                        refers(graph, innerUse, inner);
                        refers(graph, outerUse, local);
                    }
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
    }

    @Test
    void pointOfSimpleDeclarationHidingAndOutOfBlockUsesAreConservative() throws Exception {
        final String source = "int a; int f(){ log(a); int a=1; { log(a); int a=2,b=3; log(a,b); } "
            + "log(a); b; unknown; return a; } int g(){return a;}";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("visibility.cpp", source));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var unit = (TranslationUnit) graph.root();
                final var global = item(unit.declarations().getFirst());
                final var f = unit.functions().getFirst();
                final var body = f.body();
                final var local = item(body.statements().get(1));
                final var nested = assertInstanceOf(Block.class, body.statements().get(2));
                final var declaration = assertInstanceOf(Declaration.class, nested.statements().get(1));
                final var inner = declaration.declarators().getFirst();
                final var b = declaration.declarators().getLast();
                final var rootScope = scope(graph, unit, null);
                final var functionScope = scope(graph, f, rootScope);
                final var bodyScope = scope(graph, body, functionScope);
                final var innerScope = scope(graph, nested, bodyScope);
                declares(graph, rootScope, global, f, unit.functions().getLast());
                declares(graph, bodyScope, local);
                declares(graph, innerScope, inner, b);
                final var aUses = uses(graph, "a");
                assertEquals(6, aUses.size());
                final var expected = List.of(global, local, inner, local, local, global);
                for (int i = 0; i < aUses.size(); i++) refers(graph, aUses.get(i), expected.get(i));
                final var bUses = uses(graph, "b");
                assertEquals(2, bUses.size());
                refers(graph, bUses.getFirst(), b);
                refers(graph, bUses.getLast(), null);
                refers(graph, uses(graph, "unknown").getFirst(), null);
                for (final var named : List.of(global, local, inner, b)) {
                    assertEquals(named.fragment().orElseThrow().begin().offset() + named.name().length(),
                        graph.property(named, Properties.DECLARATION_OFFSET).orElseThrow());
                    assertTrue(graph.property(named, Properties.DECLARATION_ORDER).isPresent());
                }
                // Missing context can make a name unavailable; never select the sibling's declaration.
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void declarationScopesOfClassFunctionAndNestedBlocksDoNotLeak() throws Exception {
        final String source = "class C { int m; public: int f(int p){ int q; {int r; log(r);} return p; } }; "
            + "int g(int x){ int y; return x; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("nested.cpp", source)));
            final var unit = (TranslationUnit) graph.root();
            final var clazz = unit.classes().getFirst();
            final var member = item(clazz.members().stream().filter(Declaration.class::isInstance).findFirst().orElseThrow());
            final var f = clazz.members().stream().filter(Function.class::isInstance).map(Function.class::cast).findFirst().orElseThrow();
            final var g = unit.functions().getFirst();
            final var p = f.parameters().getFirst();
            final var q = item(f.body().statements().getFirst());
            final var nested = assertInstanceOf(Block.class, f.body().statements().get(1));
            final var r = item(nested.statements().getFirst());
            final var x = g.parameters().getFirst();
            final var y = item(g.body().statements().getFirst());
            final var global = scope(graph, unit, null);
            final var classScope = scope(graph, clazz, global);
            final var methodScope = scope(graph, f, classScope);
            final var methodBody = scope(graph, f.body(), methodScope);
            final var localScope = scope(graph, nested, methodBody);
            final var freeScope = scope(graph, g, global);
            final var freeBody = scope(graph, g.body(), freeScope);
            declares(graph, global, clazz, g);
            declares(graph, classScope, member, f);
            declares(graph, methodScope, p);
            declares(graph, methodBody, q);
            declares(graph, localScope, r);
            declares(graph, freeScope, x);
            declares(graph, freeBody, y);
            refers(graph, uses(graph, "r").getFirst(), r);
            refers(graph, uses(graph, "p").getFirst(), p);
            refers(graph, uses(graph, "x").getFirst(), x);
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        }
    }

    @Test
    void repeatedTranslationUnitsAndInvalidDeclaratorSlotsDoNotCreateForeignNames() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final var options = TranslationUnitOptions.DEFAULT;
            final var project = parser.parseProjectUnits(List.of(
                new Parser.ProjectInput(new StringSource("same.cpp", "int a; int f(){return a;}"), options),
                new Parser.ProjectInput(new StringSource("same.cpp", "int g(){return a;}"), options)));
            for (final var graph : List.of(project, DirectiveLifecycleChecks.roundTrip(project))) {
                final var units = assertInstanceOf(Project.class, graph.root()).translationUnits();
                final var first = units.getFirst();
                final var second = units.getLast();
                final var a = item(first.declarations().getFirst());
                final var f = first.functions().getFirst();
                final var g = second.functions().getFirst();
                final var one = scope(graph, first, null);
                final var two = scope(graph, second, null);
                assertNotSame(one, two);
                declares(graph, one, a, f);
                declares(graph, two, g);
                refers(graph, ((Return) f.body().statements().getFirst()).expression().orElseThrow(), a);
                refers(graph, ((Return) g.body().statements().getFirst()).expression().orElseThrow(), null);
            }
            final String damaged = "int a=1,, * , bad+2, b=3, ; int f() { return b; }";
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("damaged.cpp", damaged)));
            final var unit = (TranslationUnit) graph.root();
            final var group = assertInstanceOf(Declaration.class, unit.declarations().getFirst());
            final var a = group.declarators().getFirst();
            final var b = group.declarators().getLast();
            declares(graph, scope(graph, unit, null), a, b, unit.functions().getFirst());
            assertEquals(4, DiagnosticCollector.collect(graph).size());
            assertTrue(DiagnosticCollector.collect(graph).stream().allMatch(d -> d.code().equals("expectedToken")));
            for (final Node slot : group.initDeclarators()) {
                if (slot instanceof ErrorDeclarator error) {
                    assertTrue(graph.incoming(error, Relation.DECLARES).isEmpty());
                    final var diagnostic = DiagnosticCollector.findings(graph).stream().filter(f -> f.anchors().contains(error))
                        .findFirst().orElseThrow().diagnostic();
                    assertEquals(error.diagnosticFragment().orElseThrow().begin(), diagnostic.fragment().orElseThrow().begin());
                    assertEquals(error.diagnosticFragment().orElseThrow().end(), diagnostic.fragment().orElseThrow().end());
                }
            }
            assertEquals(List.of("a", "b"), group.declarators().stream().map(Declarator::name).toList());
            refers(graph, DirectiveLifecycleChecks.expression(graph, "f"), b);
        }
    }

    private static List<Variable> uses(final Graph graph, final String name) {
        return graph.treeNodes().stream().filter(Variable.class::isInstance).map(Variable.class::cast)
            .filter(v -> v.name().equals(name)).sorted(Comparator.comparingInt(v -> v.fragment().orElseThrow().begin().offset())).toList();
    }
    private static Declarator item(final Node declaration) {
        return assertInstanceOf(Declaration.class, declaration).declarators().getFirst();
    }
    private static Scope scope(final Graph graph, final Node owner, final Scope parent) {
        final var scopes = DirectiveLifecycleChecks.targets(graph, owner, Relation.HAS_SCOPE);
        assertEquals(1, scopes.size());
        final var result = assertInstanceOf(Scope.class, scopes.getFirst());
        assertSame(result, graph.scope(owner).orElseThrow());
        assertEquals(owner.fragment().orElseThrow().begin(), result.fragment().orElseThrow().begin());
        assertEquals(owner.fragment().orElseThrow().end(), result.fragment().orElseThrow().end());
        assertEquals(parent == null ? List.of() : List.of(parent), DirectiveLifecycleChecks.targets(graph, result, Relation.PARENT_SCOPE));
        assertEquals(Set.of(owner), graph.incoming(result, Relation.HAS_SCOPE));
        return result;
    }
    private static void declares(final Graph graph, final Scope scope, final Node... names) {
        assertEquals(Set.of(names), Set.copyOf(DirectiveLifecycleChecks.targets(graph, scope, Relation.DECLARES)));
        for (final Node name : names) assertEquals(Set.of(scope), graph.incoming(name, Relation.DECLARES));
    }
    private static void refers(final Graph graph, final Node use, final Node target) {
        assertEquals(target == null ? List.of() : List.of(target), DirectiveLifecycleChecks.targets(graph, use, Relation.REFERS_TO));
    }
}
