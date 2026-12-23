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
import com.kniazkov.cpg.tree.ErrorExpression;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringLiteral;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppMaximalNumberIT extends CliTestSupport {
    @Test
    void packagedCliStringizesBeforeConversionAndRecoversWholeMalformedCandidate() throws Exception {
        Files.copy(Path.of("src/test/resources/fixtures/cpp/03/lexical/numbers/maximal-example.cpp"),
            temp.resolve("maximal.cpp"));
        final var valid = run("--language", "cpp03", "maximal.cpp", "--json", "maximal.json");
        assertEquals(0, valid.status(), valid.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("maximal.json")));
        assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        final var literal = graph.treeNodes().stream().filter(StringLiteral.class::isInstance)
            .map(StringLiteral.class::cast).findFirst().orElseThrow();
        assertEquals("1Ex", literal.value());
        final var origin = graph.edges(literal).stream().filter(e -> e.relation() == Relation.MACRO_ARGUMENT_ORIGIN)
            .findFirst().orElseThrow().node();
        final var source = Files.readString(temp.resolve("maximal.cpp"));
        final var range = origin.fragment().orElseThrow();
        assertEquals("1Ex", source.substring(range.begin().offset(), range.end().offset()));
        assertEquals(3, graph.treeNodes().stream().filter(IntegerLiteral.class::isInstance)
            .map(IntegerLiteral.class::cast).findFirst().orElseThrow().value());

        final String input = "#define JOIN(a,b) a##b\nint bad() { return JOIN(1e,+); }\nint tail() { return 3; }\n";
        Files.writeString(temp.resolve("bad.cpp"), input);
        final var invalid = run("--language", "cpp03", "bad.cpp", "--json", "bad.json");
        assertEquals(1, invalid.status(), invalid.error());
        assertTrue(invalid.error().contains("syntax.invalidFloatingLiteral"), invalid.error());
        final var partial = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("bad.json")));
        final var findings = DiagnosticCollector.collect(partial);
        assertEquals(1, findings.size());
        final var report = findings.getFirst();
        assertEquals("syntax.invalidFloatingLiteral", report.code());
        assertEquals(List.of("1e+", "floatingExponentDigits"), report.parameters());
        final var location = report.fragment().orElseThrow();
        assertEquals("JOIN(1e,+)", input.substring(location.begin().offset(), location.end().offset()));
        final var functions = assertInstanceOf(TranslationUnit.class, partial.root()).functions();
        final var error = assertInstanceOf(ErrorExpression.class,
            assertInstanceOf(Return.class, functions.getFirst().body().statements().getFirst()).expression().orElseThrow());
        assertTrue(partial.property(error, Properties.CONSTANT_VALUE).isEmpty());
        assertEquals(3, assertInstanceOf(IntegerLiteral.class,
            assertInstanceOf(Return.class, functions.getLast().body().statements().getFirst()).expression().orElseThrow()).value());
    }
}
