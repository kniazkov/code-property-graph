/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.tree.ErrorExpression;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class CppIntegerMagnitudeIT extends CliTestSupport {
    @Test
    void packagedCliKeepsSmallValueAndStillRejectsNotYetSupportedLexicalMagnitude() throws Exception {
        Files.copy(Path.of("src/test/resources/fixtures/cpp/03/contracts/IntegerMagnitude.cpp"),
            temp.resolve("IntegerMagnitude.cpp"));
        final var valid = run("--language", "cpp03", "IntegerMagnitude.cpp", "--json", "valid.json");
        assertEquals(0, valid.status(), valid.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("valid.json")));
        final var unit = assertInstanceOf(TranslationUnit.class, graph.root());
        final var small = assertInstanceOf(IntegerLiteral.class,
            assertInstanceOf(Return.class, unit.functions().getFirst().body().statements().getLast()).expression().orElseThrow());
        assertEquals(Integer.MAX_VALUE, small.value());
        assertEquals(BigInteger.valueOf(Integer.MAX_VALUE), small.exactValue());
        assertEquals(Integer.MAX_VALUE, graph.property(small, Properties.CONSTANT_VALUE).orElseThrow());

        // The exact tree representation is ready; accepting new source tokens is a separate issue.
        Files.writeString(temp.resolve("wide.cpp"), "int f() { return 2147483648; }\nint tail() { return 7; }\n");
        final var invalid = run("--language", "cpp03", "wide.cpp", "--json", "wide.json");
        assertEquals(1, invalid.status(), invalid.error());
        final var partial = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("wide.json")));
        final var recovered = assertInstanceOf(TranslationUnit.class, partial.root());
        final var error = assertInstanceOf(ErrorExpression.class,
            assertInstanceOf(Return.class, recovered.functions().getFirst().body().statements().getLast()).expression().orElseThrow());
        assertEquals("invalidInteger", error.code());
        final var report = DiagnosticCollector.collect(partial);
        assertEquals(1, report.size());
        assertEquals("invalidInteger", report.getFirst().code());
        assertEquals(java.util.List.of("intRange"), report.getFirst().parameters());
        assertEquals("wide.cpp", report.getFirst().fragment().orElseThrow().source().name());
        assertEquals(17, report.getFirst().fragment().orElseThrow().begin().offset());
        assertEquals(27, report.getFirst().fragment().orElseThrow().end().offset());
        assertTrue(partial.property(error, Properties.CONSTANT_VALUE).isEmpty());
        final var tail = assertInstanceOf(IntegerLiteral.class,
            assertInstanceOf(Return.class, recovered.functions().getLast().body().statements().getLast()).expression().orElseThrow());
        assertEquals(7, tail.value());
        assertEquals(7, partial.property(tail, Properties.CONSTANT_VALUE).orElseThrow());
    }
}
