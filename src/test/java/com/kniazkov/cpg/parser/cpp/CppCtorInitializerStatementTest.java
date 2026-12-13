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

import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.Constructor;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.MemberInitializer;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(10)
@Statement(corpus = "cpp/03", id = "12.6.2/1", title = "Ctor-Initializer Form",
    missing = {"Base-class initializers, qualified names and validation of initializer targets are not covered."})
class CppCtorInitializerStatementTest {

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
}
