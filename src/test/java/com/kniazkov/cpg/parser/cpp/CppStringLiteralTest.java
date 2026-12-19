/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.tree.StringLiteral;
import java.util.Comparator;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppStringLiteralTest {
    @Test
    void publicParserAndJsonRetainDecodedTextWidthAndWrittenRanges() throws Exception {
        final String input = "int f() { log(\"tile\"); log(L\"tile\"); log(\"a\\\"b\\\\c\"); return 0; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(input);
            for (final var graph : List.of(original, GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(original)))) {
                assertEquals(List.of(), DiagnosticCollector.collect(graph));
                final var strings = graph.treeNodes().stream().filter(StringLiteral.class::isInstance)
                    .map(StringLiteral.class::cast)
                    .sorted(Comparator.comparingInt(n -> n.fragment().orElseThrow().begin().offset())).toList();
                assertEquals(List.of("tile", "tile", "a\"b\\c"), strings.stream().map(StringLiteral::value).toList());
                assertEquals(List.of(false, true, false), strings.stream().map(StringLiteral::wide).toList());
                assertEquals(List.of("\"tile\"", "L\"tile\"", "\"a\\\"b\\\\c\""), strings.stream()
                    .map(n -> CppMacroArgumentCountStatementTest.text(input, n)).toList());
            }
        }
    }

    @Test
    void descriptorBuilderRestoresWidthAndAllowsAnEmptyDecodedValue() {
        final var builder = StringLiteral.TYPE.builder();
        assertTrue(builder.setProperty(StringLiteral.STRING_VALUE, ""));
        assertTrue(builder.setProperty(StringLiteral.WIDE, true));
        final var node = assertInstanceOf(StringLiteral.class, builder.create());
        assertEquals("", node.value());
        assertTrue(node.wide());
    }

    @Test
    void writtenStringCanUseOrdinaryEscapesInASingleMacroReplacement() {
        final String input = "#define WORD L\"\\x41\\101\\n\"\nint f() { log(WORD); return 0; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(input);
            final var string = graph.treeNodes().stream().filter(StringLiteral.class::isInstance)
                .map(StringLiteral.class::cast).findFirst().orElseThrow();
            assertEquals("AA\n", string.value());
            assertTrue(string.wide());
            assertEquals("WORD", CppMacroArgumentCountStatementTest.text(input, string));
        }
    }
}
