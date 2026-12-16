/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.IntegerLiteral;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MainTest {
    @TempDir Path temp;

    @Test
    void warningsAreReportedAndAllowSuccessWithOrWithoutExport() throws Exception {
        var root = new IntegerLiteral(null, 7);
        var warning = new Diagnostic(null, Diagnostic.Phase.SEMANTIC, Diagnostic.Severity.WARNING,
            "test.warning", List.of());
        var graph = Graph.builder().setRoot(root).addEdge(root, warning, Relation.HAS_DIAGNOSTIC).create();
        var output = temp.resolve("graph.json");
        var errors = new ByteArrayOutputStream();
        for (var args : List.of(new String[]{"--language", "cpp03", "sample.cpp"},
            new String[]{"--language", "cpp03", "sample.cpp", "--json", output.toString()})) {
            assertEquals(0, Main.export(CommandLine.parse(args), graph, new PrintStream(errors)));
            assertTrue(errors.toString().contains("WARNING test.warning"));
        }
        assertTrue(Files.readString(output).contains("test.warning"));
    }
}
