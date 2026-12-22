/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.DirectiveOccurrence;
import com.kniazkov.cpg.tree.cpp.DirectiveOccurrence.Outcome;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "16.1/5", title = "#ifdef and #ifndef")
class CppMacroDefinednessStatementTest {
    @Test
    void comparesBothDefinednessDirectivesAgainstTheirEquivalentExpressions() {
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final String branch = "\nint mode() { return 1; }\n#else\nint mode() { return 2; }\n#endif";
            for (final String setup : List.of("", "#define NAME 0\n", "#define NAME\n")) {
                assertEquals(answer(parser.parse(setup + "#ifdef NAME" + branch)),
                    answer(parser.parse(setup + "#if defined(NAME)" + branch)));
                assertEquals(answer(parser.parse(setup + "#ifndef NAME" + branch)),
                    answer(parser.parse(setup + "#if !defined(NAME)" + branch)));
            }
        }
    }

    @Test
    void usesMembershipInsteadOfReplacementValueAndKeepsUnitsIndependent() {
        final String branches = "#ifdef DEBUG\nint mode() { return 1; }\n#else\nint mode() { return 2; }\n#endif\n";
        try (var parser = CppDeclarationTest.syntaxParser()) {
            assertEquals(1, answer(parser.parse("#define DEBUG 0\n" + branches)));
            assertEquals(1, answer(parser.parse("#define DEBUG\n" + branches)));
            assertEquals(2, answer(parser.parse("#define DEBUG\n#undef DEBUG\n" + branches)));
            assertEquals(2, answer(parser.parse(branches)));
            final String inverse = branches.replace("#ifdef", "#ifndef");
            assertEquals(1, answer(parser.parse(inverse)));
            assertEquals(2, answer(parser.parse("#define DEBUG\n" + inverse)));
        }
    }

    @Test
    void malformedOperandsAreFalseAndDistinctFromOrdinaryFalseAfterJson() throws Exception {
        final String source = "#ifdef\n#error hidden\n#endif\n#ifndef ONE TWO\n#error hidden\n#endif\n"
            + "#if 0\n#ifdef\n#endif\n#ifndef ONE TWO\n#endif\n#endif\n"
            + "#ifdef UNKNOWN\n#error hidden\n#endif\nint mode() { return 3; }\n";
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var graph = GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(parser.parse(source)));
            final var invalid = CppDirectiveStatementTest.occurrences(graph).stream()
                .filter(item -> item.outcome() == Outcome.INVALID_CONDITION).toList();
            assertEquals(List.of(1, 4), invalid.stream().map(item -> item.range().begin().line()).toList());
            assertEquals(List.of("invalidCondition", "invalidCondition"), invalid.stream()
                .map(item -> graph.property(item, DirectiveOccurrence.OUTCOME).orElseThrow()).toList());
            assertEquals(List.of("preprocessing.invalidCondition", "preprocessing.invalidCondition"),
                DiagnosticCollector.collect(graph).stream().map(item -> item.code()).toList());
            assertEquals(3, answer(graph));
        }
    }

    private static int answer(final Graph graph) {
        final var functions = ((TranslationUnit) graph.root()).functions();
        assertEquals(1, functions.size());
        final var returned = (Return) functions.getFirst().body().statements().getFirst();
        return ((IntegerLiteral) returned.expression().orElseThrow()).value();
    }
}
