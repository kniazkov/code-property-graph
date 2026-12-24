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
import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.parser.SourceProvider;
import com.kniazkov.cpg.tree.ArraySpecifier;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.ErrorExpression;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.Grouping;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import com.kniazkov.cpg.tree.cpp.Sizeof;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CppDeclarationVisibilityTest {
    @Test
    void completeArrayDeclaratorAndSizeofHaveDifferentTargets() throws Exception {
        final String source = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/lookup/point-of-declaration.cpp"));
        assertEquals("const int n = 3; int f() { int n[n]; return sizeof(n); }\n", source);
        for (final var configuration : List.of(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build(),
            ParserConfiguration.builder(Language.CPP03).build())) {
            try (var parser = new Parser(configuration)) {
                final var original = parser.parse(new StringSource("point.cpp", source));
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var unit = (TranslationUnit) graph.root();
                    final var outer = item(unit.declarations().getFirst());
                    final var local = item(unit.functions().getFirst().body().statements().getFirst());
                    final var array = assertInstanceOf(ArraySpecifier.class, local.modifiers().getLast());
                    final var bound = assertInstanceOf(Variable.class, array.bound().orElseThrow());
                    final Sizeof size;
                    if (configuration.analysisMode() == ParserConfiguration.AnalysisMode.SYNTAX_ONLY) {
                        final var choice = assertInstanceOf(com.kniazkov.cpg.tree.cpp.AmbiguousSizeof.class, returned(unit));
                        assertEquals(choice.fragment(), choice.typeAlternative().fragment());
                        assertEquals(choice.fragment(), choice.expressionAlternative().fragment());
                        final var typeName = choice.typeAlternative().typeId().orElseThrow().typeIdentifier().orElseThrow();
                        assertEquals("n", CppMacroArgumentCountStatementTest.text(source, typeName));
                        assertTrue(DirectiveLifecycleChecks.targets(graph, typeName, Relation.REFERS_TO).isEmpty());
                        size = choice.expressionAlternative();
                    } else {
                        size = assertInstanceOf(Sizeof.class, returned(unit));
                    }
                    final var use = assertInstanceOf(Variable.class, assertInstanceOf(Grouping.class, size.expression().orElseThrow()).expression());
                    assertTrue(order(graph, outer) <= ordinal(graph, bound));
                    assertTrue(ordinal(graph, bound) < order(graph, local));
                    assertTrue(order(graph, local) <= ordinal(graph, use));
                    assertEquals("n", CppMacroArgumentCountStatementTest.text(source, bound));
                    assertEquals("n[n]", CppMacroArgumentCountStatementTest.text(source, local));
                    if (configuration.analysisMode() == ParserConfiguration.AnalysisMode.SYNTAX_ONLY) {
                        refers(graph, bound, null);
                        refers(graph, use, null);
                    } else {
                        refers(graph, bound, outer);
                        refers(graph, use, local);
                        assertTrue(graph.property(size, Properties.UNSIGNED_CONSTANT_VALUE).isEmpty());
                        // The visible named integral constant is not yet a proof of the array bound (#429).
                        assertTrue(DirectiveLifecycleChecks.targets(graph, local, Relation.HAS_TYPE).isEmpty());
                        assertTrue(graph.incoming(use, Relation.DFG_READ).isEmpty());
                    }
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
    }

    @Test
    void groupedPointerDeclaratorBoundaryFollowsItsArraySuffix() throws Exception {
        final String source = "const int n=3; int f(){ int (*n)[n]; return 1; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("group.cpp", source)));
            final var unit = (TranslationUnit) graph.root();
            final var outer = item(unit.declarations().getFirst());
            final var local = item(unit.functions().getFirst().body().statements().getFirst());
            final var array = local.modifiers().stream().filter(ArraySpecifier.class::isInstance)
                .map(ArraySpecifier.class::cast).findFirst().orElseThrow();
            final var bound = assertInstanceOf(Variable.class, array.bound().orElseThrow());
            assertTrue(local.group().isPresent());
            assertTrue(ordinal(graph, local) < ordinal(graph, bound));
            assertTrue(ordinal(graph, bound) < order(graph, local));
            refers(graph, bound, outer);
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        }
    }

    @Test
    void initializerSeesNewNameWithoutProvingItsIndeterminateValueAndListOrdering() throws Exception {
        final String source = "int x=12; int f(){ { int x=x, y=x; log(y); } return x; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("self.cpp", source));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var unit = (TranslationUnit) graph.root();
                final var outer = item(unit.declarations().getFirst());
                final var block = assertInstanceOf(Block.class, unit.functions().getFirst().body().statements().getFirst());
                final var list = assertInstanceOf(Declaration.class, block.statements().getFirst());
                final var inner = list.declarators().getFirst();
                final var y = list.declarators().getLast();
                final var self = assertInstanceOf(Variable.class, inner.initializer().orElseThrow());
                final var other = assertInstanceOf(Variable.class, y.initializer().orElseThrow());
                assertTrue(order(graph, inner) <= ordinal(graph, self));
                assertTrue(ordinal(graph, self) < ordinal(graph, y));
                assertTrue(order(graph, y) <= ordinal(graph, other));
                refers(graph, self, inner);
                refers(graph, other, inner);
                refers(graph, returned(unit), outer);
                assertTrue(graph.incoming(self, Relation.DFG_READ).isEmpty());
                assertTrue(graph.property(self, Properties.CONSTANT_VALUE).isEmpty());
                assertTrue(graph.property(inner, Properties.CONSTANT_VALUE).isEmpty());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void identicalPhysicalOffsetsAcrossIncludesAndNamedCallsUseTranslationOrder() throws Exception {
        final String source = "int n; int f(){\n#include \"before.h\"\nint n=2;\n#include \"after.h\"\nreturn n;\n}\n"
            + "#include \"decl.h\"\nint g(){return target();}\n";
        final var files = Map.of("before.h", "log(n);\n", "after.h", "log(n);\n", "decl.h", " ".repeat(400) + "int target();\n");
        final var configuration = ParserConfiguration.builder(Language.CPP03).sourceProvider(SourceProvider.inMemory(files))
            .analysis(AnalysisResult.REFERS_TO, AnalysisResult.CALLS, AnalysisResult.HAS_TYPE).build();
        try (var parser = new Parser(configuration)) {
            final var original = parser.parse(new StringSource("main.cpp", source));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var unit = (TranslationUnit) graph.root();
                final var outer = item(unit.declarations().getFirst());
                final var f = unit.functions().getFirst();
                final var statements = f.body().statements();
                final var first = assertInstanceOf(Variable.class, ((NamedCall) ((ExpressionStatement) statements.getFirst())
                    .expression().orElseThrow()).arguments().getFirst());
                final var inner = item(statements.get(1));
                final var last = assertInstanceOf(Variable.class, ((NamedCall) ((ExpressionStatement) statements.get(2))
                    .expression().orElseThrow()).arguments().getFirst());
                assertEquals(first.fragment().orElseThrow().begin().offset(), last.fragment().orElseThrow().begin().offset());
                assertEquals("before.h", first.fragment().orElseThrow().source().name());
                assertEquals("after.h", last.fragment().orElseThrow().source().name());
                assertTrue(ordinal(graph, first) < order(graph, inner));
                assertTrue(order(graph, inner) <= ordinal(graph, last));
                refers(graph, first, outer);
                refers(graph, last, inner);
                assertNotSame(CppFunctionMacroExpansionStatementTest.only(graph, first, Relation.FROM_INCLUDE),
                    CppFunctionMacroExpansionStatementTest.only(graph, last, Relation.FROM_INCLUDE));
                final var call = assertInstanceOf(NamedCall.class, DirectiveLifecycleChecks.expression(graph, "g"));
                final var target = unit.functions().stream().filter(function -> function.name().equals("target")).findFirst().orElseThrow();
                assertTrue(graph.property(target, Properties.DECLARATION_OFFSET).orElseThrow() > call.fragment().orElseThrow().begin().offset());
                assertTrue(order(graph, target) < ordinal(graph, call));
                assertEquals(List.of(target), DirectiveLifecycleChecks.targets(graph, call, Relation.CALLS));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void namedCallDoesNotSeeLaterIncludeOccurrence() throws Exception {
        final String source = "int early(){return target();}\n#include \"a.h\"\n"
            + "int after(){return target();}\n#include \"a.h\"\n";
        final var configuration = ParserConfiguration.builder(Language.CPP03)
            .sourceProvider(SourceProvider.inMemory(Map.of("a.h", " ".repeat(350) + "int target();\n"))).build();
        try (var parser = new Parser(configuration)) {
            final var original = parser.parse(new StringSource("calls.cpp", source));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var unit = (TranslationUnit) graph.root();
                final var early = assertInstanceOf(NamedCall.class, DirectiveLifecycleChecks.expression(graph, "early"));
                final var after = assertInstanceOf(NamedCall.class, DirectiveLifecycleChecks.expression(graph, "after"));
                final var declarations = unit.functions().stream().filter(node -> node.name().equals("target")).toList();
                assertEquals(2, declarations.size());
                final var first = declarations.getFirst();
                final var second = declarations.getLast();
                assertNotSame(first, second);
                assertEquals(first.fragment().orElseThrow().begin().offset(), second.fragment().orElseThrow().begin().offset());
                assertTrue(ordinal(graph, early) < order(graph, first));
                assertTrue(order(graph, first) <= ordinal(graph, after));
                assertTrue(ordinal(graph, after) < order(graph, second));
                assertTrue(DirectiveLifecycleChecks.targets(graph, early, Relation.CALLS).isEmpty());
                assertEquals(List.of(first), DirectiveLifecycleChecks.targets(graph, after, Relation.CALLS));
            }
        }
    }

    @Test
    void oneMacroInvocationCanContainSeveralOrderedOccurrences() throws Exception {
        final String source = "#define BOTH int n=n; log(n);\nint n; int f(){ { BOTH } return n; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("macro.cpp", source));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var unit = (TranslationUnit) graph.root();
                final var outer = item(unit.declarations().getFirst());
                final var block = assertInstanceOf(Block.class, unit.functions().getFirst().body().statements().getFirst());
                final var local = item(block.statements().getFirst());
                final var self = assertInstanceOf(Variable.class, local.initializer().orElseThrow());
                final var use = assertInstanceOf(Variable.class, ((NamedCall) ((ExpressionStatement) block.statements().getLast())
                    .expression().orElseThrow()).arguments().getFirst());
                assertEquals(local.fragment().orElseThrow().begin().offset(), self.fragment().orElseThrow().begin().offset());
                assertEquals(self.fragment().orElseThrow().begin().offset(), use.fragment().orElseThrow().begin().offset());
                assertTrue(order(graph, local) <= ordinal(graph, self));
                assertTrue(ordinal(graph, self) < ordinal(graph, use));
                refers(graph, self, local);
                refers(graph, use, local);
                refers(graph, returned(unit), outer);
                assertTrue(graph.incoming(self, Relation.DFG_READ).isEmpty());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void discardedArgumentsUseActualErrorPlaceholderNotInventedOrdinals() throws Exception {
        final String source = "#define LOAD(x) 1\nint a; int f(){\n#include \"before.h\"\nint a=2;\n#include \"after.h\"\nreturn a;\n}";
        final var builder = ParserConfiguration.builder(Language.CPP03)
            .sourceProvider(SourceProvider.inMemory(Map.of("before.h", "LOAD(a,+);\n", "after.h", "LOAD(a,+);\n")));
        try (var parser = new Parser(builder.build())) {
            final var original = parser.parse(new StringSource("recovery.cpp", source));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var unit = (TranslationUnit) graph.root();
                final var outer = item(unit.declarations().getFirst());
                final var statements = unit.functions().getFirst().body().statements();
                final var before = assertInstanceOf(ErrorExpression.class, ((ExpressionStatement) statements.getFirst()).expression().orElseThrow());
                final var inner = item(statements.get(1));
                final var after = assertInstanceOf(ErrorExpression.class, ((ExpressionStatement) statements.get(2)).expression().orElseThrow());
                final var first = assertInstanceOf(Variable.class, before.children("recoveredArgument").getFirst());
                final var second = assertInstanceOf(Variable.class, after.children("recoveredArgument").getFirst());
                assertEquals(first.fragment().orElseThrow().begin().offset(), second.fragment().orElseThrow().begin().offset());
                assertTrue(graph.property(first, Properties.TOKEN_ORDINAL).isEmpty());
                assertTrue(graph.property(second, Properties.TOKEN_ORDINAL).isEmpty());
                assertTrue(before.property(Properties.RECOVERY_ORDINAL).orElseThrow() < order(graph, inner));
                assertTrue(order(graph, inner) <= after.property(Properties.RECOVERY_ORDINAL).orElseThrow());
                refers(graph, first, outer);
                refers(graph, second, inner);
                for (final var use : List.of(first, second)) {
                    assertTrue(graph.edges(use).stream().noneMatch(e -> e.relation().isDataFlow()
                        || e.relation().name().startsWith("CFG_") || e.relation() == Relation.CALLS));
                    for (final var relation : List.of(Relation.DFG_READ, Relation.DFG_WRITE, Relation.CFG_EVALUATES, Relation.CFG_NEXT)) {
                        assertTrue(graph.incoming(use, relation).isEmpty());
                    }
                }
                assertEquals(2, DiagnosticCollector.collect(graph).size());
                final var replacement = new Variable(first.fragment().orElseThrow(), first.name());
                final var replaced = assertInstanceOf(TranslationUnit.class,
                    com.kniazkov.cpg.algorithms.NodeReplacer.replace(unit, Map.of(first, replacement)).orElseThrow());
                final var cloned = assertInstanceOf(ErrorExpression.class,
                    ((ExpressionStatement) replaced.functions().getFirst().body().statements().getFirst()).expression().orElseThrow());
                assertSame(replacement, cloned.children("recoveredArgument").getFirst());
                assertEquals(before.property(Properties.RECOVERY_ORDINAL), cloned.property(Properties.RECOVERY_ORDINAL));
            }
        }
    }

    private static Node returned(final TranslationUnit unit) {
        return assertInstanceOf(Return.class, unit.functions().getFirst().body().statements().getLast()).expression().orElseThrow();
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
    private static void refers(final Graph graph, final Node use, final Node declaration) {
        assertEquals(declaration == null ? List.of() : List.of(declaration),
            DirectiveLifecycleChecks.targets(graph, use, Relation.REFERS_TO));
    }
}
