/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.Constructor;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.MemberInitializer;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(10)
@Statement(corpus = "cpp/03", id = "12.6.2/1", title = "Ctor-Initializer Form",
    missing = {
        "T1: Initialization of direct and virtual bases and runtime initialization of all subobjects.",
        "T2: Rejection of an unknown initializer target.",
        "Qualified mem-initializer identifiers and validation of other invalid targets (such as static members)."
    })
class CppCtorInitializerStatementTest {

    @Test
    void counterWithLiteralInitializerHasExactRolesAndRanges() throws Exception {
        final var source = new StringSource("counter.cpp", "class Counter { int value; Counter() : value(0) {} };");
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : semanticRoundTrip(parser.parse(source))) {
                final var members = assertInstanceOf(TranslationUnit.class, graph.root()).classes().getFirst().members();
                final var ctor = assertInstanceOf(Constructor.class, members.getLast());
                final var field = assertInstanceOf(Declaration.class, members.getFirst()).declarators().getFirst();
                assertEquals(List.of(), ctor.parameters());
                assertEquals(1, ctor.initializers().size());
                final var init = ctor.initializers().getFirst();
                assertEquals("value", init.name());
                assertInitializer(graph, ctor, init);
                final var zero = assertInstanceOf(IntegerLiteral.class, init.arguments().getFirst());
                assertEquals(0, zero.value());
                assertRefersTo(graph, init.identifier(), field);
                CppConstructorTest.assertRange(source, ctor, "Counter() : value(0) {}");
                CppConstructorTest.assertRange(source, init, "value(0)");
                CppConstructorTest.assertRangeAt(source, init.identifier(), source.text().indexOf("value("), "value");
                CppConstructorTest.assertRange(source, zero, "0");
                CppConstructorTest.assertRange(source, ctor.body(), "{}");
            }
        }
    }

    @Test
    void sameSpellingInitializerNameAndArgumentResolveToDifferentDeclarations() throws Exception {
        final var source = new StringSource("counter.cpp", """
            class Counter {
                int value;
                int other;
                Counter(int value) : other(value), value(value) {}
            };
            """);
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : semanticRoundTrip(parser.parse(source))) {
                final var members = assertInstanceOf(TranslationUnit.class, graph.root()).classes().getFirst().members();
                final var ctor = assertInstanceOf(Constructor.class, members.getLast());
                final var field = assertInstanceOf(Declaration.class, members.getFirst()).declarators().getFirst();
                final var other = assertInstanceOf(Declaration.class, members.get(1)).declarators().getFirst();
                final var parameter = ctor.parameters().getFirst();
                final var suffix = ctor.suffix().orElseThrow();
                assertTrue(ctor.children(Identifiers.PARAMETER).isEmpty());
                assertEquals(List.of(parameter), suffix.children(Identifiers.PARAMETER));
                assertSame(ctor, graph.parent(suffix).orElseThrow());
                assertSame(suffix, graph.parent(parameter).orElseThrow());

                // Source order differs from declaration order, and the parameter shadows the field in arguments only.
                assertEquals(List.of("other", "value"), ctor.initializers().stream().map(MemberInitializer::name).toList());
                final var first = ctor.initializers().getFirst();
                final var second = ctor.initializers().getLast();
                assertRefersTo(graph, first.identifier(), other);
                assertRefersTo(graph, second.identifier(), field);
                for (final var init : ctor.initializers()) {
                    assertInitializer(graph, ctor, init);
                    assertEquals(1, init.arguments().size());
                    final var argument = assertInstanceOf(Variable.class, init.arguments().getFirst());
                    assertRefersTo(graph, argument, parameter);
                    final String clause = init.name() + "(value)";
                    final int start = source.text().indexOf(clause);
                    CppConstructorTest.assertRangeAt(source, init, start, clause);
                    CppConstructorTest.assertRangeAt(source, init.identifier(), start, init.name());
                    CppConstructorTest.assertRangeAt(source, argument, start + init.name().length() + 1, "value");
                }
                CppConstructorTest.assertRangeAt(source, parameter, source.text().indexOf("int value)"), "int value");
                CppConstructorTest.assertRange(source, ctor, "Counter(int value) : other(value), value(value) {}");
                CppConstructorTest.assertRange(source, ctor.body(), "{}");
            }
        }
    }

    @Test
    void initializerAndArgumentCommasHaveSeparateRolesAndRanges() throws Exception {
        final var source = new StringSource("constructor.cpp", """
            class Example {
                int left;
                int right;
            public:
                Example(int n) : right(combine(n, 1), 2), left(n + 3) {}
            };
            """.replace("\n", "\r\n"));
        try (var parser = CppDeclarationTest.syntaxParser()) {
            for (final var graph : CppDeclarationTest.roundTrip(parser.parse(source))) {
                final var unit = assertInstanceOf(TranslationUnit.class, graph.root());
                final var ctor = assertInstanceOf(Constructor.class, unit.classes().getFirst().members().getLast());
                assertEquals(List.of("right", "left"), ctor.initializers().stream().map(MemberInitializer::name).toList());
                final var first = ctor.initializers().getFirst();
                final var second = ctor.initializers().getLast();
                assertEquals(first.arguments(), first.children(Identifiers.ARGUMENT));
                assertEquals(2, first.arguments().size());
                assertEquals(1, second.arguments().size());
                final var nested = assertInstanceOf(NamedCall.class, first.arguments().getFirst());
                assertEquals(2, nested.arguments().size());
                final var addition = assertInstanceOf(Addition.class, second.arguments().getFirst());
                assertSame(first, graph.parent(nested).orElseThrow());
                assertSame(second, graph.parent(addition).orElseThrow());
                assertTrue(graph.edges(first).isEmpty());
                assertTrue(graph.edges(second).isEmpty());

                CppConstructorTest.assertRange(source, first, "right(combine(n, 1), 2)");
                CppConstructorTest.assertRange(source, second, "left(n + 3)");
                CppConstructorTest.assertRangeAt(source, first.identifier(), source.text().indexOf("right("), "right");
                CppConstructorTest.assertRangeAt(source, second.identifier(), source.text().indexOf("left("), "left");
                CppConstructorTest.assertRange(source, nested, "combine(n, 1)");
                CppConstructorTest.assertRange(source, first.arguments().getLast(), "2");
                CppConstructorTest.assertRange(source, addition, "n + 3");
            }
        }
    }
    private static List<Graph> semanticRoundTrip(final Graph graph) throws Exception {
        // Check graph identity relationships, not the serialization order of detached analysis nodes.
        return List.of(graph, GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph)));
    }

    private static void assertInitializer(final Graph graph, final Constructor ctor, final MemberInitializer init) {
        assertEquals(ctor.initializers(), ctor.children(Identifiers.INITIALIZER));
        assertEquals(List.of(ctor.body()), ctor.children(Identifiers.BODY));
        assertEquals(List.of(init.identifier()), init.children(Identifiers.IDENTIFIER));
        assertEquals(init.arguments(), init.children(Identifiers.ARGUMENT));
        assertSame(ctor, graph.parent(init).orElseThrow());
        assertSame(init, graph.parent(init.identifier()).orElseThrow());
        init.arguments().forEach(argument -> assertSame(init, graph.parent(argument).orElseThrow()));
    }

    private static void assertRefersTo(final Graph graph, final Node use, final Node declaration) {
        final var targets = graph.edges(use).stream().filter(edge -> edge.relation() == Relation.REFERS_TO).toList();
        assertEquals(1, targets.size());
        assertSame(declaration, targets.getFirst().node());
    }
}
