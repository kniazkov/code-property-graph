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
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.StringLiteral;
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

    @Test
    void canonicalPhaseFourNamesAndConfiguredKeys() throws Exception {
        Files.writeString(temp.resolve("macro.cpp"), "#define F(\\u00E9) #\\U000000E9\n"
            + "#ifdef \\U000000E9\nint f() { F(abc); return \\U000000e9; }\n#endif\n"
            + "#ifndef \\u00C9\nint g() { return 2; }\n#endif\n");
        final var run = run("--language", "cpp03", "-D\\u00E9=7", "-D\\u00C9=9", "-U\\U000000C9",
            "macro.cpp", "--json", "macro.json");
        assertEquals(0, run.status(), run.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("macro.json")));
        final var functions = assertInstanceOf(TranslationUnit.class, graph.root()).functions();
        assertEquals(2, functions.size());
        final var statements = functions.getFirst().body().statements();
        assertEquals("abc", assertInstanceOf(StringLiteral.class,
            assertInstanceOf(ExpressionStatement.class, statements.getFirst()).expression().orElseThrow()).value());
        assertEquals(7, assertInstanceOf(IntegerLiteral.class,
            assertInstanceOf(Return.class, statements.getLast()).expression().orElseThrow()).value());
        assertTrue(DiagnosticCollector.collect(graph).isEmpty());

        Files.writeString(temp.resolve("bad-key.cpp"), "#define \\u00D7 7\nint f() { return 2; }\n");
        final var bad = run("--language", "cpp03", "bad-key.cpp", "--json", "bad-key.json");
        assertEquals(1, bad.status());
        assertEquals("bad-key.cpp:1:9: ERROR preprocessing.invalidMacroDirective define", bad.error().strip());
    }
}
