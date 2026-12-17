/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.util.List;
import org.junit.jupiter.api.Test;

class SplicedSourceTest {

    @Test
    void formsLogicalLinesBeforeDirectiveRecognition() {
        for (final String ending : List.of("\n", "\r\n", "\r")) {
            final var source = new StringSource("??=define N 1??/" + ending + "6" + ending + "int f() { return N; }");
            final var input = new SplicedSource(source);
            final var directive = input.nextLine().orElseThrow();
            assertEquals("#define N 16", directive.text());
            assertEquals(2, directive.units().getLast().begin().line());
            assertEquals("6", source.text(directive.units().getLast()));
            assertEquals("??=", source.text(directive.units().getFirst()));
            assertEquals(source.text().substring(0, source.text().indexOf("int")), source.text(directive.physical()));
            assertEquals("int f() { return N; }", input.nextLine().orElseThrow().text());
            assertTrue(input.nextLine().isEmpty());
        }
    }

    @Test
    void keepsUtf16CoordinatesAndPhysicalEof() {
        final String text = "😀1??/\r\n\\\n6";
        final var source = new StringSource(text);
        final var input = new SplicedSource(source);
        final var line = input.nextLine().orElseThrow();
        assertEquals("😀16", line.text());
        assertEquals(source.fragment(2, 3), line.units().get(2));
        assertEquals(source.fragment(text.length() - 1, text.length()), line.units().getLast());
        assertEquals(text, source.text(line.physical()));
        assertTrue(input.nextLine().isEmpty());
        assertEquals(source.fragment(text.length(), text.length()), input.fragmentFrom(input.mark()));
    }

    @Test
    void translatesAllTrigraphsButNeverFormsOneAcrossASplice() {
        final var input = new SplicedSource(new StringSource("??=??/??'??(??)??!??<??>??-\n?\\\n?="));
        assertEquals("#\\^[]|{}~", input.nextLine().orElseThrow().text());
        assertEquals("??=", input.nextLine().orElseThrow().text());
    }

    @Test
    void parsesTrigraphBracesAndAdjacentSplicesThroughPublicParser() {
        final String text = "/*😀*/ int f() ??< return 1??/\r\n\\\n6; ??>";
        final var source = new StringSource(text);
        try (var parser = new Parser(Language.CPP03)) {
            final var root = (TranslationUnit) parser.parse(source).root();
            final var returning = (Return) root.functions().getFirst().body().statements().getFirst();
            final var literal = (IntegerLiteral) returning.expression().orElseThrow();
            assertEquals(16, literal.value());
            final var range = literal.fragment().orElseThrow();
            assertEquals(text.indexOf("1??/"), range.begin().offset());
            assertEquals("1??/\r\n\\\n6", source.text(range));
        }
    }
}
