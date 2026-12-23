/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.MemberCall;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Position;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class GraphContractsBaselineIT extends CliTestSupport {
    private static final Path CONTRACTS = Path.of("src/test/resources/fixtures/cpp/03/contracts");

    @Test
    void packagedCliKeepsHistoricalFullGraphContractsAndRecoverableDiagnostic() throws Exception {
        for (final String name : List.of("Counter", "Twice", "Macro", "Recovery")) {
            final String file = name + ".cpp";
            Files.copy(name.equals("Counter") ? COUNTER : CONTRACTS.resolve(file), temp.resolve(file));
            final var output = run("--language", "cpp03", file, "--json", name + ".json");
            assertEquals(name.equals("Recovery") ? 1 : 0, output.status(), output.error());
            assertEquals(name.equals("Recovery") ? "Recovery.cpp:1:37: ERROR missingExpression SEMICOLON" : "",
                output.error().strip());
            final var archived = GraphDeserializer.deserializeOrThrow(Files.readString(
                CONTRACTS.resolve("historical").resolve(name + ".full.json")));
            final var current = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve(name + ".json")));
            // Check the same observable relationships at both ends, not JSON IDs or object order.
            for (final var graph : List.of(archived, current)) {
                final var unit = assertInstanceOf(TranslationUnit.class, graph.root());
                assertEquals(file, unit.fragment().orElseThrow().source().name());
                final var reports = DiagnosticCollector.collect(graph);
                if (name.equals("Recovery")) {
                    assertEquals(List.of("missingExpression"), reports.stream().map(item -> item.code()).toList());
                    final var range = reports.getFirst().fragment().orElseThrow();
                    assertEquals(new Position(1, 37, 36), range.begin());
                    assertEquals(range.begin(), range.end());
                    assertEquals(7, assertInstanceOf(IntegerLiteral.class, returned(unit, 1)).value());
                } else {
                    assertTrue(reports.isEmpty());
                    switch (name) {
                        case "Counter" -> {
                            final var call = assertInstanceOf(MemberCall.class, returned(unit, 0));
                            assertEquals("get", call.name());
                            assertEquals("get", graph.property(only(graph, call, Relation.CALLS), Properties.NAME).orElseThrow());
                            assertTrue(graph.edges(call).stream().anyMatch(edge -> edge.relation() == Relation.CFG_NEXT));
                            assertFalse(graph.incoming(call, Relation.DFG_RETURN).isEmpty());
                        }
                        case "Twice" -> {
                            final var addition = assertInstanceOf(Addition.class, returned(unit, 0));
                            final var parameter = unit.functions().getFirst().parameters().getFirst();
                            assertSame(parameter, only(graph, addition.left(), Relation.REFERS_TO));
                            assertSame(parameter, only(graph, addition.right(), Relation.REFERS_TO));
                            assertEquals(ComputedType.Kind.INT,
                                assertInstanceOf(ComputedType.class, only(graph, addition, Relation.HAS_TYPE)).kind());
                        }
                        case "Macro" -> {
                            final var literal = assertInstanceOf(IntegerLiteral.class, returned(unit, 0));
                            assertEquals(16, literal.value());
                            assertEquals(new Position(2, 22, 34), literal.fragment().orElseThrow().begin());
                            final var expansion = only(graph, literal, Relation.HAS_MACRO_EXPANSION);
                            assertEquals("N", graph.property(expansion, Properties.NAME).orElseThrow());
                            assertEquals("N", graph.property(only(graph, expansion, Relation.HAS_MACRO_DEFINITION),
                                Properties.NAME).orElseThrow());
                        }
                        default -> fail("Unexpected fixture");
                    }
                }
            }
        }
    }

    private static Node only(final Graph graph, final Node node, final Relation relation) {
        final var edges = graph.edges(node).stream().filter(edge -> edge.relation() == relation).toList();
        assertEquals(1, edges.size());
        return edges.getFirst().node();
    }

    private static Node returned(final TranslationUnit unit, final int function) {
        return assertInstanceOf(Return.class, unit.functions().get(function).body().statements().getLast())
            .expression().orElseThrow();
    }
}
