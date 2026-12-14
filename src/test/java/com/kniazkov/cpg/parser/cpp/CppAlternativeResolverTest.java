/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.analysis.CppAlternativeResolver;
import com.kniazkov.cpg.analysis.GraphPassGroup;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.Diagnostic.Phase;
import com.kniazkov.cpg.tree.Diagnostic.Severity;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.Multiplication;
import com.kniazkov.cpg.tree.Property;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.cpp.AmbiguousStatement;
import java.util.List;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(10)
class CppAlternativeResolverTest {

    @Test
    void preparedAlternativesReuseOnlyTheSelectedBranchAndDiscardSpeculativeFacts() {
        final var key = new Property<>("test.speculative", Integer.class);
        try (var parser = CppDeclarationTest.syntaxParser()) {
            for (final String prelude : List.of("typedef int T;", "int T, x;")) {
                final var input = parser.parse("void f() { " + prelude + " T * x; }");
                final var choice = assertInstanceOf(AmbiguousStatement.class,
                    CppDeclarationTest.statements(input).getLast());
                final boolean type = prelude.startsWith("typedef");
                final var retained = type ? choice.declaration() : choice.expression();
                final var discarded = type ? choice.expression() : choice.declaration();
                final var diagnostic = new Diagnostic(discarded.fragment().orElseThrow(), Phase.SEMANTIC,
                    Severity.ERROR, "test.speculative", List.of());
                final var marked = Graph.builder().setRoot(input.root())
                    .addProperty(discarded, key, 1).addEdge(discarded, retained, Relation.REFERS_TO)
                    .addEdge(discarded, diagnostic, Relation.HAS_DIAGNOSTIC).create();
                final var output = CppAlternativeResolver.resolve(marked);
                assertSame(retained, CppDeclarationTest.statements(output).getLast());
                assertEquals(choice.fragment(), retained.fragment());
                assertFalse(output.nodes().contains(discarded));
                assertFalse(output.nodes().contains(diagnostic));
                assertTrue(output.parent(discarded).isEmpty());
                assertTrue(output.property(discarded, key).isEmpty());
                assertTrue(output.incoming(retained, Relation.REFERS_TO).isEmpty());
                assertTrue(output.parent(retained).isPresent());
                assertSame(choice, marked.parent(discarded).orElseThrow());
            }
        }
    }

    @Test
    void publicParserUsesOnlyPrecedingCommittedNamesInTheBlock() throws Exception {
        try (var parser = new Parser(Language.CPP03);
             var syntax = CppDeclarationTest.syntaxParser()) {
            final var type = new StringSource("void f() { typedef int T; T * x; x * y; }");
            assertInstanceOf(AmbiguousStatement.class, CppDeclarationTest.statements(syntax.parse(type)).get(1));
            final var full = parser.parse(type);
            final var restored = GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(full));
            for (final var graph : List.of(full, restored)) {
                final var statements = CppDeclarationTest.statements(graph);
                assertInstanceOf(Declaration.class, statements.get(1));
                final var product = assertInstanceOf(ExpressionStatement.class, statements.getLast());
                assertInstanceOf(Multiplication.class, product.expression().orElseThrow());
            }

            final var value = CppDeclarationTest.statements(parser.parse("void f() { int T; T * x; x * y; }"));
            assertInstanceOf(ExpressionStatement.class, value.get(1));
            assertInstanceOf(AmbiguousStatement.class, value.getLast());
            final var late = CppDeclarationTest.statements(parser.parse("void f() { T * x; typedef int T; }"));
            assertInstanceOf(AmbiguousStatement.class, late.getFirst());
        }
    }

    @Test
    void laterValidationCannotTurnAChosenDeclarationIntoAnExpression() throws Exception {
        try (var parser = new Parser(Language.CPP03); var workers = Executors.newSingleThreadExecutor()) {
            final var input = parser.parse("void f() { typedef int T; T * x = 1; }");
            final var declaration = assertInstanceOf(Declaration.class, CppDeclarationTest.statements(input).getLast());
            final var checked = GraphPassGroup.run(input, List.of((graph, writer) ->
                writer.addDiagnostic(declaration, new Diagnostic(declaration.fragment().orElseThrow(),
                    Phase.SEMANTIC, Severity.ERROR, "test.invalidPointerInitializer", List.of()))), workers);
            assertSame(declaration, CppDeclarationTest.statements(checked).getLast());
            assertEquals(1, checked.edges(declaration).size());
            assertSame(checked, CppAlternativeResolver.resolve(checked));
        }
    }
}
