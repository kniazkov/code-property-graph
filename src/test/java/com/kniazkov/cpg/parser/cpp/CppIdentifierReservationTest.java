/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.NodeReplacer;
import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.IdentifierReservation;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringLiteral;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CppIdentifierReservationTest {

    @Test
    void exactIssueExampleDistinguishesGlobalAndBlockNamesWithoutRejectingIdentifiers() throws Exception {
        final String source = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/declarations/reserved-identifiers.cpp"));
        assertEquals("int _local; int f() { int _value = 1; return _value; }\n", source);
        final var lexed = CppLexer.lex(new StringSource(source)).tokens();
        assertEquals(List.of("_local", "_value", "_value"), lexed.stream()
            .filter(token -> token.kind() == CppToken.Kind.IDENTIFIER && token.spelling().startsWith("_"))
            .map(CppToken::spelling).toList());
        for (final var config : List.of(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build(),
            ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.DECLARATIONS).build(),
            ParserConfiguration.builder(Language.CPP03).build())) {
            try (var parser = new Parser(config)) {
                final var original = parser.parse(source);
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var unit = (TranslationUnit) graph.root();
                    final var global = CppGlobalDeclarationsTest.global(graph, 0).declarators().getFirst();
                    final var f = unit.functions().getFirst();
                    final var local = assertInstanceOf(Declaration.class, f.body().statements().getFirst()).declarators().getFirst();
                    final var use = assertInstanceOf(Variable.class, assertInstanceOf(Return.class, f.body().statements().getLast()).expression().orElseThrow());
                    assertEquals("_local", global.name());
                    assertEquals("_value", local.name());
                    assertEquals("_value", use.name());
                    assertEquals("_local", CppMacroArgumentCountStatementTest.text(source, global));
                    assertEquals("_value", CppMacroArgumentCountStatementTest.text(source, use));
                    assertEquals(1, assertInstanceOf(IntegerLiteral.class, local.initializer().orElseThrow()).value());
                    assertTrue(global.property(Properties.IDENTIFIER_RESERVATION).isEmpty());
                    assertTrue(local.property(Properties.IDENTIFIER_RESERVATION).isEmpty());
                    if (config.analysisMode() == ParserConfiguration.AnalysisMode.SYNTAX_ONLY) {
                        assertTrue(graph.identifierReservation(global).isEmpty());
                        assertTrue(graph.identifierReservation(local).isEmpty());
                    } else {
                        expect(graph, global, IdentifierReservation.RESERVED_IN_GLOBAL_NAMESPACE);
                        expect(graph, local, IdentifierReservation.NOT_RESERVED_BY_SPELLING);
                        expect(graph, f, IdentifierReservation.NOT_RESERVED_BY_SPELLING);
                    }
                    if (config.analysisMode() == ParserConfiguration.AnalysisMode.FULL) {
                        assertEquals(ComputedType.Kind.INT, CppLiteralKindsStatementTest.kind(graph, global));
                        assertEquals(ComputedType.Kind.INT, CppLiteralKindsStatementTest.kind(graph, local));
                        assertSame(local, CppFunctionMacroExpansionStatementTest.only(graph, use, Relation.REFERS_TO));
                    }
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
    }

    @Test
    void allUseReservationOverridesScopeAndCanonicalMacroSpellingIsUsed() throws Exception {
        final String actual = "#define NAME _lower\nint NAME; int ordinary; int _Upper; int has__mark;"
            + " class _tag { int _field; int _Member; int mid__field; }; "
            + "int _func(int _p){ int __local; int trailing__; int user_\\u00e9; int a__\\u00e9; return 0; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(actual);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var unit = (TranslationUnit) graph.root();
                final var macroGlobal = CppGlobalDeclarationsTest.global(graph, 0).declarators().getFirst();
                assertEquals("_lower", macroGlobal.name());
                assertEquals("NAME", CppMacroArgumentCountStatementTest.text(actual, macroGlobal));
                expect(graph, macroGlobal, IdentifierReservation.RESERVED_IN_GLOBAL_NAMESPACE);
                expect(graph, CppGlobalDeclarationsTest.global(graph, 1).declarators().getFirst(), IdentifierReservation.NOT_RESERVED_BY_SPELLING);
                expect(graph, CppGlobalDeclarationsTest.global(graph, 2).declarators().getFirst(), IdentifierReservation.RESERVED_FOR_ANY_USE);
                expect(graph, CppGlobalDeclarationsTest.global(graph, 3).declarators().getFirst(), IdentifierReservation.RESERVED_FOR_ANY_USE);
                final var clazz = unit.classes().getFirst();
                expect(graph, clazz, IdentifierReservation.RESERVED_IN_GLOBAL_NAMESPACE);
                final var fields = clazz.members().stream().filter(Declaration.class::isInstance)
                    .map(Declaration.class::cast).map(group -> group.declarators().getFirst()).toList();
                assertEquals(List.of(IdentifierReservation.NOT_RESERVED_BY_SPELLING,
                    IdentifierReservation.RESERVED_FOR_ANY_USE, IdentifierReservation.RESERVED_FOR_ANY_USE),
                    fields.stream().map(item -> graph.identifierReservation(item).orElseThrow()).toList());
                final var fn = unit.functions().getFirst();
                expect(graph, fn, IdentifierReservation.RESERVED_IN_GLOBAL_NAMESPACE);
                expect(graph, fn.parameters().getFirst(), IdentifierReservation.NOT_RESERVED_BY_SPELLING);
                final var locals = fn.body().statements().stream().filter(Declaration.class::isInstance)
                    .map(Declaration.class::cast).map(group -> group.declarators().getFirst()).toList();
                assertEquals(List.of("__local", "trailing__", "user_é", "a__é"), locals.stream().map(Declarator::name).toList());
                assertEquals(List.of(IdentifierReservation.RESERVED_FOR_ANY_USE, IdentifierReservation.RESERVED_FOR_ANY_USE,
                    IdentifierReservation.NOT_RESERVED_BY_SPELLING, IdentifierReservation.RESERVED_FOR_ANY_USE),
                    locals.stream().map(item -> graph.identifierReservation(item).orElseThrow()).toList());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void predefinedMacrosRetainTheirLegalExpansionAndProtectedWriteDiagnostics() throws Exception {
        final String text = "#define __LINE__ 55\nint line(){return __LINE__;}\nint revision(){return __cplusplus;}\nconst char *file(){return __FILE__;}\n";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("macros.cpp", text));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var unit = (TranslationUnit) graph.root();
                assertEquals(2, assertInstanceOf(IntegerLiteral.class, DirectiveLifecycleChecks.expression(graph, "line")).value());
                assertEquals(199711, assertInstanceOf(IntegerLiteral.class, DirectiveLifecycleChecks.expression(graph, "revision")).value());
                assertEquals("macros.cpp", assertInstanceOf(StringLiteral.class, DirectiveLifecycleChecks.expression(graph, "file")).value());
                for (final Function function : unit.functions()) {
                    expect(graph, function, IdentifierReservation.NOT_RESERVED_BY_SPELLING);
                }
                final var reports = DiagnosticCollector.collect(graph);
                assertEquals(1, reports.size());
                final var report = reports.getFirst();
                assertEquals("preprocessing.protectedMacro", report.code());
                assertEquals(List.of("#define", "__LINE__"), report.parameters());
                assertEquals(0, report.fragment().orElseThrow().begin().offset());
                // Built-in macro uses are not named declaration occurrences.
                assertTrue(graph.nodes().stream().filter(node -> !(node instanceof Declarator || node instanceof Function))
                    .allMatch(node -> graph.identifierReservation(node).isEmpty()));
            }
            final var legal = parser.parse("int f(){return __LINE__ + __cplusplus;}");
            assertTrue(DiagnosticCollector.collect(legal).isEmpty());
            expect(legal, ((TranslationUnit) legal.root()).functions().getFirst(), IdentifierReservation.NOT_RESERVED_BY_SPELLING);
        }
    }

    @Test
    void descriptorsBuilderAndReplacementRetainNameSyntaxWithoutInventingDerivedFacts() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse("int _global, ordinary; class C {}; int f(){}");
            final var unit = (TranslationUnit) graph.root();
            final var group = CppGlobalDeclarationsTest.global(graph, 0);
            final var first = group.declarators().getFirst();
            final var role = group.type().children().stream()
                .filter(child -> child.tag().equals(com.kniazkov.cpg.tree.Identifiers.DECLARATOR)).findFirst().orElseThrow();
            assertTrue(group.typeIdentifier().isEmpty());
            assertSame(group.initDeclarators(), group.children(role.tag()));
            final var built = new Declaration.DeclarationBuilder().setTypeName("int").setInitDeclarators(group.initDeclarators()).create();
            assertSame(first, built.children(role.tag()).getFirst());
            final var replacement = new Declarator(null, "changed");
            final var changed = assertInstanceOf(TranslationUnit.class, NodeReplacer.replace(unit, Map.of(first, replacement)).orElseThrow());
            final var current = assertInstanceOf(Declaration.class, changed.declarations().getFirst());
            assertEquals(List.of("changed", "ordinary"), CppGlobalDeclarationsTest.names(current));
            assertSame(unit.functions().getFirst(), changed.functions().getFirst());
            assertSame(unit.classes().getFirst(), changed.classes().getFirst());
            assertTrue(replacement.property(Properties.IDENTIFIER_RESERVATION).isEmpty());
            assertTrue(graph.identifierReservation(replacement).isEmpty());
            expect(graph, first, IdentifierReservation.RESERVED_IN_GLOBAL_NAMESPACE);
        }
    }

    static void expect(final Graph graph, final Node node, final IdentifierReservation category) {
        assertEquals(category, graph.identifierReservation(node).orElseThrow());
        assertEquals(category.name(), graph.property(node, Properties.IDENTIFIER_RESERVATION).orElseThrow());
        assertEquals(category != IdentifierReservation.NOT_RESERVED_BY_SPELLING, category.isReserved());
    }
}
