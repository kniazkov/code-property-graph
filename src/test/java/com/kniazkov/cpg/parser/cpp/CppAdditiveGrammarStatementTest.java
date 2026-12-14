/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.DiagnosticLevel;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.Diagnostic.Phase;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Conditional;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Diagnostic.Severity;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Dereference;
import com.kniazkov.cpg.tree.ErrorExpression;
import com.kniazkov.cpg.tree.SyntaxError;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Multiplication;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.Subtraction;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

@com.kniazkov.cpg.coverage.Statement(corpus = "cpp/03", id = "5.7/1", title = "Additive Expression Grammar",
    missing = {"The computed runtime value of the control program is not evaluated."})
class CppAdditiveGrammarStatementTest {

    @Test
    void controlProgramKeepsDeclarationAndReturnInSeparateNodes() throws Exception {
        final var source = fixture("t_5_7_1_001.cpp");
        try (var parser = CppDeclarationTest.syntaxParser()) {
            for (final var graph : CppDeclarationTest.roundTrip(parser.parse(source))) {
                final var unit = assertInstanceOf(TranslationUnit.class, graph.root());
                final var function = assertInstanceOf(Function.class, unit.children(Identifiers.FUNCTION).getFirst());
                final var block = assertInstanceOf(Block.class, function.children(Identifiers.BODY).getFirst());
                assertEquals("main", function.name());
                assertEquals(2, block.statements().size());
                final var declaration = assertInstanceOf(Declaration.class, block.statements().getFirst());
                final var returning = assertInstanceOf(Return.class, block.statements().getLast());
                assertEquals(List.of(declaration, returning), block.children(Identifiers.STATEMENT));
                assertSame(block, graph.parent(declaration).orElseThrow());
                assertSame(block, graph.parent(returning).orElseThrow());
                final var value = declaration.declarators().getFirst();
                assertEquals("value", value.name());
                final var subtract = assertInstanceOf(Subtraction.class, value.initializer().orElseThrow());
                final var add = assertInstanceOf(Addition.class, subtract.left());
                final var multiply = assertInstanceOf(Multiplication.class, add.right());
                assertEquals(1, assertInstanceOf(IntegerLiteral.class, add.left()).value());
                assertEquals(2, assertInstanceOf(IntegerLiteral.class, multiply.left()).value());
                assertEquals(3, assertInstanceOf(IntegerLiteral.class, multiply.right()).value());
                assertEquals(4, assertInstanceOf(IntegerLiteral.class, subtract.right()).value());
                assertInstanceOf(Conditional.class, returning.expression().orElseThrow());
            }
        }
    }

    @Test
    void missingOperandAndSemanticallyInvalidOperandRemainDistinct() throws Exception {
        final var missing = fixture("t_5_7_1_002.fail.cpp");
        final var wrongType = fixture("t_5_7_1_003.fail.cpp");
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var recovered = parser.parse(missing);
            final var statements = CppDeclarationTest.statements(recovered);
            final var declaration = assertInstanceOf(Declaration.class, statements.getFirst());
            final var expression = declaration.declarators().getFirst().initializer().orElseThrow();
            final var error = assertInstanceOf(ErrorExpression.class, assertInstanceOf(Addition.class, expression).right());
            final int position = missing.text().indexOf(';');
            assertEquals(missing.fragment(position, position), error.fragment().orElseThrow());
            assertEquals("missingExpression", error.code());
            assertEquals(List.of("SEMICOLON"), error.parameters());
            assertInstanceOf(Return.class, statements.getLast());

            // Dereference of an integer has legal syntax. A later pass will reject its type.
            final var tree = parser.parse(wrongType);
            assertTrue(tree.treeNodes().stream().noneMatch(SyntaxError.class::isInstance));
            final var node = CppDeclarationTest.statements(tree).getFirst();
            final var declarator = assertInstanceOf(Declaration.class, node).declarators().getFirst();
            final var addition = assertInstanceOf(Addition.class, declarator.initializer().orElseThrow());
            final var dereference = assertInstanceOf(Dereference.class, addition.right());
            assertEquals(2, assertInstanceOf(IntegerLiteral.class, dereference.operand()).value());
        }
    }

    @Test
    void missingOperandIsPublishedExactlyOnceOnlyWhenDiagnosticsRun() throws Exception {
        final var source = fixture("t_5_7_1_002.fail.cpp");
        try (var full = new Parser(Language.CPP03);
             var syntaxOnly = CppDeclarationTest.syntaxParser();
             var diagnosticsOnly = new Parser(ParserConfiguration.builder(Language.CPP03)
                 .analysis(AnalysisResult.DIAGNOSTICS).build());
             var reportingOff = new Parser(ParserConfiguration.builder(Language.CPP03)
                 .diagnosticLevel(DiagnosticLevel.OFF).build())) {
            final var graph = full.parse(source);
            final var error = graph.treeNodes().stream().filter(ErrorExpression.class::isInstance)
                .map(ErrorExpression.class::cast).findFirst().orElseThrow();
            assertEquals(1, graph.edges(error).size());
            final var edge = graph.edges(error).iterator().next();
            assertEquals(Relation.HAS_DIAGNOSTIC, edge.relation());
            final var published = assertInstanceOf(Diagnostic.class, edge.node());
            assertEquals(List.of(published), DiagnosticCollector.collect(graph));
            assertEquals(Phase.SYNTAX, published.phase());
            assertEquals("missingExpression", published.code());
            assertEquals(List.of("SEMICOLON"), published.parameters());
            final int delimiter = source.text().indexOf(';');
            assertEquals(source.fragment(delimiter, delimiter), published.fragment().orElseThrow());

            final var selected = diagnosticsOnly.parse(source);
            assertTrue(selected.scope(selected.root()).isEmpty());
            final var selectedReport = DiagnosticCollector.collect(selected).getFirst();
            assertEquals(published.code(), selectedReport.code());
            assertEquals(published.parameters(), selectedReport.parameters());
            assertEquals(published.fragment(), selectedReport.fragment());
            for (final var syntax : List.of(syntaxOnly.parse(source), reportingOff.parse(source))) {
                assertEquals(GraphSerializer.serialize(Graph.builder().setRoot(syntax.root()).create()),
                    GraphSerializer.serialize(Graph.builder().setRoot(graph.root()).create()));
                assertEquals(1, syntax.treeNodes().stream().filter(ErrorExpression.class::isInstance).count());
                assertTrue(syntax.nodes().stream().noneMatch(Diagnostic.class::isInstance));
            }
        }
    }

    @Test
    void identicalPositionsInDifferentAnonymousUnitsDoNotCollapseEvenAfterJson() throws Exception {
        final var input = fixture("t_5_7_1_002.fail.cpp").text();
        try (var full = new Parser(Language.CPP03)) {
            final var graph = full.parseProject(List.of(new StringSource(input), new StringSource(input)));
            final var restored = GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph));
            for (final var variant : List.of(graph, restored)) {
                final var diagnostics = DiagnosticCollector.collect(variant);
                assertEquals(2, diagnostics.size());
                assertEquals(List.of("missingExpression", "missingExpression"),
                    diagnostics.stream().map(Diagnostic::code).toList());
            }
        }
    }

    @Test
    void fullAnalysisTypesTheControlProgramAndReportsOnlyTheInvalidDereference() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final var positive = parser.parse(fixture("t_5_7_1_001.cpp"));
            final var declaration = assertInstanceOf(Declaration.class, CppDeclarationTest.statements(positive)
                .getFirst()).declarators().getFirst();
            final var arithmetic = declaration.initializer().orElseThrow();
            final var intType = assertInstanceOf(ComputedType.class, typeTarget(positive, declaration));
            assertEquals(ComputedType.Kind.INT, intType.kind());
            assertSame(intType, typeTarget(positive, arithmetic));
            assertEquals(Optional.of(3), positive.property(arithmetic, Properties.CONSTANT_VALUE));
            final var conditional = assertInstanceOf(Conditional.class,
                assertInstanceOf(Return.class, CppDeclarationTest.statements(positive).getLast())
                    .expression().orElseThrow());
            assertEquals(ComputedType.Kind.BOOL,
                assertInstanceOf(ComputedType.class, typeTarget(positive, conditional.condition())).kind());

            final var missing = parser.parse(fixture("t_5_7_1_002.fail.cpp"));
            final var error = missing.treeNodes().stream().filter(ErrorExpression.class::isInstance)
                .findFirst().orElseThrow();
            assertTrue(missing.edges(error).stream().noneMatch(edge -> edge.relation() == Relation.HAS_TYPE));

            final var negative = parser.parse(fixture("t_5_7_1_003.fail.cpp"));
            final var dereference = negative.treeNodes().stream().filter(Dereference.class::isInstance)
                .findFirst().orElseThrow();
            final var reports = DiagnosticCollector.collect(negative);
            assertEquals(1, reports.size());
            final var report = reports.getFirst();
            assertEquals("type.invalidDereference", report.code());
            assertEquals(Phase.SEMANTIC, report.phase());
            assertEquals(Severity.ERROR, report.severity());
            assertEquals(dereference.fragment(), report.fragment());
            assertTrue(negative.edges(dereference).stream().anyMatch(edge ->
                edge.relation() == Relation.HAS_DIAGNOSTIC && edge.node() == report));
            assertTrue(negative.edges(dereference).stream().noneMatch(edge -> edge.relation() == Relation.HAS_TYPE));
        }
    }

    private static Node typeTarget(final Graph graph, final Node node) {
        final var edges = graph.edges(node).stream().filter(edge -> edge.relation() == Relation.HAS_TYPE).toList();
        assertEquals(1, edges.size());
        return edges.getFirst().node();
    }

    private static StringSource fixture(final String file) throws Exception {
        final var path = Path.of("specifications", "cpp", "03", "tests", "5.7-1", file);
        return new StringSource(file, Files.readString(path));
    }
}
