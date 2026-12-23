/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Position;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppSourceAlphabetIT extends CliTestSupport {

    private static final Path FIXTURES = Path.of("src/test/resources/fixtures/cpp/03/lexical");

    @Test
    void packagedCliRetainsTrigraphAndSpliceCoordinatesAcrossAllPhysicalEndings() throws Exception {
        final String fixture = Files.readString(FIXTURES.resolve("Trigraph.cpp"));
        for (final String ending : List.of("\n", "\r\n", "\r")) {
            final String text = fixture.replace("\n", ending);
            Files.writeString(temp.resolve("Trigraph.cpp"), text);
            final var result = run("--language", "cpp03", "Trigraph.cpp", "--json", "trigraph.json");
            assertEquals(0, result.status(), result.error());
            assertTrue(result.error().isEmpty());
            final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("trigraph.json")));
            final var unit = assertInstanceOf(TranslationUnit.class, graph.root());
            final var f = unit.functions().getFirst();
            final var literal = assertInstanceOf(IntegerLiteral.class,
                assertInstanceOf(Return.class, f.body().statements().getFirst()).expression().orElseThrow());
            assertEquals(16, literal.value());
            assertEquals(3, literal.fragment().orElseThrow().begin().line());
            assertEquals(text.lastIndexOf("N"), literal.fragment().orElseThrow().begin().offset());
            assertEquals(text.indexOf("??<"), f.body().fragment().orElseThrow().begin().offset());
            assertEquals(text.indexOf("??>") + 3, f.body().fragment().orElseThrow().end().offset());
            assertEquals(ComputedType.Kind.INT, assertInstanceOf(ComputedType.class,
                only(graph, literal, Relation.HAS_TYPE)).kind());
            final var expansion = only(graph, literal, Relation.HAS_MACRO_EXPANSION);
            assertEquals("N", graph.property(expansion, Properties.NAME).orElseThrow());
            final var token = only(graph, expansion, Relation.HAS_MACRO_TOKEN);
            assertEquals("16", graph.property(token, Properties.NAME).orElseThrow());
            final var origin = only(graph, token, Relation.MACRO_TOKEN_ORIGIN);
            final var range = origin.fragment().orElseThrow();
            assertEquals(1, range.begin().line());
            assertEquals(2, range.end().line());
            assertEquals(2, range.end().column());
            assertEquals(text.indexOf("1??/"), range.begin().offset());
            assertEquals(text.indexOf("6") + 1, range.end().offset());
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        }
    }

    @Test
    void adjacentQuestionMarksAreGrammarRecoveryNotLexicalError() throws Exception {
        Files.copy(FIXTURES.resolve("QuestionRecovery.cpp"), temp.resolve("QuestionRecovery.cpp"));
        final var result = run("--language", "cpp03", "QuestionRecovery.cpp", "--json", "recovery.json");
        assertEquals(1, result.status());
        assertEquals("QuestionRecovery.cpp:1:13: ERROR expectedToken expression, QUESTION", result.error().strip());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("recovery.json")));
        final var reports = DiagnosticCollector.collect(graph);
        assertEquals(1, reports.size());
        final var diagnostic = reports.getFirst();
        assertEquals(Diagnostic.Phase.SYNTAX, diagnostic.phase());
        assertEquals("expectedToken", diagnostic.code());
        assertEquals(List.of("expression", "QUESTION"), diagnostic.parameters());
        assertEquals(new Position(1, 13, 12), diagnostic.fragment().orElseThrow().begin());
        final var unit = assertInstanceOf(TranslationUnit.class, graph.root());
        final var tail = unit.functions().getLast();
        assertEquals("tail", tail.name());
        assertEquals(7, assertInstanceOf(IntegerLiteral.class,
            assertInstanceOf(Return.class, tail.body().statements().getFirst()).expression().orElseThrow()).value());
    }

    private static Node only(final Graph graph, final Node node, final Relation relation) {
        final var matches = graph.edges(node).stream().filter(edge -> edge.relation() == relation).toList();
        assertEquals(1, matches.size());
        return matches.getFirst().node();
    }
}
