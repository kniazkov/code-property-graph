/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Position;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
class CppParserTest {

    @Test
    void parsesMainDirectlyWithPhysicalHalfOpenRanges() {
        final var source = new StringSource("main.cpp", "int main() { return 0; }");
        final var root = CppParser.parse(CppLexer.lex(source));
        final var main = root.functions().getFirst();
        final var body = main.body();
        final Return returning = (Return) body.statements().getFirst();
        final var value = (IntegerLiteral) returning.expression().orElseThrow();
        assertEquals("main", main.name());
        assertEquals("int", main.returnTypeName());
        assertEquals(0, value.value());
        assertRange(source, root, 0, 24);
        assertRange(source, main, 0, 24);
        assertRange(source, body, 11, 24);
        assertRange(source, returning, 13, 22);
        assertRange(source, value, 20, 21);
    }

    @Test
    void ordersDistinctDefinitionsAndHandlesEmptyInputsAndBlocks() {
        final var source = new StringSource("void f() {}\r\nvoid g() { return; }");
        final var input = CppLexer.lex(source);
        final var root = CppParser.parse(input);
        final var again = CppParser.parse(input);
        assertEquals(List.of("f", "g"), root.functions().stream().map(Function::name).toList());
        assertTrue(root.functions().getFirst().body().statements().isEmpty());
        assertTrue(((Return) root.functions().getLast().body().statements().getFirst()).expression().isEmpty());
        assertNotSame(root.functions().getFirst(), root.functions().getLast());
        assertNotSame(root.functions().getFirst(), again.functions().getFirst());

        for (final String text : List.of("", "  // only trivia\r\n", " \\\r\n")) {
            final var empty = new StringSource(text);
            final var parsed = CppParser.parse(CppLexer.lex(empty));
            assertTrue(parsed.functions().isEmpty());
            assertRange(empty, parsed, 0, text.length());
        }
    }

    @Test
    void keepsPhysicalRangesAcrossCrLfAndLineSplices() {
        final var source = new StringSource("/* lead */\r\nint ma\\\r\nin() { return 1\\\r\n2; } /* tail */");
        final var root = CppParser.parse(CppLexer.lex(source));
        final var main = root.functions().getFirst();
        final var stmt = (Return) main.body().statements().getFirst();
        final var value = (IntegerLiteral) stmt.expression().orElseThrow();
        assertEquals("main", main.name());
        assertEquals(12, value.value());
        assertRange(source, root, 0, source.text().length());
        assertRange(source, main, source.text().indexOf("int"), source.text().indexOf('}') + 1);
        final var fragment = value.fragment().orElseThrow();
        assertEquals(new Position(3, 15, source.text().indexOf("1\\")), fragment.begin());
        assertEquals(new Position(4, 2, source.text().indexOf("2;") + 1), fragment.end());
    }

    @Test
    void truncatedDefinitionsAndUnsupportedTokensDoNotProduceCompleteTrees() {
        for (final String text : List.of("int", "int main(", "int main() {", "int main() { return",
            "int main() { return 0", "int main() { return 0;", "void f() {} int g()")) {
            final var source = new StringSource(text);
            final var error = assertThrows(CppParser.SyntaxException.class, () -> CppParser.parse(CppLexer.lex(source)));
            assertEquals(source.fragment(text.length(), text.length()), error.fragment());
        }
        for (final String text : List.of("void f(int,) {}", "int f() { return 2147483648; }",
            "int f() { return 09; }", "void f() {} /*", "void f() {} @")) {
            final var source = new StringSource(text);
            final var error = assertThrows(CppParser.SyntaxException.class, () -> CppParser.parse(CppLexer.lex(source)));
            assertSame(source, error.fragment().source());
            assertTrue(error.fragment().begin().offset() < error.fragment().end().offset());
        }
    }

    private static void assertRange(final StringSource source, final Node node, final int begin, final int end) {
        assertEquals(source.fragment(begin, end), node.fragment().orElseThrow());
    }
}
