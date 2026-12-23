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
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class CppIdentifierIT extends CliTestSupport {
    @Test
    void exactExampleAndGeneratedInvalidName() throws Exception {
        Files.copy(Path.of("src/test/resources/fixtures/cpp/03/lexical/ucn/identifier-example.cpp"), temp.resolve("name.cpp"));
        final var valid = run("--language", "cpp03", "name.cpp", "--json", "name.json");
        assertEquals(0, valid.status());
        assertEquals("", valid.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("name.json")));
        final var f = assertInstanceOf(TranslationUnit.class, graph.root()).functions().getFirst();
        final var param = f.parameters().getFirst();
        final var use = assertInstanceOf(Variable.class,
            assertInstanceOf(Return.class, f.body().statements().getFirst()).expression().orElseThrow());
        assertEquals("é", param.name().orElseThrow());
        assertEquals("é", use.name());
        assertSame(param, graph.edges(use).stream().filter(edge -> edge.relation() == Relation.REFERS_TO)
            .findFirst().orElseThrow().node());

        Files.writeString(temp.resolve("bad.cpp"), "#define BAD \\u00D7\nint f() { BAD; return 2; }\n");
        final var invalid = run("--language", "cpp03", "bad.cpp", "--json", "bad.json");
        assertEquals(1, invalid.status());
        assertEquals("bad.cpp:2:11: ERROR lexical.invalidIdentifier \\u00D7, identifierRange", invalid.error().strip());
        final var failed = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("bad.json")));
        final var report = DiagnosticCollector.collect(failed).getFirst();
        assertEquals(Diagnostic.Phase.LEXICAL, report.phase());
        assertEquals(1, DiagnosticCollector.collect(failed).size());
        final var body = assertInstanceOf(TranslationUnit.class, failed.root()).functions().getFirst().body();
        assertEquals(2, assertInstanceOf(IntegerLiteral.class,
            assertInstanceOf(Return.class, body.statements().getLast()).expression().orElseThrow()).value());
    }
}
