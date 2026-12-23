/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.analysis.CppIntegralType;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppIntegerTypesIT extends CliTestSupport {
    @Test
    void packagedCliPreservesTypeRanksAndTargetSpecificWidths() throws Exception {
        Files.copy(Path.of("src/test/resources/fixtures/cpp/03/literals/integer-types.cpp"),
            temp.resolve("types.cpp"));
        for (final String model : List.of("ilp32", "lp64")) {
            final var run = run("--language", "cpp03", "--cpp-data-model", model, "types.cpp", "--json", model + ".json");
            assertEquals(0, run.status(), run.error());
            final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve(model + ".json")));
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            final var unit = assertInstanceOf(TranslationUnit.class, graph.root());
            final var call = assertInstanceOf(NamedCall.class, assertInstanceOf(ExpressionStatement.class,
                unit.functions().getFirst().body().statements().getFirst()).expression().orElseThrow());
            assertTrue(graph.edges(call).stream().noneMatch(e -> e.relation() == Relation.CALLS || e.relation() == Relation.HAS_TYPE));
            final var expected = List.of(ComputedType.Kind.INT, ComputedType.Kind.UNSIGNED_INT, ComputedType.Kind.LONG,
                ComputedType.Kind.UNSIGNED_LONG, ComputedType.Kind.UNSIGNED_INT);
            final var actual = new java.util.ArrayList<ComputedType>();
            for (int i = 0; i < expected.size(); i++) {
                final var literal = assertInstanceOf(IntegerLiteral.class, call.arguments().get(i));
                final var type = assertInstanceOf(ComputedType.class, graph.edges(literal).stream()
                    .filter(e -> e.relation() == Relation.HAS_TYPE).findFirst().orElseThrow().node());
                actual.add(type);
                assertEquals(expected.get(i), type.kind());
                assertEquals(i == 4 ? BigInteger.ONE.shiftLeft(32).subtract(BigInteger.ONE) : BigInteger.valueOf(12), literal.exactValue());
                assertEquals(i == 2 || i == 3 ? model.equals("ilp32") ? 32 : 64 : 32,
                    CppIntegralType.layoutForNode(graph, literal).orElseThrow().bits());
                if (i != 0) {
                    assertTrue(graph.property(literal, Properties.CONSTANT_VALUE).isEmpty());
                }
            }
            assertSame(actual.get(1), actual.get(4));
            assertNotSame(actual.get(0), actual.get(2));
            assertNotSame(actual.get(1), actual.get(3));
        }
    }
}
