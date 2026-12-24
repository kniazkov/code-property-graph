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

import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.algorithms.TreeCloner;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.parser.SourceProvider;
import com.kniazkov.cpg.tree.Constructor;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.SyntaxError;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(10)
class CppConstructorTest {

    @Test
    void sharedCounterFixtureParsesThroughPublicPathWithNoErrorsOrRelations() throws Exception {
        final String path = "fixtures/cpp/03/Counter.cpp";
        final String code;
        try (var stream = CppConstructorTest.class.getResourceAsStream('/' + path)) {
            if (stream == null) {
                throw new IllegalStateException("Missing Counter fixture: " + path);
            }
            code = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        final var source = new StringSource(path, code);
        final var configuration = ParserConfiguration.builder(Language.CPP03).syntaxOnly()
            .sourceProvider(SourceProvider.inMemory(Map.of(path, code))).build();
        try (var parser = new Parser(configuration)) {
            final var original = parser.parsePath(path);
            final var clone = Graph.builder().setRoot(TreeCloner.clone(original.root())).create();
            final String json = GraphSerializer.serialize(original);
            assertEquals(json, GraphSerializer.serialize(clone));
            assertFalse(json.contains("INITIALIZES"));
            final var variants = new ArrayList<>(CppDeclarationTest.roundTrip(original));
            variants.add(clone);
            for (final var graph : variants) {
                final var unit = assertInstanceOf(TranslationUnit.class, graph.root());
                final var clazz = unit.classes().getFirst();
                final var ctor = assertInstanceOf(Constructor.class, clazz.members().get(2));
                assertEquals("main", unit.functions().getFirst().name());
                assertTrue(graph.nodes().stream().noneMatch(SyntaxError.class::isInstance));
                assertTrue(graph.nodes().stream().allMatch(node -> graph.edges(node).isEmpty()));
                assertSame(clazz, graph.parent(ctor).orElseThrow());

                assertEquals("Counter", ctor.name());
                assertTrue(ctor.property(Properties.RETURN_TYPE_NAME).isEmpty());
                assertTrue(ctor.parameters().isEmpty());
                assertTrue(ctor.body().statements().isEmpty());
                assertEquals(List.of(ctor.body()), ctor.children(Identifiers.BODY));
                assertRange(source, ctor, "Counter() : value(0) {}");
                assertRangeAt(source, ctor.identifier(), code.indexOf("Counter()"), "Counter");
                assertRange(source, ctor.body(), "{}");
                final var init = ctor.initializers().getFirst();
                assertEquals(List.of(init), ctor.children(Identifiers.INITIALIZER));
                assertEquals(List.of(init.identifier()), init.children(Identifiers.IDENTIFIER));
                assertSame(ctor, graph.parent(init).orElseThrow());
                assertSame(init, graph.parent(init.identifier()).orElseThrow());
                assertEquals("value", init.name());
                assertRange(source, init, "value(0)");
                assertRangeAt(source, init.identifier(), code.indexOf("value(0)"), "value");
                final var argument = assertInstanceOf(IntegerLiteral.class, init.arguments().getFirst());
                assertSame(init, graph.parent(argument).orElseThrow());
                assertRangeAt(source, argument, code.indexOf("value(0)") + "value(".length(), "0");
            }
        }
    }

    @Test
    void constructorsMayHaveNoListOrAZeroArgumentInitializer() throws Exception {
        final var source = new StringSource("forms.cpp", "class X { int x; X() {} X(int a) : x() {} };");
        try (var parser = CppDeclarationTest.syntaxParser()) {
            for (final var graph : CppDeclarationTest.roundTrip(parser.parse(source))) {
                final var members = ((TranslationUnit) graph.root()).classes().getFirst().members();
                final var absent = assertInstanceOf(Constructor.class, members.get(1));
                assertRange(source, absent, "X() {}");
                assertTrue(absent.initializers().isEmpty());
                assertTrue(absent.children(Identifiers.INITIALIZER).isEmpty());
                assertTrue(absent.body().statements().isEmpty());
                final var explicit = assertInstanceOf(Constructor.class, members.getLast());
                assertEquals(Optional.of("a"), explicit.parameters().getFirst().name());
                assertEquals("x", explicit.initializers().getFirst().name());
                assertRange(source, explicit.initializers().getFirst(), "x()");
                assertTrue(explicit.initializers().getFirst().arguments().isEmpty());
            }
        }
    }

    @Test
    void aConstructorNameMustMatchItsEnclosingClass() {
        try (var parser = CppDeclarationTest.syntaxParser()) {
            for (final String text : List.of("class X { Y() {} };", "class X { X() : {} };", "class X { X() : a(0), {} };")) {
                assertThrows(CppParser.SyntaxException.class, () -> CppParser.parse(CppLexer.lex(new StringSource(text))));
                final var unit = (TranslationUnit) parser.parse(text).root();
                assertInstanceOf(com.kniazkov.cpg.tree.ErrorDeclaration.class, unit.declarations().getFirst());
                assertTrue(unit.classes().isEmpty());
            }
        }
    }

    static void assertRange(final StringSource source, final Node node, final String text) {
        final int start = source.text().indexOf(text);
        assertTrue(start >= 0, text);
        assertRangeAt(source, node, start, text);
    }

    static void assertRangeAt(final StringSource source, final Node node, final int start, final String text) {
        final var actual = node.fragment().orElseThrow();
        final var expected = source.fragment(start, start + text.length());
        assertEquals(expected.source().name(), actual.source().name());
        assertEquals(expected.begin(), actual.begin());
        assertEquals(expected.end(), actual.end());
        assertEquals(text, source.text().substring(actual.begin().offset(), actual.end().offset()));
    }
}
