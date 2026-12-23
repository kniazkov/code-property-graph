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
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class CppKeywordIT extends CliTestSupport {
    @Test
    void directAndGeneratedReservedNameRetainFollowingReturn() throws Exception {
        Files.copy(Path.of("src/test/resources/fixtures/cpp/03/lexical/keywords/reserved-example.cpp"), temp.resolve("direct.cpp"));
        Files.writeString(temp.resolve("generated.cpp"), "#define WORD and\nint f() { int WORD; return 3; }\n");
        Files.writeString(temp.resolve("valid.cpp"), "int f() { int value; return 3; }\n");
        for (final String form : java.util.List.of("direct", "generated", "valid")) {
            final var run = run("--language", "cpp03", form + ".cpp", "--json", form + ".json");
            final boolean valid = form.equals("valid");
            assertEquals(valid ? 0 : 1, run.status());
            assertEquals(valid ? "" : form + ".cpp:" + (form.equals("direct") ? "1" : "2")
                + ":15: ERROR syntax.reservedIdentifier and", run.error().strip());
            final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve(form + ".json")));
            final var f = assertInstanceOf(TranslationUnit.class, graph.root()).functions().getFirst();
            assertEquals(3, assertInstanceOf(IntegerLiteral.class, assertInstanceOf(Return.class,
                f.body().statements().getLast()).expression().orElseThrow()).value());
            final var reports = DiagnosticCollector.collect(graph);
            assertEquals(valid ? 0 : 1, reports.size());
            if (!valid) {
                assertEquals(Diagnostic.Phase.SYNTAX, reports.getFirst().phase());
                assertEquals("syntax.reservedIdentifier", reports.getFirst().code());
                assertEquals(java.util.List.of("and"), reports.getFirst().parameters());
            }
        }
    }
}
