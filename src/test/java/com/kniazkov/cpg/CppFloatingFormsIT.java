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
import com.kniazkov.cpg.tree.FloatingLiteral;
import com.kniazkov.cpg.tree.Properties;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppFloatingFormsIT extends CliTestSupport {
    @Test
    void packagedCliPreservesDecimalPointAndPrecisionUnderFrenchLocale() throws Exception {
        Files.copy(Path.of("src/test/resources/fixtures/cpp/03/literals/floating-literals.cpp"), temp.resolve("float.cpp"));
        final var result = launchJvm(null, List.of("-Duser.language=fr", "-Duser.country=FR"),
            "--language", "cpp03", "float.cpp", "--json", "float.json");
        assertEquals(0, result.status(), result.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("float.json")));
        final var literals = graph.treeNodes().stream().filter(FloatingLiteral.class::isInstance)
            .map(FloatingLiteral.class::cast).sorted(java.util.Comparator.comparingInt(
                literal -> literal.fragment().orElseThrow().begin().offset())).toList();
        assertEquals(List.of(".5", "5.", "1e2", "1.5F", "2.0L"), literals.stream().map(FloatingLiteral::spelling).toList());
        assertEquals(List.of(".5", "5.", "1", "1.5", "2.0"), literals.stream().map(FloatingLiteral::mantissa).toList());
        assertEquals(List.of(BigInteger.ZERO, BigInteger.ZERO, BigInteger.TWO, BigInteger.ZERO, BigInteger.ZERO),
            literals.stream().map(FloatingLiteral::exponent).toList());
        assertEquals(List.of(FloatingLiteral.Precision.DOUBLE, FloatingLiteral.Precision.DOUBLE,
            FloatingLiteral.Precision.DOUBLE, FloatingLiteral.Precision.FLOAT, FloatingLiteral.Precision.LONG_DOUBLE),
            literals.stream().map(FloatingLiteral::precision).toList());
        for (final var literal : literals) {
            final var type = graph.edges(literal).stream().filter(e -> e.relation() == Relation.HAS_TYPE)
                .findFirst().orElseThrow().node();
            assertEquals(literal.precision().name(), assertInstanceOf(com.kniazkov.cpg.tree.ComputedType.class, type).kind().name());
            assertTrue(graph.property(literal, Properties.FLOATING_CONSTANT_COEFFICIENT).isPresent());
            assertTrue(graph.property(literal, Properties.CONSTANT_VALUE).isEmpty());
        }
        assertTrue(DiagnosticCollector.collect(graph).isEmpty());
    }
}
