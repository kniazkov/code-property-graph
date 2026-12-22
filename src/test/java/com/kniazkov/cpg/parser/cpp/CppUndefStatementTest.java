/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.cpp.DirectiveOccurrence.Outcome;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "16.3.5/2", title = "The #undef Directive")
class CppUndefStatementTest {
    @Test
    void undefSelectsTheExpectedOrdinaryOkExpansion() {
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var graph = parser.parse("""
                #define X 1
                #undef X
                #ifndef X
                #define OK 1
                #else
                #define OK 0
                #endif
                int main() { return OK; }
                """);
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            final var integer = graph.nodes().stream().filter(com.kniazkov.cpg.tree.IntegerLiteral.class::isInstance)
                .map(com.kniazkov.cpg.tree.IntegerLiteral.class::cast).findFirst().orElseThrow();
            assertEquals(1, integer.value());
        }
    }

    @Test
    void handlesEmptyDefinitionAndNoOpUndefWithoutExpandingWrittenDirectiveName() {
        final var source = new StringSource("#define FLAG\n#undef UNKNOWN\n#undef FLAG\n#define TILE 16\n"
            + "#define CMD define\n#CMD LOST 1\n");
        final var snapshot = CppPreprocessor.scan(source);
        assertEquals(List.of("CMD", "TILE"), snapshot.macros().keySet().stream().sorted().toList());
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var graph = parser.parse(source);
            final var occurrences = CppDirectiveStatementTest.occurrences(graph);
            assertEquals("", occurrences.getFirst().replacement());
            assertEquals(List.of(Outcome.MACRO_DEFINED, Outcome.NO_EFFECT, Outcome.MACRO_UNDEFINED,
                Outcome.MACRO_DEFINED, Outcome.MACRO_DEFINED, Outcome.UNSUPPORTED_DIRECTIVE),
                occurrences.stream().map(item -> item.outcome()).toList());
            assertEquals(List.of("CMD"), DiagnosticCollector.collect(graph).getFirst().parameters());
        }
    }

    @Test
    void invalidAndInactiveOperationsLeaveTheTableUntouched() {
        final var source = new StringSource("#define X 1\n#define\n#undef X extra\n#if 0\n#undef X\n"
            + "#define HIDDEN 2\n#endif\n");
        final var snapshot = CppPreprocessor.scan(source);
        assertEquals("1", snapshot.macros().get("X").tokens().getFirst().spelling());
        assertFalse(snapshot.macros().containsKey("HIDDEN"));
        assertEquals(2, snapshot.reports().size());
        assertTrue(snapshot.reports().stream().allMatch(item -> item.occurrence().outcome() == Outcome.INVALID_MACRO_DIRECTIVE));
    }
}
