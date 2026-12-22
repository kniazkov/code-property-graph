/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.StringSource;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "16.3/3", title = "Redefining Function-Like Macros")
class CppFunctionMacroRedefinitionStatementTest {
    @Test
    void identicallyDefinedFunctionMacroStillSubstitutesItsOriginalSignature() throws Exception {
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse("""
                #define F(a) ((a) + 1)
                #define F(a) ((a) + 1)
                int value() { return F(2); }
                """));
            assertTrue(com.kniazkov.cpg.analysis.DiagnosticCollector.collect(graph).isEmpty());
            final var expression = DirectiveLifecycleChecks.expression(graph, "value");
            assertEquals(List.of(2, 1), DirectiveLifecycleChecks.binaryValues(expression, com.kniazkov.cpg.tree.Addition.class));
            final var expansion = DirectiveLifecycleChecks.targets(graph, expression,
                com.kniazkov.cpg.graph.Relation.HAS_MACRO_EXPANSION).getFirst();
            final var definition = DirectiveLifecycleChecks.targets(graph, expansion,
                com.kniazkov.cpg.graph.Relation.HAS_MACRO_DEFINITION).getFirst();
            assertEquals(1, definition.fragment().orElseThrow().begin().line());
        }
    }

    @Test
    void switchesOnlyAfterValidConflictsInParametersReplacementOrKind() {
        final var input = new StringSource("#define F(a) a + 1\n#define F( a ) a /*gap*/ +   1\n"
            + "#define F(b) b + 1\n#define F(b) b+1\n#define F(b,c) b+1\n#define F 5\n"
            + "int f() { return F; }\n#define F() 8\nint g() { return F; }\n#define F(,x) 3\n");
        final var result = CppPreprocessor.scan(input);
        assertEquals(List.of(3, 4, 5, 6, 8, 10), result.reports().stream()
            .map(item -> item.occurrence().range().begin().line()).toList());
        assertTrue(result.reports().subList(0, 5).stream()
            .allMatch(item -> item.diagnostic().severity() == Diagnostic.Severity.WARNING));
        assertEquals(Diagnostic.Severity.ERROR, result.reports().getLast().diagnostic().severity());
        assertTrue(result.macros().get("F").functionLike());
        assertEquals(8, result.macros().get("F").range().begin().line());
        assertEquals(List.of("5"), result.expansions().stream()
            .flatMap(item -> item.tokens().stream()).map(CppToken::spelling).toList());
    }
}
