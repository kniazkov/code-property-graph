/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.Expression;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
@Statement(corpus = "cpp/03", id = "16.3/8", title = "Object-Like Macro Expansion")
class CppObjectMacroExpansionStatementTest {
    @Test
    void aliasesRescanInConditionAndInOrdinaryUseAndCanReachAFunctionMacro() throws Exception {
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("aliases.cpp", """
                #define A 1
                #define B A
                #define PASS(x) x
                #define BRIDGE PASS
                #if B
                int ordinary() { return B; }
                int throughFunction() { return BRIDGE(B); }
                #endif
                """)));
            assertEquals(1, DirectiveLifecycleChecks.value(graph, "ordinary").value());
            assertEquals(1, DirectiveLifecycleChecks.value(graph, "throughFunction").value());
            DirectiveLifecycleChecks.assertBinding(graph, "ordinary", "B", 6, 2);
            DirectiveLifecycleChecks.assertBinding(graph, "throughFunction", "BRIDGE", 7, 4);
            final var condition = CppDirectiveStatementTest.occurrences(graph).stream()
                .filter(d -> d.name().equals("if")).findFirst().orElseThrow();
            assertEquals(List.of("B"), DirectiveLifecycleChecks.expansionNames(graph, condition));
        }
    }

    @Test
    void parsesIssueExampleAndUsesThePhysicalInvocationForGeneratedTokens() {
        final var source = new StringSource("#define WIDTH 16\n#define PLUS +\n#define EMPTY\n"
            + "int f(int x) { return EMPTY x PLUS WIDTH; }\n");
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var graph = parser.parse(source);
            final var addition = assertInstanceOf(Addition.class, expression((TranslationUnit) graph.root(), 0));
            final var value = addition.children("right").stream().findFirst().orElseThrow();
            assertEquals(16, assertInstanceOf(IntegerLiteral.class, value).value());
            assertEquals("WIDTH", source.text(value.fragment().orElseThrow()));
            assertEquals(GraphSerializer.serialize(Graph.builder().setRoot(graph.root()).create()),
                GraphSerializer.serialize(Graph.builder().setRoot(parser.parse(source).root()).create()));
        }
    }

    @Test
    void expandsWithTheTableAtEachUseAndStopsAfterUndef() {
        final var source = new StringSource("#define A B\n#define B 7\nint f() { return A; }\n"
            + "int again() { return A; }\n#undef B\n#define B 9\nint g() { return A; }\n"
            + "#undef A\nint h() { return A; }\n");
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var unit = (TranslationUnit) parser.parse(source).root();
            assertEquals(7, assertInstanceOf(IntegerLiteral.class, expression(unit, 0)).value());
            assertEquals(7, assertInstanceOf(IntegerLiteral.class, expression(unit, 1)).value());
            assertEquals(9, assertInstanceOf(IntegerLiteral.class, expression(unit, 2)).value());
            assertInstanceOf(Variable.class, expression(unit, 3));
        }
    }

    @Test
    void stopsDirectAndMutualCyclesAndDoesNotExecuteGeneratedDirectives() {
        final var source = new StringSource("#define SELF SELF\n#define A B\n#define B A\n"
            + "#define HASH #\nint f() { return SELF; }\nint g() { return A; }\n"
            + "HASH define LOST 1\n");
        final var preprocessed = CppPreprocessor.scan(source);
        assertEquals(List.of("SELF", "A", "#"), preprocessed.expansions().stream()
            .map(item -> item.tokens().getFirst().spelling()).toList());
        assertTrue(preprocessed.reports().isEmpty());
        assertEquals(4, preprocessed.occurrences().size());
        assertTrue(!preprocessed.macros().containsKey("LOST"));
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var unit = (TranslationUnit) parser.parse(source.text().replace("HASH define LOST 1\n", "")).root();
            assertInstanceOf(Variable.class, expression(unit, 0));
            assertInstanceOf(Variable.class, expression(unit, 1));
        }
    }

    private static Expression expression(final TranslationUnit unit, final int index) {
        final var returning = (Return) unit.functions().get(index).body().statements().getFirst();
        return returning.expression().orElseThrow();
    }
}
