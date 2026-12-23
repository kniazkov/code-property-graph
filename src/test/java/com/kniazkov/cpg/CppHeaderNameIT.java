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
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.LessThan;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.DirectiveOccurrence;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppHeaderNameIT extends CliTestSupport {
    @Test
    void explicitSearchPathAndUndefinedHeaderRecoveryAreVisibleInPackagedCliJson() throws Exception {
        final var fixtures = Path.of("src/test/resources/fixtures/cpp/03/lexical/headers");
        final var sdk = Files.createDirectory(temp.resolve("sdk"));
        Files.copy(fixtures.resolve("cstddef"), sdk.resolve("cstddef"));
        Files.copy(fixtures.resolve("header-example.cpp"), temp.resolve("header.cpp"));
        final var valid = run("--language", "cpp03", "-I", "sdk", "header.cpp", "--json", "header.json");
        assertEquals(0, valid.status(), valid.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("header.json")));
        assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        final var functions = assertInstanceOf(TranslationUnit.class, graph.root()).functions();
        assertEquals(List.of("marker", "f"), functions.stream().map(Function::name).toList());
        final var include = assertInstanceOf(DirectiveOccurrence.class, graph.edges(functions.getFirst()).stream()
            .filter(e -> e.relation() == Relation.FROM_INCLUDE).findFirst().orElseThrow().node());
        assertEquals("<cstddef>", graph.property(include, DirectiveOccurrence.INCLUDE_SPELLING).orElseThrow());
        final var less = assertInstanceOf(LessThan.class, assertInstanceOf(Return.class,
            functions.getLast().body().statements().getFirst()).expression().orElseThrow());
        assertEquals(ComputedType.Kind.BOOL, assertInstanceOf(ComputedType.class, graph.edges(less).stream()
            .filter(e -> e.relation() == Relation.HAS_TYPE).findFirst().orElseThrow().node()).kind());
        for (int i = 0; i < 2; i++) {
            final var operand = i == 0 ? less.left() : less.right();
            assertSame(functions.getLast().parameters().get(i), graph.edges(operand).stream()
                .filter(e -> e.relation() == Relation.REFERS_TO).findFirst().orElseThrow().node());
        }

        // A name that would resolve through path normalization must still be rejected lexically.
        Files.createDirectory(sdk.resolve("a"));
        Files.writeString(sdk.resolve("a/b.h"), "int forbidden();\n");
        final String input = "#include <a//b.h>\n#include <cstddef>\nint tail();\n";
        Files.writeString(temp.resolve("undefined.cpp"), input);
        final var invalid = run("--language", "cpp03", "-I", "sdk", "undefined.cpp", "--json", "undefined.json");
        assertEquals(1, invalid.status(), invalid.error());
        assertTrue(invalid.error().contains("preprocessing.invalidInclude undefinedHeaderContent"), invalid.error());
        final var partial = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("undefined.json")));
        assertEquals(List.of("marker", "tail"), assertInstanceOf(TranslationUnit.class, partial.root()).functions().stream()
            .map(Function::name).toList());
        final var finding = DiagnosticCollector.collect(partial).getFirst();
        assertEquals(1, DiagnosticCollector.collect(partial).size());
        assertEquals("preprocessing.invalidInclude", finding.code());
        assertEquals(List.of("undefinedHeaderContent", "//", "<a//b.h>"), finding.parameters());
        final var range = finding.fragment().orElseThrow();
        assertEquals("#include <a//b.h>", input.substring(range.begin().offset(), range.end().offset()));
        final var rejected = partial.nodes().stream().filter(DirectiveOccurrence.class::isInstance)
            .map(DirectiveOccurrence.class::cast).filter(d -> d.outcome() == DirectiveOccurrence.Outcome.INVALID_INCLUDE)
            .findFirst().orElseThrow();
        assertEquals("<a//b.h>", partial.property(rejected, DirectiveOccurrence.INCLUDE_HEADER_SPELLING).orElseThrow());
        assertTrue(partial.property(rejected, DirectiveOccurrence.INCLUDE_ENTRY_PATH).isEmpty());
    }
}
