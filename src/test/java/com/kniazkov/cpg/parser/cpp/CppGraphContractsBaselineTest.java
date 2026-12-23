/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.AdditionAssignment;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Constructor;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.ErrorExpression;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.For;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.If;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.MemberCall;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Position;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;

/** Read archived graphs from 7e734cf and compare public contracts, never serialized node IDs. */
class CppGraphContractsBaselineTest {
    private static final Path FIXTURES = Path.of("src/test/resources/fixtures/cpp/03");
    private static final Path CONTRACTS = FIXTURES.resolve("contracts");

    @Test
    void twiceBindsTwoDistinctUsesToOneParameterAndOneIntType() throws Exception {
        final String source = source("Twice");
        for (final var mode : Mode.values()) {
            for (final var graph : views("Twice", source, mode)) {
                final var unit = unit(graph);
                assertEquals(1, unit.functions().size());
                final var twice = unit.functions().getFirst();
                assertEquals("twice", twice.name());
                assertEquals("int", twice.returnTypeName());
                assertEquals(1, twice.parameters().size());
                final var parameter = twice.parameters().getFirst();
                assertEquals("x", parameter.name().orElseThrow());
                assertEquals("int", parameter.typeName());
                final var addition = assertInstanceOf(Addition.class, result(twice));
                final var left = assertInstanceOf(Variable.class, addition.left());
                final var right = assertInstanceOf(Variable.class, addition.right());
                assertEquals("x", left.name());
                assertEquals("x", right.name());
                assertNotSame(left, right);
                assertSame(addition, graph.parent(left).orElseThrow());
                assertSame(addition, graph.parent(right).orElseThrow());
                assertRange(parameter, "Twice.cpp", 1, 11, 10, 16, 15);
                assertRange(left, "Twice.cpp", 1, 27, 26, 28, 27);
                assertRange(right, "Twice.cpp", 1, 31, 30, 32, 31);
                assertRange(addition, "Twice.cpp", 1, 27, 26, 32, 31);
                assertEquals("x + x", text(source, addition));
                if (mode == Mode.SYNTAX) {
                    assertEquals(List.of(), targets(graph, left, Relation.REFERS_TO));
                    assertEquals(List.of(), targets(graph, right, Relation.REFERS_TO));
                    assertEquals(List.of(), targets(graph, addition, Relation.HAS_TYPE));
                } else {
                    assertSame(parameter, only(graph, left, Relation.REFERS_TO));
                    assertSame(parameter, only(graph, right, Relation.REFERS_TO));
                    final var type = intType(graph, addition);
                    assertSame(type, intType(graph, parameter));
                    assertSame(type, intType(graph, left));
                    assertSame(type, intType(graph, right));
                }
                checkMode(graph, mode);
            }
        }
    }

    @Test
    void counterKeepsNameCallControlAndDataContractsAcrossConfigurations() throws Exception {
        final String source = source("Counter");
        for (final var mode : Mode.values()) {
            for (final var graph : views("Counter", source, mode)) {
                final var unit = unit(graph);
                assertEquals(1, unit.classes().size());
                final var members = unit.classes().getFirst().members();
                final var field = assertInstanceOf(Declaration.class, members.getFirst()).declarators().getFirst();
                final var ctor = assertInstanceOf(Constructor.class, members.get(2));
                final var add = assertInstanceOf(Function.class, members.get(3));
                final var get = assertInstanceOf(Function.class, members.get(4));
                assertEquals("add", add.name());
                assertEquals("get", get.name());
                assertEquals("int", get.returnTypeName());
                final var branch = assertInstanceOf(If.class, add.body().statements().getFirst());
                final var assignment = assertInstanceOf(AdditionAssignment.class,
                    assertInstanceOf(ExpressionStatement.class, branch.thenBranch()).expression().orElseThrow());
                final var memberRead = result(get);
                final var main = unit.functions().getFirst();
                assertEquals("main", main.name());
                final var statements = main.body().statements();
                final var receiver = assertInstanceOf(Declaration.class, statements.getFirst()).declarators().getFirst();
                final var loop = assertInstanceOf(For.class, statements.get(1));
                final var counter = assertInstanceOf(Declaration.class, loop.initializer().orElseThrow()).declarators().getFirst();
                final var addCall = assertInstanceOf(MemberCall.class,
                    assertInstanceOf(ExpressionStatement.class, loop.body()).expression().orElseThrow());
                final var getCall = assertInstanceOf(MemberCall.class, result(main));
                assertEquals("value", field.name());
                assertEquals("c", receiver.name());
                assertEquals("i", counter.name());
                assertEquals("c.add(i)", text(source, addCall));
                assertEquals("c.get()", text(source, getCall));
                assertEquals("value += n", text(source, assignment));
                assertSame(loop, graph.parent(loop.body()).orElseThrow());
                if (mode != Mode.SYNTAX) {
                    assertSame(field, only(graph, ctor.initializers().getFirst().identifier(), Relation.REFERS_TO));
                    assertSame(field, only(graph, assignment.left(), Relation.REFERS_TO));
                    assertSame(field, only(graph, memberRead, Relation.REFERS_TO));
                    assertSame(add.parameters().getFirst(), only(graph, assignment.right(), Relation.REFERS_TO));
                    assertSame(counter, only(graph, addCall.arguments().getFirst(), Relation.REFERS_TO));
                    assertSame(receiver, only(graph, getCall.receiver(), Relation.REFERS_TO));
                    assertSame(add, only(graph, addCall, Relation.CALLS));
                    assertSame(get, only(graph, getCall, Relation.CALLS));
                    assertSame(intType(graph, field), intType(graph, getCall));
                }
                if (mode == Mode.FULL) {
                    final var yes = only(graph, branch.condition(), Relation.CFG_TRUE);
                    final var no = only(graph, branch.condition(), Relation.CFG_FALSE);
                    assertTrue(reaches(graph, yes, assignment, CppGraphContractsBaselineTest::cfg));
                    assertFalse(reaches(graph, no, assignment, CppGraphContractsBaselineTest::cfg));
                    assertTrue(reaches(graph, counter, getCall, Relation::isDataFlow));
                    final var formal = only(graph, addCall.arguments().getFirst(), Relation.DFG_ARGUMENT);
                    assertSame(add.parameters().getFirst(), only(graph, formal, Relation.FLOW_ORIGIN));
                    assertSame(addCall, only(graph, formal, Relation.FLOW_CALL));
                }
                checkMode(graph, mode);
            }
        }
    }

    @Test
    void macroKeepsPhysicalUseAndDefinitionOriginsEvenWithoutSemanticPasses() throws Exception {
        final String source = source("Macro");
        for (final var mode : Mode.values()) {
            for (final var graph : views("Macro", source, mode)) {
                final var literal = assertInstanceOf(IntegerLiteral.class, result(unit(graph).functions().getFirst()));
                assertEquals(16, literal.value());
                assertRange(literal, "Macro.cpp", 2, 22, 34, 23, 35);
                assertEquals("N", text(source, literal));
                final var expansion = only(graph, literal, Relation.HAS_MACRO_EXPANSION);
                assertEquals("N", graph.property(expansion, Properties.NAME).orElseThrow());
                assertEquals("N", text(source, expansion));
                final var definition = only(graph, expansion, Relation.HAS_MACRO_DEFINITION);
                assertEquals("#define N 16", text(source, definition));
                final var emitted = only(graph, expansion, Relation.HAS_MACRO_TOKEN);
                assertEquals("16", graph.property(emitted, Properties.NAME).orElseThrow());
                final var written = only(graph, emitted, Relation.MACRO_TOKEN_ORIGIN);
                assertEquals("16", text(source, written));
                assertRange(written, "Macro.cpp", 1, 11, 10, 13, 12);
                if (mode != Mode.SYNTAX) {
                    intType(graph, literal);
                }
                checkMode(graph, mode);
            }
        }
    }

    @Test
    void recoveryRetainsAZeroWidthErrorAndTheFollowingUsableResults() throws Exception {
        final String source = source("Recovery");
        for (final var mode : Mode.values()) {
            for (final var graph : views("Recovery", source, mode)) {
                final var functions = unit(graph).functions();
                assertEquals(List.of("broken", "tail"), functions.stream().map(Function::name).toList());
                final var broken = functions.getFirst();
                final var declaration = assertInstanceOf(Declaration.class, broken.body().statements().getFirst());
                final var variable = declaration.declarators().getFirst();
                final var addition = assertInstanceOf(Addition.class, variable.initializer().orElseThrow());
                final var error = assertInstanceOf(ErrorExpression.class, addition.right());
                assertEquals("missingExpression", error.code());
                assertEquals(List.of("SEMICOLON"), error.parameters());
                assertRange(error, "Recovery.cpp", 1, 37, 36, 37, 36);
                assertSame(addition, graph.parent(error).orElseThrow());
                final var returned = assertInstanceOf(Variable.class, result(broken));
                assertEquals("value", returned.name());
                assertEquals(7, assertInstanceOf(IntegerLiteral.class, result(functions.getLast())).value());
                if (mode != Mode.SYNTAX) {
                    assertSame(variable, only(graph, returned, Relation.REFERS_TO));
                    assertSame(broken.parameters().getFirst(), only(graph, addition.left(), Relation.REFERS_TO));
                }
                // The collector can reconstruct a syntax diagnostic from the committed error node,
                // even when the diagnostics analysis product was not requested or serialized.
                final var reports = DiagnosticCollector.collect(graph);
                assertEquals(1, reports.size());
                final var diagnostic = reports.getFirst();
                assertEquals("missingExpression", diagnostic.code());
                assertEquals(List.of("SEMICOLON"), diagnostic.parameters());
                assertEquals(Diagnostic.Phase.SYNTAX, diagnostic.phase());
                assertEquals(Diagnostic.Severity.ERROR, diagnostic.severity());
                assertRange(diagnostic, "Recovery.cpp", 1, 37, 36, 37, 36);
                if (mode == Mode.FULL) {
                    assertSame(diagnostic, only(graph, error, Relation.HAS_DIAGNOSTIC));
                } else {
                    assertEquals(List.of(), targets(graph, error, Relation.HAS_DIAGNOSTIC));
                    assertTrue(graph.nodes().stream().noneMatch(Diagnostic.class::isInstance));
                }
                checkMode(graph, mode);
            }
        }
    }

    private enum Mode {
        FULL, SELECTED, SYNTAX
    }

    private static List<Graph> views(final String name, final String source, final Mode mode) throws Exception {
        final var file = CONTRACTS.resolve("historical").resolve(name + "." + mode.name().toLowerCase(java.util.Locale.ROOT) + ".json");
        final var archived = GraphDeserializer.deserializeOrThrow(Files.readString(file));
        final var builder = ParserConfiguration.builder(Language.CPP03).maxWorkers(1);
        if (mode == Mode.SELECTED) {
            builder.analysis(AnalysisResult.CALLS, AnalysisResult.HAS_TYPE);
        } else if (mode == Mode.SYNTAX) {
            builder.syntaxOnly();
        }
        final var configuration = builder.build();
        final var available = EnumSet.allOf(AnalysisResult.class);
        assertEquals(switch (mode) {
            case FULL -> available;
            case SELECTED -> Set.of(AnalysisResult.CALLS, AnalysisResult.HAS_TYPE);
            case SYNTAX -> Set.of();
        }, configuration.analysisResults(available));
        final Graph fresh;
        try (var parser = new Parser(configuration)) {
            fresh = parser.parse(new StringSource(name + ".cpp", source));
        }
        final var restored = GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(fresh));
        // JSON retains source names and coordinates, not the original source text or the parser configuration.
        assertEquals(name + ".cpp", archived.root().fragment().orElseThrow().source().name());
        assertEquals("", archived.root().fragment().orElseThrow().source().text(archived.root().fragment().orElseThrow()));
        assertEquals("", restored.root().fragment().orElseThrow().source().text(restored.root().fragment().orElseThrow()));
        assertEquals(source, fresh.root().fragment().orElseThrow().source().text(fresh.root().fragment().orElseThrow()));
        return List.of(archived, fresh, restored);
    }

    private static void checkMode(final Graph graph, final Mode mode) {
        final var relations = graph.nodes().stream().flatMap(node -> graph.edges(node).stream())
            .map(edge -> edge.relation()).collect(java.util.stream.Collectors.toSet());
        if (mode == Mode.SYNTAX) {
            assertTrue(relations.stream().noneMatch(relation -> switch (relation) {
                case REFERS_TO, CALLS, HAS_TYPE, DECLARES, HAS_SCOPE, PARENT_SCOPE, HAS_DIAGNOSTIC,
                    HAS_CONVERSION, CONVERSION_SOURCE, TYPE_DECLARATION, TYPE_ELEMENT -> true;
                default -> flow(relation);
            }));
            assertTrue(graph.nodes().stream().noneMatch(ComputedType.class::isInstance));
        } else if (mode == Mode.SELECTED) {
            assertTrue(relations.contains(Relation.HAS_TYPE));
            assertTrue(relations.contains(Relation.HAS_SCOPE));
            assertTrue(relations.stream().noneMatch(CppGraphContractsBaselineTest::flow));
        } else {
            assertTrue(relations.contains(Relation.HAS_ENTRY));
            assertTrue(relations.contains(Relation.HAS_EXIT));
        }
    }

    private static boolean cfg(final Relation relation) {
        return relation == Relation.CFG_NEXT || relation == Relation.CFG_TRUE || relation == Relation.CFG_FALSE;
    }

    private static boolean flow(final Relation relation) {
        return relation == Relation.HAS_ENTRY || relation == Relation.HAS_EXIT || relation.name().startsWith("CFG_")
            || relation.name().startsWith("FLOW_") || relation.isDataFlow();
    }

    private static boolean reaches(final Graph graph, final Node start, final Node target, final Predicate<Relation> kind) {
        final var pending = new ArrayDeque<Node>();
        final var seen = new HashSet<Node>();
        pending.push(start);
        while (!pending.isEmpty()) {
            final var node = pending.pop();
            if (node == target) {
                return true;
            }
            if (seen.add(node)) {
                graph.edges(node).stream().filter(edge -> kind.test(edge.relation()))
                    .forEach(edge -> pending.push(edge.node()));
            }
        }
        return false;
    }

    private static ComputedType intType(final Graph graph, final Node node) {
        final var type = assertInstanceOf(ComputedType.class, only(graph, node, Relation.HAS_TYPE));
        assertEquals(ComputedType.Kind.INT, type.kind());
        assertTrue(type.fragment().isEmpty());
        return type;
    }

    private static TranslationUnit unit(final Graph graph) {
        return assertInstanceOf(TranslationUnit.class, graph.root());
    }

    private static com.kniazkov.cpg.tree.Expression result(final Function function) {
        return assertInstanceOf(Return.class, function.body().statements().getLast()).expression().orElseThrow();
    }

    private static String source(final String name) throws Exception {
        return Files.readString((name.equals("Counter") ? FIXTURES : CONTRACTS).resolve(name + ".cpp"));
    }

    private static List<Node> targets(final Graph graph, final Node node, final Relation relation) {
        return graph.edges(node).stream().filter(edge -> edge.relation() == relation).map(edge -> edge.node()).toList();
    }

    private static Node only(final Graph graph, final Node node, final Relation relation) {
        final var items = targets(graph, node, relation);
        assertEquals(1, items.size(), () -> node.type().name() + ": " + relation);
        return items.getFirst();
    }

    private static String text(final String source, final Node node) {
        final var range = node.fragment().orElseThrow();
        return source.substring(range.begin().offset(), range.end().offset());
    }

    private static void assertRange(final Node node, final String name, final int line, final int beginColumn, final int beginOffset,
                                    final int endColumn, final int endOffset) {
        final var range = node.fragment().orElseThrow();
        assertEquals(name, range.source().name());
        assertEquals(new Position(line, beginColumn, beginOffset), range.begin());
        assertEquals(new Position(line, endColumn, endOffset), range.end());
    }
}
