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
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.tree.AdditionAssignment;
import com.kniazkov.cpg.tree.Constructor;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.For;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.GreaterThan;
import com.kniazkov.cpg.tree.If;
import com.kniazkov.cpg.tree.LessThanOrEqual;
import com.kniazkov.cpg.tree.MemberCall;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.PreIncrement;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(10)
class CppCounterIntegrationTest {

    @Test
    void referenceProgramConnectsSourceNamesCallsControlAndReturnedValue() throws Exception {
        final var source = new StringSource("Counter.cpp", fixture());
        for (final var graph : parseAndRestore(source)) {
            final var unit = unit(graph);
            final var members = unit.classes().getFirst().members();
            final var fieldDecl = assertInstanceOf(Declaration.class, members.getFirst());
            final var field = fieldDecl.declarators().getFirst();
            final var ctor = assertInstanceOf(Constructor.class, members.get(2));
            final var add = assertInstanceOf(Function.class, members.get(3));
            final var get = assertInstanceOf(Function.class, members.get(4));
            final var branch = assertInstanceOf(If.class, add.body().statements().getFirst());
            final var predicate = assertInstanceOf(GreaterThan.class, branch.condition());
            final var assignment = assertInstanceOf(AdditionAssignment.class,
                assertInstanceOf(ExpressionStatement.class, branch.thenBranch()).expression().orElseThrow());
            final var memberRead = assertInstanceOf(Return.class, get.body().statements().getFirst())
                .expression().orElseThrow();
            final var parameter = add.parameters().getFirst();

            final var main = unit.functions().getFirst();
            final var statements = main.body().statements();
            final var receiver = assertInstanceOf(Declaration.class, statements.getFirst()).declarators().getFirst();
            final var loop = assertInstanceOf(For.class, statements.get(1));
            final var counter = assertInstanceOf(Declaration.class, loop.initializer().orElseThrow())
                .declarators().getFirst();
            final var condition = assertInstanceOf(LessThanOrEqual.class, loop.condition().orElseThrow());
            final var step = assertInstanceOf(PreIncrement.class, loop.step().orElseThrow());
            final var addCall = expressionCall(loop.body());
            final var returned = assertInstanceOf(Return.class, statements.getLast());
            final var getCall = assertInstanceOf(MemberCall.class, returned.expression().orElseThrow());
            final var argument = addCall.arguments().getFirst();

            CppConstructorTest.assertRange(source, fieldDecl, "int value;");
            CppConstructorTest.assertRange(source, ctor, "Counter() : value(0) {}");
            CppConstructorTest.assertRange(source, add, """
                void add(int n) {
                        if (n > 0)
                            value += n;
                    }""");
            CppConstructorTest.assertRange(source, get, "int get() const { return value; }");
            CppConstructorTest.assertRange(source, branch, "if (n > 0)\n            value += n;");
            CppConstructorTest.assertRange(source, loop, "for (int i = -1; i <= 3; ++i)\n        c.add(i);");
            CppConstructorTest.assertRange(source, addCall, "c.add(i)");
            CppConstructorTest.assertRange(source, getCall, "c.get()");
            CppConstructorTest.assertRangeAt(source, argument, source.text().indexOf("c.add(i)") + "c.add(".length(), "i");

            assertSame(field, only(graph, ctor.initializers().getFirst().identifier(), Relation.REFERS_TO));
            assertSame(field, only(graph, assignment.left(), Relation.REFERS_TO));
            assertSame(field, only(graph, memberRead, Relation.REFERS_TO));
            assertSame(parameter, only(graph, predicate.left(), Relation.REFERS_TO));
            assertSame(parameter, only(graph, assignment.right(), Relation.REFERS_TO));
            assertSame(counter, only(graph, condition.left(), Relation.REFERS_TO));
            assertSame(counter, only(graph, step.operand(), Relation.REFERS_TO));
            assertSame(counter, only(graph, argument, Relation.REFERS_TO));
            assertSame(add, only(graph, addCall, Relation.CALLS));
            assertSame(get, only(graph, getCall, Relation.CALLS));
            assertEquals(2, graph.nodes().stream().flatMap(node -> graph.edges(node).stream())
                .filter(edge -> edge.relation() == Relation.CALLS).count());

            final var yes = only(graph, predicate, Relation.CFG_TRUE);
            final var no = only(graph, predicate, Relation.CFG_FALSE);
            assertTrue(reaches(graph, yes, assignment, CppCounterIntegrationTest::cfg));
            assertFalse(reaches(graph, no, assignment, CppCounterIntegrationTest::cfg));
            assertSame(only(graph, add, Relation.HAS_EXIT), no);
            final var iteration = only(graph, condition, Relation.CFG_TRUE);
            assertTrue(reaches(graph, iteration, addCall, CppCounterIntegrationTest::cfg));
            assertTrue(reaches(graph, addCall, step, CppCounterIntegrationTest::cfg));
            final var repeatedTest = only(graph, step, Relation.CFG_NEXT);
            assertSame(repeatedTest, only(graph, counter, Relation.CFG_NEXT));
            assertSame(condition, only(graph, repeatedTest, Relation.CFG_NEXT));
            assertSame(getCall.receiver(), only(graph, condition, Relation.CFG_FALSE));
            assertSame(returned, only(graph, getCall, Relation.CFG_NEXT));

            // Context links identify the detached occurrences; only DFG edges carry the value between them.
            final var formal = only(graph, argument, Relation.DFG_ARGUMENT);
            assertSame(parameter, only(graph, formal, Relation.FLOW_ORIGIN));
            assertSame(addCall, only(graph, formal, Relation.FLOW_CALL));
            final var update = graph.incoming(getCall, Relation.DFG_RETURN).stream()
                .filter(node -> targets(graph, node, Relation.FLOW_CALL).equals(List.of(addCall)))
                .findFirst().orElseThrow();
            assertSame(field, only(graph, update, Relation.FLOW_ORIGIN));
            assertSame(receiver, only(graph, update, Relation.FLOW_RECEIVER));
            assertTrue(graph.incoming(argument, Relation.DFG_READ).contains(counter));
            assertTrue(graph.incoming(update, Relation.DFG_WRITE).contains(formal));
            assertTrue(reaches(graph, counter, getCall, Relation::isDataFlow));
        }
    }

    @Test
    void anUnresolvedMemberCallRetainsSyntaxAndDoesNotHideTheNextCall() throws Exception {
        final var source = new StringSource("Missing.cpp", fixture().replace("c.add(i)", "c.missing(i)"));
        for (final var graph : parseAndRestore(source)) {
            final var unit = unit(graph);
            final var statements = unit.functions().getFirst().body().statements();
            final var loop = assertInstanceOf(For.class, statements.get(1));
            final var counter = assertInstanceOf(Declaration.class, loop.initializer().orElseThrow())
                .declarators().getFirst();
            final var missing = expressionCall(loop.body());
            final var get = assertInstanceOf(MemberCall.class,
                assertInstanceOf(Return.class, statements.getLast()).expression().orElseThrow());

            assertEquals("missing", missing.name());
            assertEquals(1, missing.arguments().size());
            assertSame(counter, only(graph, missing.arguments().getFirst(), Relation.REFERS_TO));
            CppConstructorTest.assertRange(source, missing, "c.missing(i)");
            assertEquals(List.of(), targets(graph, missing, Relation.CALLS));
            // No synthetic declaration (including detached nodes) stands in for the missing method.
            assertEquals(Set.copyOf(graph.treeNodes().stream().filter(Function.class::isInstance).toList()),
                Set.copyOf(graph.nodes().stream().filter(Function.class::isInstance).toList()));
            assertFalse(graph.nodes().stream().filter(Function.class::isInstance).map(Function.class::cast)
                .anyMatch(function -> function.name().equals("missing")));
            assertSame(unit.classes().getFirst().members().getLast(), only(graph, get, Relation.CALLS));
        }
    }

    @Test
    void loopArgumentAndDefaultInitializationStayWithTheirOwnReceivers() throws Exception {
        final var source = new StringSource("Receivers.cpp", fixture().replace("Counter c;", "Counter a, b;")
            .replace("c.add(i);", "a.add(i);").replace("return c.get();", "b.get();\n    return a.get();"));
        for (final var graph : parseAndRestore(source)) {
            final var unit = unit(graph);
            final var statements = unit.functions().getFirst().body().statements();
            final var b = assertInstanceOf(Declaration.class, statements.getFirst()).declarators().getLast();
            final var loop = assertInstanceOf(For.class, statements.get(1));
            final var counter = assertInstanceOf(Declaration.class, loop.initializer().orElseThrow())
                .declarators().getFirst();
            final var add = expressionCall(loop.body());
            final var bGet = expressionCall(statements.get(2));
            final var aGet = assertInstanceOf(MemberCall.class,
                assertInstanceOf(Return.class, statements.getLast()).expression().orElseThrow());
            final var members = unit.classes().getFirst().members();
            final var initializer = assertInstanceOf(Constructor.class, members.get(2)).initializers().getFirst();

            assertSame(members.getLast(), only(graph, aGet, Relation.CALLS));
            assertSame(members.getLast(), only(graph, bGet, Relation.CALLS));
            final var bInit = graph.incoming(b, Relation.FLOW_RECEIVER).stream()
                .filter(node -> targets(graph, node, Relation.FLOW_ORIGIN).equals(List.of(initializer)))
                .findFirst().orElseThrow();
            assertTrue(reaches(graph, counter, aGet, Relation::isDataFlow));
            assertFalse(reaches(graph, counter, bGet, Relation::isDataFlow));
            assertTrue(reaches(graph, add.arguments().getFirst(), aGet, Relation::isDataFlow));
            assertFalse(reaches(graph, add.arguments().getFirst(), bGet, Relation::isDataFlow));
            assertTrue(reaches(graph, bInit, bGet, Relation::isDataFlow));
            assertFalse(reaches(graph, bInit, aGet, Relation::isDataFlow));
        }
    }

    private static String fixture() throws Exception {
        try (var stream = CppCounterIntegrationTest.class.getResourceAsStream("/fixtures/cpp/03/Counter.cpp")) {
            if (stream == null) {
                throw new IllegalStateException("Missing shared Counter.cpp fixture");
            }
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static List<Graph> parseAndRestore(final StringSource source) throws Exception {
        final Graph graph;
        try (var parser = new Parser(Language.CPP03)) {
            graph = parser.parse(source);
        }
        // Both views are checked after closing the parser and its workers.
        return List.of(graph, GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph)));
    }

    private static TranslationUnit unit(final Graph graph) {
        return assertInstanceOf(TranslationUnit.class, graph.root());
    }

    private static MemberCall expressionCall(final Node statement) {
        return assertInstanceOf(MemberCall.class,
            assertInstanceOf(ExpressionStatement.class, statement).expression().orElseThrow());
    }

    private static List<Node> targets(final Graph graph, final Node source, final Relation relation) {
        return graph.edges(source).stream().filter(edge -> edge.relation() == relation).map(edge -> edge.node()).toList();
    }

    private static Node only(final Graph graph, final Node source, final Relation relation) {
        final var targets = targets(graph, source, relation);
        assertEquals(1, targets.size(), () -> source.type() + ": " + relation);
        return targets.getFirst();
    }

    private static boolean cfg(final Relation relation) {
        return relation == Relation.CFG_NEXT || relation == Relation.CFG_TRUE || relation == Relation.CFG_FALSE;
    }

    private static boolean reaches(final Graph graph, final Node start, final Node end, final Predicate<Relation> kind) {
        final var pending = new ArrayDeque<Node>();
        final var seen = new HashSet<Node>();
        pending.push(start);
        while (!pending.isEmpty()) {
            final var current = pending.pop();
            if (current == end) {
                return true;
            }
            if (seen.add(current)) {
                graph.edges(current).stream().filter(edge -> kind.test(edge.relation()))
                    .forEach(edge -> pending.push(edge.node()));
            }
        }
        return false;
    }
}
