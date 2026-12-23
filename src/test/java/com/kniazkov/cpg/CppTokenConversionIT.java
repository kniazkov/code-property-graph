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
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringLiteral;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppTokenConversionIT extends CliTestSupport {
    @Test
    void packagedCliConvertsExactFixtureAndRejectsOnlyActiveOtherToken() throws Exception {
        Files.copy(Path.of("src/test/resources/fixtures/cpp/03/lexical/conversion/conversion-example.cpp"),
            temp.resolve("conversion.cpp"));
        final var valid = run("--language", "cpp03", "conversion.cpp", "--json", "conversion.json");
        assertEquals(0, valid.status(), valid.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("conversion.json")));
        assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        final var f = assertInstanceOf(TranslationUnit.class, graph.root()).functions().getFirst();
        final var sum = assertInstanceOf(Addition.class,
            assertInstanceOf(Return.class, f.body().statements().getFirst()).expression().orElseThrow());
        assertEquals(2, assertInstanceOf(IntegerLiteral.class, sum.left()).value());
        assertEquals(1, assertInstanceOf(IntegerLiteral.class, sum.right()).value());
        assertEquals(3, graph.property(sum, Properties.CONSTANT_VALUE).orElseThrow());
        assertTrue(graph.edges(sum.left()).stream().anyMatch(e -> e.relation() == Relation.HAS_MACRO_EXPANSION));

        final String text = """
            #define STR(x) #x
            const char* raw() { return STR(@); }
            const char* quoted() { return "@"; }
            #if 0
            int ignored() { return @; }
            #endif
            int broken() { return @; }
            int tail() { return 3; }
            """;
        Files.writeString(temp.resolve("active.cpp"), text);
        final var invalid = run("--language", "cpp03", "active.cpp", "--json", "active.json");
        assertEquals(1, invalid.status(), invalid.error());
        assertTrue(invalid.error().contains("lexicalError UNKNOWN_SYMBOL"), invalid.error());
        final var partial = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("active.json")));
        final var findings = DiagnosticCollector.collect(partial);
        assertEquals(1, findings.size());
        final var finding = findings.getFirst();
        assertEquals(Diagnostic.Phase.LEXICAL, finding.phase());
        assertEquals("lexicalError", finding.code());
        final var range = finding.fragment().orElseThrow();
        assertEquals(7, range.begin().line());
        assertEquals("@", text.substring(range.begin().offset(), range.end().offset()));
        assertEquals(List.of("raw", "quoted", "broken", "tail"), assertInstanceOf(TranslationUnit.class, partial.root())
            .functions().stream().map(Function::name).toList());
        assertEquals(List.of("@", "@"), partial.treeNodes().stream().filter(StringLiteral.class::isInstance)
            .map(StringLiteral.class::cast).map(StringLiteral::value).toList());
        assertEquals(3, partial.treeNodes().stream().filter(IntegerLiteral.class::isInstance).map(IntegerLiteral.class::cast)
            .findFirst().orElseThrow().value());
    }
}
