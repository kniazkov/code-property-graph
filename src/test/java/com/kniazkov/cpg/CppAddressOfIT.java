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
import com.kniazkov.cpg.tree.AddressOf;
import com.kniazkov.cpg.tree.Assignment;
import com.kniazkov.cpg.tree.BooleanLiteral;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppAddressOfIT extends CliTestSupport {
    @Test
    void packagedAddressOfAndInvalidBooleanOperandRemainObservableAfterJson() throws Exception {
        Files.copy(Path.of("src/test/resources/fixtures/cpp/03/declarators/address-of.cpp"), temp.resolve("address.cpp"));
        final var result = run("--language", "cpp03", "address.cpp", "--json", "address.json");
        assertEquals(0, result.status(), result.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("address.json")));
        final var body = ((TranslationUnit) graph.root()).functions().getFirst().body().statements();
        final var targets = assertInstanceOf(Declaration.class, body.getFirst()).declarators();
        final var p = assertInstanceOf(Declaration.class, body.get(1)).declarators().getFirst();
        final var first = assertInstanceOf(AddressOf.class, p.initializer().orElseThrow());
        final var assignment = assertInstanceOf(Assignment.class,
            assertInstanceOf(ExpressionStatement.class, body.get(2)).expression().orElseThrow());
        final var second = assertInstanceOf(AddressOf.class, assignment.right());
        assertEquals(List.of(targets.getFirst()), targets(graph, first.operand(), Relation.REFERS_TO));
        assertEquals(List.of(targets.getLast()), targets(graph, second.operand(), Relation.REFERS_TO));
        assertSame(type(graph, p), type(graph, first));
        assertSame(type(graph, p), type(graph, second));
        assertSame(type(graph, p), type(graph, assignment));
        assertEquals(ComputedType.Kind.INT,
            assertInstanceOf(ComputedType.class, targets(graph, type(graph, p), Relation.TYPE_ELEMENT).getFirst()).kind());
        Files.writeString(temp.resolve("bad.cpp"), "#define T true\nvoid f(){ &true; &T; int tail=2; }\n");
        final var bad = run("--language", "cpp03", "bad.cpp", "--json", "bad.json");
        assertEquals(1, bad.status(), bad.error());
        assertEquals(List.of("bad.cpp:2:11: ERROR type.invalidAddressOf BOOL", "bad.cpp:2:18: ERROR type.invalidAddressOf BOOL"),
            bad.error().strip().lines().toList());
        final var partial = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("bad.json")));
        final var statements = ((TranslationUnit) partial.root()).functions().getFirst().body().statements();
        for (int index = 0; index < 2; index++) {
            final var address = assertInstanceOf(AddressOf.class,
                assertInstanceOf(ExpressionStatement.class, statements.get(index)).expression().orElseThrow());
            final var literal = assertInstanceOf(BooleanLiteral.class, address.operand());
            assertTrue(literal.value());
            assertTrue(targets(partial, address, Relation.HAS_TYPE).isEmpty());
            assertEquals(ComputedType.Kind.BOOL, type(partial, literal).kind());
            assertEquals(index, targets(partial, literal, Relation.HAS_MACRO_EXPANSION).size());
        }
        assertEquals(2, DiagnosticCollector.collect(partial).size());
        assertEquals("tail", assertInstanceOf(Declaration.class, statements.getLast()).declarators().getFirst().name());
    }

    private static ComputedType type(final Graph graph, final Node node) {
        return assertInstanceOf(ComputedType.class, targets(graph, node, Relation.HAS_TYPE).getFirst());
    }

    private static List<Node> targets(final Graph graph, final Node node, final Relation relation) {
        return graph.edges(node).stream().filter(edge -> edge.relation() == relation).map(com.kniazkov.cpg.graph.Edge::node).toList();
    }
}
