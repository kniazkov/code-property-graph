/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Position;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppCommentsIT extends CliTestSupport {

    private static final Path FIXTURES = Path.of("src/test/resources/fixtures/cpp/03/lexical");

    @Test
    void packagedCliPreservesSplicedCommentsAndOnePrimaryEofReport() throws Exception {
        final var fixture = Files.readString(FIXTURES.resolve("Comments.cpp"));
        final var broken = Files.readString(FIXTURES.resolve("UnterminatedComment.cpp"));
        for (final String ending : List.of("\n", "\r\n", "\r")) {
            final String text = fixture.replace("\n", ending);
            Files.writeString(temp.resolve("Comments.cpp"), text);
            final var success = run("--language", "cpp03", "Comments.cpp", "--json", "comments.json");
            assertEquals(0, success.status(), success.error());
            assertTrue(success.error().isEmpty());
            final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("comments.json")));
            final var unit = assertInstanceOf(TranslationUnit.class, graph.root());
            assertEquals(List.of("f"), unit.functions().stream().map(f -> f.name()).toList());
            final var sum = assertInstanceOf(Addition.class,
                assertInstanceOf(Return.class, unit.functions().getFirst().body().statements().getFirst()).expression().orElseThrow());
            assertEquals(1, assertInstanceOf(IntegerLiteral.class, sum.left()).value());
            assertEquals(2, assertInstanceOf(IntegerLiteral.class, sum.right()).value());
            assertEquals(3, sum.fragment().orElseThrow().begin().line());
            assertEquals(text.indexOf("1/**/"), sum.fragment().orElseThrow().begin().offset());
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());

            final String badText = broken.replace("\n", ending);
            Files.writeString(temp.resolve("UnterminatedComment.cpp"), badText);
            final var failure = run("--language", "cpp03", "UnterminatedComment.cpp", "--json", "broken.json");
            assertEquals(1, failure.status());
            assertEquals("UnterminatedComment.cpp:2:1: ERROR lexicalError UNTERMINATED_BLOCK_COMMENT", failure.error().strip());
            final var partial = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("broken.json")));
            final var reports = DiagnosticCollector.collect(partial);
            assertEquals(1, reports.size());
            final var report = reports.getFirst();
            assertEquals(Diagnostic.Phase.LEXICAL, report.phase());
            assertEquals("lexicalError", report.code());
            assertEquals(List.of("UNTERMINATED_BLOCK_COMMENT"), report.parameters());
            assertEquals(new Position(2, 1, badText.indexOf("/*")), report.fragment().orElseThrow().begin());
            assertEquals(badText.length(), report.fragment().orElseThrow().end().offset());
            assertEquals(1, partial.nodes().stream().filter(Diagnostic.class::isInstance).count());
            assertEquals(1, partial.incoming(report, Relation.HAS_DIAGNOSTIC).size());
            final var f = ((TranslationUnit) partial.root()).functions().getFirst();
            assertEquals("f", f.name());
            assertEquals(1, assertInstanceOf(IntegerLiteral.class,
                assertInstanceOf(Return.class, f.body().statements().getFirst()).expression().orElseThrow()).value());
        }
    }
}
