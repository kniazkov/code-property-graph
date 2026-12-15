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
import com.kniazkov.cpg.analysis.dataflow.DataFlowPass;
import com.kniazkov.cpg.coverage.Statement;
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
import com.kniazkov.cpg.tree.EqualTo;
import com.kniazkov.cpg.tree.Expression;
import com.kniazkov.cpg.tree.Grouping;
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
import com.kniazkov.cpg.tree.Variable;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "5.7/1", title = "Additive Expression Grammar")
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

            assertInstanceOf(Return.class, CppDeclarationTest.statements(graph).getLast());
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
            final var restored = GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(positive));
            for (final var graph : List.of(positive, restored)) {
                final var statements = CppDeclarationTest.statements(graph);
                final var declaration = assertInstanceOf(Declaration.class, statements.getFirst())
                    .declarators().getFirst();
                final var arithmetic = assertInstanceOf(Subtraction.class, declaration.initializer().orElseThrow());
                assertInstanceOf(Multiplication.class, assertInstanceOf(Addition.class, arithmetic.left()).right());
                final var intType = assertInstanceOf(ComputedType.class, typeTarget(graph, declaration));
                assertEquals(ComputedType.Kind.INT, intType.kind());
                assertSame(intType, typeTarget(graph, arithmetic));
                assertEquals(Optional.of(3), graph.property(arithmetic, Properties.CONSTANT_VALUE));
                final var conditional = assertInstanceOf(Conditional.class,
                    assertInstanceOf(Return.class, statements.getLast()).expression().orElseThrow());
                final var comparison = assertInstanceOf(EqualTo.class, conditional.condition());
                final var use = assertInstanceOf(Variable.class, comparison.left());
                assertEquals("value", use.name());
                assertEquals(3, assertInstanceOf(IntegerLiteral.class, comparison.right()).value());
                assertEquals(0, assertInstanceOf(IntegerLiteral.class, conditional.whenTrue()).value());
                assertEquals(1, assertInstanceOf(IntegerLiteral.class, conditional.whenFalse()).value());
                assertEquals(ComputedType.Kind.BOOL, ((ComputedType) typeTarget(graph, comparison)).kind());
                assertSame(intType, typeTarget(graph, use));
                assertTrue(graph.edges(use).stream().anyMatch(edge ->
                    edge.relation() == Relation.REFERS_TO && edge.node() == declaration));
                assertTrue(DataFlowPass.sources(graph, use).contains(declaration));
                assertTrue(backwardReaches(graph, use, arithmetic));
            }

            final var missing = parser.parse(fixture("t_5_7_1_002.fail.cpp"));
            final var error = missing.treeNodes().stream().filter(ErrorExpression.class::isInstance)
                .findFirst().orElseThrow();
            assertTrue(missing.edges(error).stream().noneMatch(edge -> edge.relation() == Relation.HAS_TYPE));

            final var negative = parser.parse(fixture("t_5_7_1_003.fail.cpp"));
            final var dereference = negative.treeNodes().stream().filter(Dereference.class::isInstance)
                .findFirst().orElseThrow();
            assertTrue(negative.treeNodes().stream().noneMatch(ErrorExpression.class::isInstance));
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

    @Test
    void multiplicativeExpressionAloneIsAnAdditiveExpression() {
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse("int f() { return 2 * 3; }");
            final var product = assertInstanceOf(Multiplication.class, returned(graph));
            assertEquals(Optional.of(6), graph.property(product, Properties.CONSTANT_VALUE));
        }
    }

    @Test
    void additionAcceptsAnAdditiveLeftAndMultiplicativeRightOperand() {
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse("int f() { return 1 + 2 + 3 * 4; }");
            final var root = assertInstanceOf(Addition.class, returned(graph));
            assertInstanceOf(Addition.class, root.left());
            assertInstanceOf(Multiplication.class, root.right());
            assertEquals(Optional.of(15), graph.property(root, Properties.CONSTANT_VALUE));
        }
    }

    @Test
    void subtractionAcceptsAnAdditiveLeftAndMultiplicativeRightOperand() {
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse("int f() { return 9 + 1 - 2 * 3; }");
            final var root = assertInstanceOf(Subtraction.class, returned(graph));
            assertInstanceOf(Addition.class, root.left());
            assertInstanceOf(Multiplication.class, root.right());
            assertEquals(Optional.of(4), graph.property(root, Properties.CONSTANT_VALUE));
        }
    }

    @Test
    void additiveOperatorsAssociateLeftUnlessGroupingOverridesThem() {
        try (var parser = new Parser(Language.CPP03)) {
            final var plain = parser.parse("int f() { return 8 - 3 - 1; }");
            final var grouped = parser.parse("int f() { return 8 - (3 - 1); }");
            final var left = assertInstanceOf(Subtraction.class, returned(plain));
            final var right = assertInstanceOf(Subtraction.class, returned(grouped));
            assertInstanceOf(Subtraction.class, left.left());
            assertInstanceOf(Subtraction.class, assertInstanceOf(Grouping.class, right.right()).expression());
            assertEquals(Optional.of(4), plain.property(left, Properties.CONSTANT_VALUE));
            assertEquals(Optional.of(6), grouped.property(right, Properties.CONSTANT_VALUE));
        }
    }

    @Test
    void pointerDereferenceDoesNotTriggerTheIntegerOperandDiagnostic() {
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse("int f() { int *p; return 1 + *p; }");
            final var sum = assertInstanceOf(Addition.class, returned(graph));
            final var dereference = assertInstanceOf(Dereference.class, sum.right());
            assertEquals(ComputedType.Kind.INT, ((ComputedType) typeTarget(graph, dereference)).kind());
            assertSame(typeTarget(graph, sum), typeTarget(graph, dereference));
            assertTrue(DiagnosticCollector.collect(graph).stream()
                .noneMatch(report -> report.code().equals("type.invalidDereference")));
        }
    }

    private static Expression returned(final Graph graph) {
        return assertInstanceOf(Return.class, CppDeclarationTest.statements(graph).getLast())
            .expression().orElseThrow();
    }

    private static boolean backwardReaches(final Graph graph, final Node consumer, final Node expected) {
        final var pending = new ArrayDeque<Node>();
        final var visited = new HashSet<Node>();
        pending.push(consumer);
        // Only DFG predecessors count; REFERS_TO alone is not evidence of a value dependency.
        while (!pending.isEmpty()) {
            final var current = pending.pop();
            if (current == expected) {
                return true;
            }
            if (visited.add(current)) {
                pending.addAll(DataFlowPass.sources(graph, current));
            }
        }
        return false;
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
