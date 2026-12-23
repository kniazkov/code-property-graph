/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.ErrorExpression;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringLiteral;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppUcnResearchIT extends CliTestSupport {

    @Test
    void exactLegacyCpp03PolicyDoesNotFollowCompilerAcceptanceOfLaterLiteralRule() throws Exception {
        final Path fixtures = Path.of("src/test/resources/fixtures/cpp/03/lexical/ucn");
        for (final String value : List.of("00E9", "0041", "001F", "007F")) {
            for (final String form : List.of("direct", "macro")) {
                final String file = "U" + value + "-" + form + ".cpp";
                Files.copy(fixtures.resolve(file), temp.resolve(file));
                final var run = run("--language", "cpp03", file, "--json", file + ".json");
                final boolean accepted = value.equals("00E9");
                assertEquals(accepted ? 0 : 1, run.status());
                assertEquals(accepted ? "" : file + ":" + (form.equals("direct") ? 1 : 2)
                    + (form.equals("direct") ? ":12" : ":11") + ": ERROR syntax.invalidStringLiteral \\u" + value
                    + ", " + (value.equals("0041") ? "basicSource" : "control"), run.error().strip());
                final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve(file + ".json")));
                final var f = assertInstanceOf(TranslationUnit.class, graph.root()).functions().getFirst();
                final var expression = assertInstanceOf(ExpressionStatement.class,
                    f.body().statements().getFirst()).expression().orElseThrow();
                if (accepted) {
                    assertEquals("é", assertInstanceOf(StringLiteral.class, expression).value());
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                } else {
                    assertEquals("syntax.invalidStringLiteral", assertInstanceOf(ErrorExpression.class, expression).code());
                    final var reports = DiagnosticCollector.collect(graph);
                    assertEquals(1, reports.size());
                    assertEquals(Diagnostic.Phase.SYNTAX, reports.getFirst().phase());
                    assertEquals(expression.fragment().orElseThrow().begin(), reports.getFirst().fragment().orElseThrow().begin());
                }
                assertEquals(0, assertInstanceOf(IntegerLiteral.class,
                    assertInstanceOf(Return.class, f.body().statements().getLast()).expression().orElseThrow()).value());
            }
        }
    }
}
