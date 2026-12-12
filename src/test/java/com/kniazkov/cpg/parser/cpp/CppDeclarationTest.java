/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.AdditionAssignment;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.PointerSpecifier;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.Statement;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(10)
class CppDeclarationTest {

    @Test
    void declaratorsHaveIndependentPointerAndInitializerChildren() throws Exception {
        final var source = source("int x = 1, *p;");
        try (var parser = syntaxParser()) {
            for (final var graph : roundTrip(parser.parse(source))) {
                final var declaration = assertInstanceOf(Declaration.class, statements(graph).getFirst());
                assertEquals("int", declaration.typeName());
                assertEquals("int", declaration.typeSpelling());
                final var declarators = declaration.declarators();
                assertEquals(List.of("x", "p"), declarators.stream().map(Declarator::name).toList());
                assertEquals(declarators, declaration.children(Identifiers.DECLARATOR));
                final var x = declarators.getFirst();
                final var p = declarators.getLast();
                assertTrue(x.pointers().isEmpty());
                final var initial = assertInstanceOf(IntegerLiteral.class, x.initializer().orElseThrow());
                assertEquals(1, initial.value());
                assertEquals(List.of(initial), x.children(Identifiers.INITIALIZER));
                assertSame(x, graph.parent(initial).orElseThrow());
                assertEquals(1, p.pointers().size());
                assertEquals(p.pointers(), p.children(Identifiers.POINTER));
                assertTrue(p.initializer().isEmpty());
                assertTrue(graph.treeNodes().stream().allMatch(node -> graph.edges(node).isEmpty()));
                assertRange(source, declaration, "int x = 1, *p;");
                assertRange(source, x, "x = 1");
                assertRange(source, initial, "1");
                assertRange(source, p, "*p");
                assertRange(source, p.pointers().getFirst(), "*");
            }
        }
    }

    @Test
    void namedDeclarationsDoNotDependOnNameLookupAndStatementsStaySeparate() throws Exception {
        final var source = source("Counter c; Counter a, b; Counter *p; a += b; a * b + c; ; return 0;");
        try (var parser = syntaxParser()) {
            for (final var graph : roundTrip(parser.parse(source))) {
                final var body = statements(graph);
                assertEquals(7, body.size());
                final var names = List.of(List.of("c"), List.of("a", "b"), List.of("p"));
                for (int i = 0; i < names.size(); i++) {
                    final var declaration = assertInstanceOf(Declaration.class, body.get(i));
                    assertEquals("Counter", declaration.typeName());
                    assertEquals(names.get(i), declaration.declarators().stream().map(Declarator::name).toList());
                }
                final var pointerDeclaration = (Declaration) body.get(2);
                assertEquals(1, pointerDeclaration.declarators().getFirst().pointers().size());
                final var increment = assertInstanceOf(ExpressionStatement.class, body.get(3));
                assertInstanceOf(AdditionAssignment.class, increment.expression().orElseThrow());
                assertRange(source, increment, "a += b;");
                assertRange(source, increment.expression().orElseThrow(), "a += b");
                assertInstanceOf(Addition.class, assertInstanceOf(ExpressionStatement.class, body.get(4))
                    .expression().orElseThrow());
                assertTrue(assertInstanceOf(ExpressionStatement.class, body.get(5)).expression().isEmpty());
                assertInstanceOf(Return.class, body.getLast());
            }
        }
    }

    @Test
    void constQualificationAndOriginalTypeSpellingSurviveJson() throws Exception {
        final var source = source("const /* kept */ Co\\\r\nunter *p, * const *q; int const *r; int * const s;");
        try (var parser = syntaxParser()) {
            for (final var graph : roundTrip(parser.parse(source))) {
                final var body = statements(graph);
                final var left = assertInstanceOf(Declaration.class, body.getFirst());
                assertEquals("Counter", left.typeName());
                assertEquals("const /* kept */ Co\\\r\nunter", left.typeSpelling());
                assertTrue(left.isConst());
                assertFalse(left.declarators().getFirst().pointers().getFirst().isConst());
                final var qualifiedThenPlain = left.declarators().getLast().pointers();
                assertEquals(List.of(true, false), qualifiedThenPlain.stream().map(PointerSpecifier::isConst).toList());
                assertRange(source, qualifiedThenPlain.getFirst(), "* const");
                assertRange(source, left, "const /* kept */ Co\\\r\nunter *p, * const *q;");

                final var middle = assertInstanceOf(Declaration.class, body.get(1));
                assertEquals("int const", middle.typeSpelling());
                assertTrue(middle.isConst());
                assertFalse(middle.declarators().getFirst().pointers().getFirst().isConst());
                final var right = assertInstanceOf(Declaration.class, body.getLast());
                assertEquals("int", right.typeSpelling());
                assertFalse(right.isConst());
                assertTrue(right.declarators().getFirst().pointers().getFirst().isConst());
            }
        }
    }

    @Test
    void malformedDeclaratorsDoNotConsumeFollowingDelimiters() {
        try (var parser = syntaxParser()) {
            for (final String body : List.of("int x = ;", "Counter a, ;", "int *;")) {
                final var source = source(body);
                final var error = assertThrows(CppParser.SyntaxException.class, () -> parser.parse(source));
                final int semicolon = source.text().indexOf(';');
                assertEquals(source.fragment(semicolon, semicolon + 1), error.fragment());
            }
        }
    }

    static Parser syntaxParser() {
        return new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build());
    }

    static List<Statement> statements(final Graph graph) {
        final var unit = assertInstanceOf(TranslationUnit.class, graph.root());
        final var function = unit.functions().getFirst();
        return function.body().statements();
    }

    static List<Graph> roundTrip(final Graph parsed) throws Exception {
        final String json = GraphSerializer.serialize(parsed);
        final Graph restored = GraphDeserializer.deserializeOrThrow(json);
        assertEquals(json, GraphSerializer.serialize(restored));
        return List.of(parsed, restored);
    }

    private static StringSource source(final String text) {
        return new StringSource("declaration.cpp", "int f() { " + text + " }");
    }

    private static void assertRange(final StringSource source, final Node node, final String text) {
        final var fragment = node.fragment().orElseThrow();
        assertEquals(source.name(), fragment.source().name());
        assertEquals(text, source.text().substring(fragment.begin().offset(), fragment.end().offset()));
        final var expected = source.fragment(fragment.begin().offset(), fragment.end().offset());
        assertEquals(expected.begin(), fragment.begin());
        assertEquals(expected.end(), fragment.end());
    }
}
