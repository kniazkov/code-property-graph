/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.cpp.DirectiveOccurrence;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "16.3/6", title = "Macro Names and White Space", missing = {
    "Check the shared namespace and replacement-list edges for function-like definitions."
})
class CppMacroNamesStatementTest {
    @Test
    void recordsLogicalReplacementAndPhysicalTokenRanges() throws Exception {
        final var source = new StringSource("#define F   (x) /* gap */ y\t z   \n#define FN(x) x\n");
        final var result = CppPreprocessor.scan(source);
        final var tokens = result.macros().get("F").tokens();
        assertEquals(List.of("(", "x", ")", "y", "z"),
            tokens.stream().map(CppPreprocessor.MacroToken::spelling).toList());
        assertEquals(List.of(false, false, false, true, true),
            tokens.stream().map(CppPreprocessor.MacroToken::separated).toList());
        assertEquals("y", source.text(tokens.get(3).range()));
        assertFalse(result.macros().containsKey("FN"));
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var graph = GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(parser.parse(source)));
            final var definition = CppDirectiveStatementTest.occurrences(graph).getFirst();
            assertEquals("F", graph.property(definition, DirectiveOccurrence.MACRO_NAME).orElseThrow());
            assertEquals("(x) y z", graph.property(definition, DirectiveOccurrence.REPLACEMENT).orElseThrow());
            assertEquals(0, definition.range().begin().offset());
        }
    }
}
