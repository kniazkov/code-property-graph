/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.NodeReplacer;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.Call;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.ErrorDeclaration;
import com.kniazkov.cpg.tree.ErrorDeclarator;
import com.kniazkov.cpg.tree.ErrorExpression;
import com.kniazkov.cpg.tree.ErrorLocation;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.InitDeclaratorOccurrenceType;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(30)
class CppGlobalDeclarationsTest {

    @Test
    void exactIssueExampleHasTwoNamedObjectsInOneDeclarationAndFollowingFunction() throws Exception {
        final String text = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/declarations/global-objects.cpp"));
        assertEquals("int a = 1, b = 2; int f() { return b; }\n", text);
        for (final var cfg : List.of(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build(),
            ParserConfiguration.builder(Language.CPP03).build())) {
            try (var parser = new Parser(cfg)) {
                final var original = parser.parse(new StringSource("global.cpp", text));
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var unit = (TranslationUnit) graph.root();
                    assertEquals(2, unit.declarations().size());
                    final var declaration = global(graph, 0);
                    final var f = assertInstanceOf(Function.class, unit.declarations().getLast());
                    assertSame(f, unit.functions().getFirst());
                    assertSame(unit, graph.parent(declaration).orElseThrow());
                    assertEquals("int", declaration.typeName());
                    assertEquals("int", declaration.typeSpelling());
                    assertEquals("int a = 1, b = 2;", CppMacroArgumentCountStatementTest.text(text, declaration));
                    assertEquals(List.of("a", "b"), names(declaration));
                    assertSame(declaration.initDeclarators(), declaration.children(Identifiers.DECLARATOR));
                    assertEquals(2, declaration.initDeclarators().size());
                    final var a = declaration.declarators().getFirst();
                    final var b = declaration.declarators().getLast();
                    assertSame(a, declaration.initDeclarators().getFirst());
                    assertSame(b, declaration.initDeclarators().getLast());
                    assertNotSame(a, b);
                    assertEquals("a = 1", CppMacroArgumentCountStatementTest.text(text, a));
                    assertEquals("b = 2", CppMacroArgumentCountStatementTest.text(text, b));
                    final var one = assertInstanceOf(IntegerLiteral.class, a.initializer().orElseThrow());
                    final var two = assertInstanceOf(IntegerLiteral.class, b.initializer().orElseThrow());
                    assertEquals(1, one.value());
                    assertEquals(2, two.value());
                    assertNotSame(one, two);
                    assertTrue(a.property(Properties.DECLARATION_ORDER).orElseThrow() < b.property(Properties.TOKEN_ORDINAL).orElseThrow());
                    final var use = assertInstanceOf(Variable.class, DirectiveLifecycleChecks.expression(graph, "f"));
                    assertEquals("b", use.name());
                    if (cfg.analysisMode() == ParserConfiguration.AnalysisMode.SYNTAX_ONLY) {
                        assertTrue(DirectiveLifecycleChecks.targets(graph, a, Relation.HAS_TYPE).isEmpty());
                        assertTrue(DirectiveLifecycleChecks.targets(graph, use, Relation.REFERS_TO).isEmpty());
                    } else {
                        assertEquals(ComputedType.Kind.INT, CppLiteralKindsStatementTest.kind(graph, a));
                        assertSame(type(graph, a), type(graph, b));
                        assertSame(type(graph, b), type(graph, use));
                        assertSame(b, CppFunctionMacroExpansionStatementTest.only(graph, use, Relation.REFERS_TO));
                        final var scope = graph.scope(unit).orElseThrow();
                        final var declared = DirectiveLifecycleChecks.targets(graph, scope, Relation.DECLARES);
                        assertEquals(3, declared.size());
                        assertTrue(declared.containsAll(List.of(a, b, f)));
                        // Global storage/evaluation is not modeled as a function's local reaching definition.
                        assertTrue(DirectiveLifecycleChecks.targets(graph, unit, Relation.HAS_ENTRY).isEmpty());
                    }
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
        final var strict = CppParser.parse(CppLexer.lex(new StringSource(text)));
        assertEquals(2, strict.declarations().size());
        assertInstanceOf(Declaration.class, strict.declarations().getFirst());
    }

    @Test
    void pointerDeclaratorsAndCallCommaRetainOwnInitializerAndType() throws Exception {
        final String text = "int h(int x,int y); int *p, x=h(1,2), *q; class C {}; int f() { return x; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("pointer-global.cpp", text));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var unit = (TranslationUnit) graph.root();
                assertEquals(4, unit.declarations().size());
                final var declaration = global(graph, 1);
                assertEquals(List.of("p", "x", "q"), names(declaration));
                final var p = declaration.declarators().get(0);
                final var x = declaration.declarators().get(1);
                final var q = declaration.declarators().get(2);
                assertEquals(1, p.pointers().size());
                assertTrue(x.pointers().isEmpty());
                assertEquals(1, q.pointers().size());
                assertNotSame(p.pointers().getFirst(), q.pointers().getFirst());
                assertSame(type(graph, p), type(graph, q));
                assertEquals(ComputedType.Kind.POINTER, type(graph, p).kind());
                assertEquals(ComputedType.Kind.INT, type(graph, x).kind());
                assertSame(type(graph, x), CppFunctionMacroExpansionStatementTest.only(graph, type(graph, p), Relation.TYPE_ELEMENT));
                final var call = assertInstanceOf(Call.class, x.initializer().orElseThrow());
                assertEquals(List.of(1, 2), call.arguments().stream().map(arg -> assertInstanceOf(IntegerLiteral.class, arg).value()).toList());
                assertEquals("x=h(1,2)", CppMacroArgumentCountStatementTest.text(text, x));
                assertSame(unit.functions().getFirst(), CppFunctionMacroExpansionStatementTest.only(graph, call, Relation.CALLS));
                assertSame(x, CppFunctionMacroExpansionStatementTest.only(graph, DirectiveLifecycleChecks.expression(graph, "f"), Relation.REFERS_TO));
                assertEquals("C", unit.classes().getFirst().name());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void missingAndInvalidSlotsRetainLaterSiblingsAndDoNotIntroduceNames() throws Exception {
        final String text = "int a=1,, * , bad+2, b=3, ; int f() { return b; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("bad-global.cpp", text));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var declaration = global(graph, 0);
                assertEquals(6, declaration.initDeclarators().size());
                assertEquals(List.of("a", "b"), names(declaration));
                assertEquals(List.of("declarator", "errorDeclarator", "errorDeclarator", "errorDeclarator", "declarator", "errorDeclarator"),
                    declaration.initDeclarators().stream().map(node -> node.type().name()).toList());
                final var missing = assertInstanceOf(ErrorDeclarator.class, declaration.initDeclarators().get(1));
                assertEquals(missing.fragment().orElseThrow().begin(), missing.fragment().orElseThrow().end());
                assertEquals(",", CppMacroArgumentCountStatementTest.text(text,
                    assertInstanceOf(ErrorLocation.class, missing.children(Identifiers.ERROR_LOCATION).getFirst())));
                final var pointer = assertInstanceOf(ErrorDeclarator.class, declaration.initDeclarators().get(2));
                assertEquals("*", CppMacroArgumentCountStatementTest.text(text, pointer));
                final var invalid = assertInstanceOf(ErrorDeclarator.class, declaration.initDeclarators().get(3));
                assertEquals("bad+2", CppMacroArgumentCountStatementTest.text(text, invalid));
                assertEquals(List.of("COMMA or SEMICOLON", "PLUS"), invalid.parameters());
                final var trailing = assertInstanceOf(ErrorDeclarator.class, declaration.initDeclarators().getLast());
                assertEquals(trailing.fragment().orElseThrow().begin(), trailing.fragment().orElseThrow().end());
                assertEquals(4, DiagnosticCollector.collect(graph).size());
                for (final var item : List.of(missing, pointer, invalid, trailing)) {
                    assertEquals("expectedToken", item.code());
                    assertTrue(item.property(Properties.NAME).isEmpty());
                    assertTrue(DirectiveLifecycleChecks.targets(graph, item, Relation.HAS_TYPE).isEmpty());
                    final var report = DiagnosticCollector.findings(graph).stream().filter(f -> f.anchors().contains(item)).findFirst().orElseThrow().diagnostic();
                    assertEquals(item.diagnosticFragment().orElseThrow().begin(), report.fragment().orElseThrow().begin());
                    assertEquals(item.diagnosticFragment().orElseThrow().end(), report.fragment().orElseThrow().end());
                }
                final var b = declaration.declarators().getLast();
                assertEquals(3, assertInstanceOf(IntegerLiteral.class, b.initializer().orElseThrow()).value());
                assertSame(b, CppFunctionMacroExpansionStatementTest.only(graph, DirectiveLifecycleChecks.expression(graph, "f"), Relation.REFERS_TO));
            }
        }
        assertThrows(CppParser.SyntaxException.class, () -> CppParser.parse(CppLexer.lex(new StringSource(text))));
    }

    @Test
    void initiallyBrokenElementAndMalformedInitializerPreserveGoodNamesAndNestedCommas() throws Exception {
        final String text = "int =1, a=2, bad=, b=call(3,4), c=5; int f() { return c; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(text);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var declaration = global(graph, 0);
                assertEquals(5, declaration.initDeclarators().size());
                assertEquals(List.of("a", "bad", "b", "c"), names(declaration));
                assertInstanceOf(ErrorDeclarator.class, declaration.initDeclarators().getFirst());
                final var bad = declaration.declarators().get(1);
                assertInstanceOf(ErrorExpression.class, bad.initializer().orElseThrow());
                final var call = assertInstanceOf(Call.class, declaration.declarators().get(2).initializer().orElseThrow());
                assertEquals(2, call.arguments().size());
                assertEquals(5, assertInstanceOf(IntegerLiteral.class, declaration.declarators().getLast().initializer().orElseThrow()).value());
                assertEquals(2, DiagnosticCollector.collect(graph).size());
            }
        }
    }

    @Test
    void missingListTerminatorDoesNotConsumeNextFunction() throws Exception {
        final String text = "int a=1, int next() { return 9; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(text);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var unit = (TranslationUnit) graph.root();
                assertEquals(2, unit.declarations().size());
                assertInstanceOf(ErrorDeclaration.class, unit.declarations().getFirst());
                assertEquals(9, DirectiveLifecycleChecks.value(graph, "next").value());
                assertEquals(1, DiagnosticCollector.collect(graph).size());
            }
        }
    }

    @Test
    void canonicalBuilderAndReplacementKeepOrderedErrorSlotAndOriginalTree() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse("int a, , b; int f() { return b; }");
            final var unit = (TranslationUnit) graph.root();
            final var declaration = global(graph, 0);
            final var role = declaration.type().children().stream()
                .filter(child -> child.tag().equals(Identifiers.DECLARATOR)).findFirst().orElseThrow();
            assertSame(InitDeclaratorOccurrenceType.INSTANCE, role.type());
            assertEquals(com.kniazkov.cpg.tree.Cardinality.LIST, role.cardinality());
            assertTrue(declaration.children(Identifiers.TYPE_IDENTIFIER).isEmpty());
            final var builder = new Declaration.DeclarationBuilder().setTypeName("int")
                .setInitDeclarators(declaration.initDeclarators());
            assertFalse(builder.setChildren(Identifiers.DECLARATOR, List.of(new IntegerLiteral(null, 2))));
            final var rebuiltGroup = assertInstanceOf(Declaration.class, builder.create());
            assertEquals(declaration.initDeclarators(), rebuiltGroup.initDeclarators());
            final var missing = assertInstanceOf(ErrorDeclarator.class, declaration.initDeclarators().get(1));
            final var replacement = new Declarator(null, "fixed");
            final var changed = assertInstanceOf(TranslationUnit.class, NodeReplacer.replace(unit, Map.of(missing, replacement)).orElseThrow());
            final var changedDecl = assertInstanceOf(Declaration.class, changed.declarations().getFirst());
            assertEquals(List.of("a", "fixed", "b"), names(changedDecl));
            assertSame(replacement, changedDecl.initDeclarators().get(1));
            assertSame(declaration.declarators().getFirst(), changedDecl.declarators().getFirst());
            assertSame(declaration.declarators().getLast(), changedDecl.declarators().getLast());
            assertSame(unit.functions().getFirst(), changed.functions().getFirst());
            assertSame(missing, declaration.initDeclarators().get(1));
            assertEquals(List.of("a", "b"), names(declaration));
            final var newUnit = new TranslationUnit.TranslationUnitBuilder().setDeclarations(List.of(rebuiltGroup,
                unit.functions().getFirst())).create();
            assertSame(rebuiltGroup, newUnit.declarations().getFirst());
            assertSame(unit.functions().getFirst(), newUnit.functions().getFirst());
        }
    }

    @Test
    void badNestedCallDoesNotTreatItsArgumentCommasAsDeclaratorBoundaries() throws Exception {
        final String text = "int a=1, bad=call(1,@,2), b=3; int f() { return b; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("nested-error.cpp", text));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var declaration = global(graph, 0);
                assertEquals(3, declaration.initDeclarators().size());
                assertEquals(List.of("a", "b"), names(declaration));
                final var bad = assertInstanceOf(ErrorDeclarator.class, declaration.initDeclarators().get(1));
                assertEquals("bad=call(1,@,2)", CppMacroArgumentCountStatementTest.text(text, bad));
                assertEquals("@", CppMacroArgumentCountStatementTest.text(text, bad.children(Identifiers.ERROR_LOCATION).getFirst()));
                assertEquals("lexicalError", bad.code());
                assertEquals(1, DiagnosticCollector.collect(graph).size());
                final var b = declaration.declarators().getLast();
                assertSame(b, CppFunctionMacroExpansionStatementTest.only(graph,
                    DirectiveLifecycleChecks.expression(graph, "f"), Relation.REFERS_TO));
            }
        }
    }

    static Declaration global(final Graph graph, final int index) {
        return assertInstanceOf(Declaration.class, ((TranslationUnit) graph.root()).declarations().get(index));
    }

    static List<String> names(final Declaration declaration) {
        return declaration.declarators().stream().map(Declarator::name).toList();
    }

    static ComputedType type(final Graph graph, final Node node) {
        return assertInstanceOf(ComputedType.class,
            CppFunctionMacroExpansionStatementTest.only(graph, node, Relation.HAS_TYPE));
    }
}
