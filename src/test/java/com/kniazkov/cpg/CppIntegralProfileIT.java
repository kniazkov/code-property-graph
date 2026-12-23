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
import com.kniazkov.cpg.graph.CppTargetModels;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Position;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppIntegralProfileIT extends CliTestSupport {

    @Test
    void packagedCliPreservesTheLiteralTypeAndProfileInJson() throws Exception {
        Files.copy(Path.of("src/test/resources/fixtures/cpp/03/contracts/IntegralProfile.cpp"),
            temp.resolve("IntegralProfile.cpp"));
        for (final String profile : List.of("ilp32", "lp64")) {
            final var output = profile + ".json";
            final var result = run("--language", "cpp03", "IntegralProfile.cpp",
                "--cpp-data-model", profile, "--json", output);
            assertEquals(0, result.status(), result.error());
            assertTrue(result.error().isEmpty());
            final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve(output)));
            final var unit = assertInstanceOf(TranslationUnit.class, graph.root());
            final var function = unit.functions().getFirst();
            final var returned = assertInstanceOf(Return.class, function.body().statements().getLast());
            final var literal = assertInstanceOf(IntegerLiteral.class, returned.expression().orElseThrow());
            assertEquals(12, literal.value());
            assertEquals(new Position(1, 18, 17), literal.fragment().orElseThrow().begin());
            assertEquals(new Position(1, 20, 19), literal.fragment().orElseThrow().end());
            final var type = assertInstanceOf(ComputedType.class, graph.edges(literal).stream()
                .filter(edge -> edge.relation() == Relation.HAS_TYPE).findFirst().orElseThrow().node());
            assertEquals(ComputedType.Kind.INT, type.kind());
            assertSame(type, graph.edges(function).stream().filter(edge -> edge.relation() == Relation.HAS_TYPE)
                .findFirst().orElseThrow().node());
            final var layout = CppIntegralType.layoutForNode(graph, literal).orElseThrow();
            assertEquals(CppIntegralType.INT, layout.type());
            assertEquals(32, layout.bits());
            assertEquals(BigInteger.valueOf(-2147483648L), layout.minimum());
            assertEquals(BigInteger.valueOf(2147483647L), layout.maximum());
            final var longLayout = CppIntegralType.UNSIGNED_LONG.layout(CppTargetModels.forUnit(graph, unit)).orElseThrow();
            assertEquals(new BigInteger(profile.equals("ilp32") ? "4294967295" : "18446744073709551615"),
                longLayout.maximum());
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        }
    }
}
