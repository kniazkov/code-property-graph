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
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.CvQualifiers;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.ErrorDeclaration;
import com.kniazkov.cpg.tree.ErrorStatement;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.Multiplication;
import com.kniazkov.cpg.tree.PointerSpecifier;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.SyntaxError;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.AmbiguousStatement;
import com.kniazkov.cpg.tree.cpp.ParenthesizedDeclarator;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CppGroupedDeclaratorTest {

    @Test
    void exactFixtureHasDifferentGroupingButCanonicalPointerIdentity() throws Exception {
        final String source = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/declarators/grouped.cpp"));
        assertEquals("int *(p); int (*q); int **r;\n", source);
        for (final var config : List.of(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build(),
            ParserConfiguration.builder(Language.CPP03).build())) {
            try (var parser = new Parser(config)) {
                final var original = parser.parse(source);
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var p = CppGlobalDeclarationsTest.global(graph, 0).declarators().getFirst();
                    final var q = CppGlobalDeclarationsTest.global(graph, 1).declarators().getFirst();
                    final var r = CppGlobalDeclarationsTest.global(graph, 2).declarators().getFirst();
                    assertEquals(List.of("p", "q", "r"), List.of(p.name(), q.name(), r.name()));
                    assertEquals("*(p)", text(source, p));
                    assertEquals("(*q)", text(source, q));
                    assertEquals("**r", text(source, r));
                    assertEquals("(p)", text(source, p.group().orElseThrow()));
                    assertEquals("(*q)", text(source, q.group().orElseThrow()));
                    assertEquals(1, p.localPointers().size());
                    assertTrue(p.group().orElseThrow().pointers().isEmpty());
                    assertTrue(q.localPointers().isEmpty());
                    assertEquals(1, q.group().orElseThrow().pointers().size());
                    assertTrue(r.group().isEmpty());
                    assertEquals(2, r.localPointers().size());
                    assertSame(p, graph.parent(p.pointers().getFirst()).orElseThrow());
                    assertSame(q.group().orElseThrow(), graph.parent(q.pointers().getFirst()).orElseThrow());
                    assertSame(q, graph.parent(q.group().orElseThrow()).orElseThrow());
                    assertTrue(q.children(Identifiers.POINTER).isEmpty());
                    assertEquals(3, graph.treeNodes().stream().filter(Declarator.class::isInstance).count());
                    assertEquals(4, graph.treeNodes().stream().filter(PointerSpecifier.class::isInstance).count());
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                    if (config.analysisMode() == ParserConfiguration.AnalysisMode.SYNTAX_ONLY) {
                        for (final var item : List.of(p, q, r)) {
                            assertTrue(DirectiveLifecycleChecks.targets(graph, item, Relation.HAS_TYPE).isEmpty());
                        }
                    } else {
                        final var pt = CppCvQualifierTest.type(graph, p);
                        assertSame(pt, CppCvQualifierTest.type(graph, q));
                        assertEquals(ComputedType.Kind.POINTER, pt.kind());
                        assertEquals(ComputedType.Kind.INT, CppCvQualifierTest.element(graph, pt).kind());
                        assertSame(pt, CppCvQualifierTest.element(graph, CppCvQualifierTest.type(graph, r)));
                    }
                }
            }
        }
    }

    @Test
    void nestedGroupsKeepIndependentCvLevelsAndSharedSpecifiersAtFileAndBlockScope() throws Exception {
        final String declaration = "static int *const (*volatile ((*deep))), (plain), *flat;";
        final String source = declaration + " void f() { " + declaration + " }";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var unit = (TranslationUnit) graph.root();
                final var file = assertInstanceOf(Declaration.class, unit.declarations().getFirst());
                final var block = assertInstanceOf(Declaration.class, unit.functions().getFirst().body().statements().getFirst());
                for (final var group : List.of(file, block)) {
                    assertEquals("static int", group.declSpecifierSpelling());
                    assertEquals(List.of("deep", "plain", "flat"), group.declarators().stream().map(Declarator::name).toList());
                    final var deep = group.declarators().getFirst();
                    final var first = deep.group().orElseThrow();
                    final var second = first.group().orElseThrow();
                    final var third = second.group().orElseThrow();
                    assertEquals("(*volatile ((*deep)))", text(source, first));
                    assertEquals("((*deep))", text(source, second));
                    assertEquals("(*deep)", text(source, third));
                    assertTrue(third.group().isEmpty());
                    assertEquals(List.of(CvQualifiers.CONST, CvQualifiers.VOLATILE, CvQualifiers.NONE),
                        deep.pointers().stream().map(PointerSpecifier::qualifiers).toList());
                    assertSame(deep, graph.parent(deep.pointers().get(0)).orElseThrow());
                    assertSame(first, graph.parent(deep.pointers().get(1)).orElseThrow());
                    assertSame(third, graph.parent(deep.pointers().get(2)).orElseThrow());
                    var type = CppCvQualifierTest.type(graph, deep);
                    for (final var qualifiers : List.of(CvQualifiers.NONE, CvQualifiers.VOLATILE, CvQualifiers.CONST)) {
                        assertEquals(ComputedType.Kind.POINTER, type.kind());
                        assertEquals(qualifiers, type.qualifiers());
                        type = CppCvQualifierTest.element(graph, type);
                    }
                    assertEquals(ComputedType.Kind.INT, type.kind());
                    assertSame(type, CppCvQualifierTest.type(graph, group.declarators().get(1)));
                    assertSame(type, CppCvQualifierTest.element(graph, CppCvQualifierTest.type(graph, group.declarators().get(2))));
                    for (final var item : group.declarators()) {
                        assertEquals("STATIC", graph.property(item, Properties.STORAGE_CLASS).orElseThrow());
                    }
                }
                assertSame(CppCvQualifierTest.type(graph, file.declarators().getFirst()),
                    CppCvQualifierTest.type(graph, block.declarators().getFirst()));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void strictProbesDoNotLeakGroupingOrDiagnosticsIntoChosenExpression() throws Exception {
        final String source = "void f() { int a, p; a*(p); a*(p)+2; typedef int T; T*const (x); int tail; }";
        try (var syntax = new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build());
             var analyzed = new Parser(Language.CPP03)) {
            final var body = ((TranslationUnit) syntax.parse(source).root()).functions().getFirst().body().statements();
            final var choice = assertInstanceOf(AmbiguousStatement.class, body.get(1));
            assertEquals("(p)", text(source, choice.declaration().declarators().getFirst().group().orElseThrow()));
            assertInstanceOf(Multiplication.class, choice.expression().expression().orElseThrow());
            assertInstanceOf(ExpressionStatement.class, body.get(2));
            assertInstanceOf(Declaration.class, body.get(4));
            final var graph = analyzed.parse(source);
            final var committed = ((TranslationUnit) graph.root()).functions().getFirst().body().statements();
            assertInstanceOf(ExpressionStatement.class, committed.get(1));
            assertInstanceOf(ExpressionStatement.class, committed.get(2));
            assertEquals("x", assertInstanceOf(Declaration.class, committed.get(4)).declarators().getFirst().name());
            assertEquals("tail", assertInstanceOf(Declaration.class, committed.getLast()).declarators().getFirst().name());
            assertTrue(graph.treeNodes().stream().noneMatch(AmbiguousStatement.class::isInstance));
            assertTrue(graph.treeNodes().stream().noneMatch(SyntaxError.class::isInstance));
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            assertEquals(1, graph.treeNodes().stream().filter(ParenthesizedDeclarator.class::isInstance).count());
        }
    }

    @Test
    void missingClosingParenthesisRecoversAtSemicolonOrFollowingDeclaration() throws Exception {
        for (final String broken : List.of("int ((*bad; int tail;", "int ((*bad int tail;")) {
            for (final boolean local : List.of(false, true)) {
                final String source = local ? "void f() { " + broken + " }" : broken;
                try (var parser = new Parser(Language.CPP03)) {
                    final var original = parser.parse(source);
                    for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                        final var root = (TranslationUnit) graph.root();
                        final var nodes = local ? root.functions().getFirst().body().statements() : root.declarations();
                        assertEquals(2, nodes.size(), source);
                        final SyntaxError error = local ? assertInstanceOf(ErrorStatement.class, nodes.getFirst())
                            : assertInstanceOf(ErrorDeclaration.class, nodes.getFirst());
                        final int offset = source.indexOf("tail") - 4;
                        final int semicolon = source.indexOf(';');
                        final boolean delimiter = broken.contains("bad;");
                        assertEquals("expectedToken", error.code());
                        assertEquals(List.of("RIGHT_PAREN", delimiter ? "SEMICOLON" : "INT"), error.parameters());
                        assertEquals(delimiter ? semicolon : offset, error.diagnosticFragment().orElseThrow().begin().offset());
                        assertEquals(delimiter ? semicolon + 1 : offset + 3, error.diagnosticFragment().orElseThrow().end().offset());
                        assertEquals(1, DiagnosticCollector.collect(graph).size());
                        final var tail = assertInstanceOf(Declaration.class, nodes.getLast()).declarators().getFirst();
                        assertEquals("tail", tail.name());
                        assertEquals(ComputedType.Kind.INT, CppCvQualifierTest.type(graph, tail).kind());
                        assertTrue(graph.treeNodes().stream().filter(Declarator.class::isInstance)
                            .map(Declarator.class::cast).noneMatch(item -> item.name().equals("bad")));
                    }
                }
            }
        }
    }

    @Test
    void nodeReplacerUsesStructuralGroupAndBuildersRejectWrongShape() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final var root = (TranslationUnit) parser.parse("int (*const (*volatile p)); int keep;").root();
            final var old = assertInstanceOf(Declaration.class, root.declarations().getFirst()).declarators().getFirst();
            final var replacement = new PointerSpecifier(null, CvQualifiers.NONE);
            final var changed = assertInstanceOf(TranslationUnit.class,
                NodeReplacer.replace(root, Map.of(old.pointers().getLast(), replacement)).orElseThrow());
            final var updated = assertInstanceOf(Declaration.class, changed.declarations().getFirst()).declarators().getFirst();
            assertSame(old.pointers().getFirst(), updated.pointers().getFirst());
            assertSame(replacement, updated.pointers().getLast());
            assertEquals(CvQualifiers.VOLATILE, old.pointers().getLast().qualifiers());
            assertSame(root.declarations().getLast(), changed.declarations().getLast());
            final var group = old.group().orElseThrow();
            assertFalse(Declarator.TYPE.builder().setChildren(Identifiers.CPP_PARENTHESIZED_DECLARATOR, List.of(replacement)));
            assertFalse(ParenthesizedDeclarator.TYPE.builder().setChildren(Identifiers.CPP_PARENTHESIZED_DECLARATOR, List.of(group, group)));
            assertFalse(ParenthesizedDeclarator.TYPE.builder().setChildren(Identifiers.POINTER, List.of(group)));
            assertFalse(ParenthesizedDeclarator.TYPE.builder().setProperty(Properties.NAME, "duplicate"));
            assertTrue(NodeReplacer.replace(root, Map.of(group, replacement)).isEmpty());
            assertTrue(NodeReplacer.replace(root, Map.of(old.pointers().getLast(), group)).isEmpty());
        }
    }

    @Test
    void boundedDeepGroupingAndInitializationKeepEveryPhysicalPair() throws Exception {
        final int depth = 64;
        final String source = "int " + "(".repeat(depth) + "*p" + ")".repeat(depth) + "=0; int tail;";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var item = CppGlobalDeclarationsTest.global(graph, 0).declarators().getFirst();
                assertEquals("p", item.name());
                assertEquals(1, item.pointers().size());
                assertEquals(0, assertInstanceOf(com.kniazkov.cpg.tree.IntegerLiteral.class, item.initializer().orElseThrow()).value());
                assertEquals(depth, graph.treeNodes().stream().filter(ParenthesizedDeclarator.class::isInstance).count());
                assertEquals(ComputedType.Kind.POINTER, CppCvQualifierTest.type(graph, item).kind());
                var group = item.group().orElseThrow();
                assertSame(item, graph.parent(group).orElseThrow());
                for (int index = 0; index < depth; index++) {
                    assertEquals(4 + index, group.fragment().orElseThrow().begin().offset());
                    assertEquals(4 + depth * 2 + 2 - index, group.fragment().orElseThrow().end().offset());
                    if (index + 1 < depth) {
                        final var next = group.group().orElseThrow();
                        assertSame(group, graph.parent(next).orElseThrow());
                        group = next;
                    }
                }
                assertSame(group, graph.parent(item.pointers().getFirst()).orElseThrow());
                assertTrue(group.group().isEmpty());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                assertEquals("tail", CppGlobalDeclarationsTest.global(graph, 1).declarators().getFirst().name());
            }
        }
    }

    @Test
    void strictEntryAndIncompleteNamelessGroupDoNotFabricateEntities() {
        final String malformed = "int ((*; int tail;";
        final var input = CppLexer.lex(new com.kniazkov.cpg.tree.StringSource("bad.cpp", malformed));
        final var failure = assertThrows(CppParser.SyntaxException.class, () -> CppParser.parse(input));
        assertEquals(7, failure.fragment().begin().offset());
        assertEquals(8, failure.fragment().end().offset());
        assertEquals("tail", assertInstanceOf(Declaration.class,
            CppParser.parseRecovering(input).declarations().getLast()).declarators().getFirst().name());
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse("void f() { " + malformed + " }");
            final var statements = ((TranslationUnit) graph.root()).functions().getFirst().body().statements();
            assertEquals(2, statements.size());
            final var bad = assertInstanceOf(ErrorStatement.class, statements.getFirst());
            assertEquals(List.of("IDENTIFIER", "SEMICOLON"), bad.parameters());
            assertEquals("tail", assertInstanceOf(Declaration.class, statements.getLast()).declarators().getFirst().name());
            assertEquals(1, DiagnosticCollector.collect(graph).size());
        }
    }

    private static String text(final String source, final com.kniazkov.cpg.tree.Node node) {
        return CppMacroArgumentCountStatementTest.text(source, node);
    }
}
