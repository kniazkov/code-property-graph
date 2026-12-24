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
import com.kniazkov.cpg.tree.BooleanLiteral;
import com.kniazkov.cpg.tree.Call;
import com.kniazkov.cpg.tree.CharacterLiteral;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.FloatingLiteral;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.StringLiteral;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppLiteralKindsIT extends CliTestSupport {
    @Test
    void packagedCliWritesFiveOrderedLiteralKindsAndMacroProvenance() throws Exception {
        Files.copy(Path.of("src/test/resources/fixtures/cpp/03/literals/literal-kinds.cpp"), temp.resolve("kinds.cpp"));
        final var result = run("--language", "cpp03", "kinds.cpp", "--json", "kinds.json");
        assertEquals(0, result.status(), result.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("kinds.json")));
        final var calls = graph.treeNodes().stream().filter(Call.class::isInstance).map(Call.class::cast).toList();
        assertEquals(1, calls.size());
        final var args = calls.getFirst().arguments();
        assertEquals(5, args.size());
        final var integer = assertInstanceOf(IntegerLiteral.class, args.get(0));
        final var character = assertInstanceOf(CharacterLiteral.class, args.get(1));
        final var floating = assertInstanceOf(FloatingLiteral.class, args.get(2));
        final var string = assertInstanceOf(StringLiteral.class, args.get(3));
        final var bool = assertInstanceOf(BooleanLiteral.class, args.get(4));
        assertEquals(42, integer.value());
        assertEquals(BigInteger.valueOf(65), character.exactValue());
        assertEquals("3.14", floating.spelling());
        assertEquals("ok", string.value());
        assertTrue(bool.value());
        assertEquals(42, graph.property(integer, Properties.CONSTANT_VALUE).orElseThrow());
        assertEquals(new BigInteger("7070651414971679"), graph.property(floating, Properties.FLOATING_CONSTANT_COEFFICIENT).orElseThrow());
        assertEquals(-51, graph.property(floating, Properties.FLOATING_CONSTANT_EXPONENT).orElseThrow());
        assertTrue(graph.property(bool, Properties.BOOLEAN_CONSTANT_VALUE).orElseThrow());
        assertEquals(List.of(ComputedType.Kind.INT, ComputedType.Kind.CHAR, ComputedType.Kind.DOUBLE, ComputedType.Kind.BOOL),
            List.of(integer, character, floating, bool).stream().map(node -> assertInstanceOf(ComputedType.class,
                graph.edges(node).stream().filter(e -> e.relation() == Relation.HAS_TYPE).findFirst().orElseThrow().node()).kind()).toList());
        final var expansion = graph.edges(floating).stream().filter(e -> e.relation() == Relation.HAS_MACRO_EXPANSION)
            .findFirst().orElseThrow().node();
        final var emitted = graph.edges(expansion).stream().filter(e -> e.relation() == Relation.HAS_MACRO_TOKEN)
            .findFirst().orElseThrow().node();
        assertEquals("3.14", graph.property(emitted, Properties.NAME).orElseThrow());
        assertTrue(graph.edges(emitted).stream().noneMatch(e -> e.relation() == Relation.HAS_TYPE));
        final var array = assertInstanceOf(ComputedType.class, graph.edges(string).stream()
            .filter(e -> e.relation() == Relation.HAS_TYPE).findFirst().orElseThrow().node());
        assertEquals(ComputedType.Kind.ARRAY, array.kind());
        assertEquals(BigInteger.valueOf(3), array.arrayBound().orElseThrow());
        final var element = assertInstanceOf(ComputedType.class, graph.edges(array).stream()
            .filter(e -> e.relation() == Relation.TYPE_ELEMENT).findFirst().orElseThrow().node());
        assertEquals(ComputedType.Kind.CHAR, element.kind());
        assertEquals(com.kniazkov.cpg.tree.CvQualifiers.CONST, element.qualifiers());
        assertEquals(List.of(BigInteger.valueOf(111), BigInteger.valueOf(107), BigInteger.ZERO),
            string.executionCodes().orElseThrow());
        assertTrue(graph.property(string, Properties.CONSTANT_VALUE).isEmpty());
        assertTrue(DiagnosticCollector.collect(graph).isEmpty());
    }
}
