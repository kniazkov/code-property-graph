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
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class CppIntegerMagnitudeIT extends CliTestSupport {
    @Test
    void packagedCliKeepsSmallValueAndSelectsLongForWideDecimalMagnitude() throws Exception {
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

        // A complete wide literal selects long in the default LP64 model, without narrowing its magnitude.
        Files.writeString(temp.resolve("wide.cpp"), "int f() { return 2147483648; }\nint tail() { return 7; }\n");
        final var wide = run("--language", "cpp03", "wide.cpp", "--json", "wide.json");
        assertEquals(0, wide.status(), wide.error());
        final var partial = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("wide.json")));
        final var recovered = assertInstanceOf(TranslationUnit.class, partial.root());
        final var literal = assertInstanceOf(IntegerLiteral.class,
            assertInstanceOf(Return.class, recovered.functions().getFirst().body().statements().getLast()).expression().orElseThrow());
        assertEquals(BigInteger.ONE.shiftLeft(31), literal.exactValue());
        assertEquals("2147483648", literal.spelling());
        assertThrows(ArithmeticException.class, literal::value);
        assertTrue(DiagnosticCollector.collect(partial).isEmpty());
        assertEquals("wide.cpp", literal.fragment().orElseThrow().source().name());
        assertEquals(17, literal.fragment().orElseThrow().begin().offset());
        assertEquals(27, literal.fragment().orElseThrow().end().offset());
        assertTrue(partial.property(literal, Properties.CONSTANT_VALUE).isEmpty());
        assertEquals(ComputedType.Kind.LONG, assertInstanceOf(ComputedType.class, partial.edges(literal).stream()
            .filter(edge -> edge.relation() == Relation.HAS_TYPE).findFirst().orElseThrow().node()).kind());
        final var tail = assertInstanceOf(IntegerLiteral.class,
            assertInstanceOf(Return.class, recovered.functions().getLast().body().statements().getLast()).expression().orElseThrow());
        assertEquals(7, tail.value());
        assertEquals(7, partial.property(tail, Properties.CONSTANT_VALUE).orElseThrow());
    }
}
