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

import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.tree.AdditionAssignment;
import com.kniazkov.cpg.tree.Constructor;
import com.kniazkov.cpg.tree.DataFlowOccurrence;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.MemberCall;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.UnorderedEvaluation;
import com.kniazkov.cpg.tree.Variable;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "5.17/7", title = "Compound Assignment", missing = {
    "T1: Runtime arithmetic result of 8; the graph checks dependencies and evaluation sites, not execution.",
    "T2: Pointer +=/-=, including complete and cv-qualified pointee requirements.",
    "Other compound operators and arithmetic type constraints, including invalid operand types.",
    "Single evaluation of more complex left operands with side effects, such as indexed lvalues."
})
class CppCompoundAssignmentStatementTest {

    @Test
    void localUpdateReadsBothInputsAndIsTheOnlyDefinitionAtTheLaterRead() {
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse("int f() { int a = 5; a += 3; return a; }");
            final var function = assertInstanceOf(TranslationUnit.class, graph.root()).functions().getFirst();
            final var statements = function.body().statements();
            final var a = assertInstanceOf(Declaration.class, statements.getFirst()).declarators().getFirst();
            final var update = assignment(statements.get(1));
            final var returned = assertInstanceOf(Return.class, statements.getLast()).expression().orElseThrow();

            assertSingleOperandEvaluation(graph, update);
            assertEquals(Set.of(a.initializer().orElseThrow()), graph.incoming(a, Relation.DFG_INITIALIZES));
            assertEquals(Set.of(a), graph.incoming(update.left(), Relation.DFG_READ));
            assertEquals(Set.of(update.left(), update.right()), graph.incoming(update, Relation.DFG_WRITE));
            assertEquals(Set.of(update), graph.incoming(returned, Relation.DFG_READ));
        }
    }

    @Test
    void methodUpdateCarriesPriorReceiverStateAndArgumentIntoTheNewFieldVersion() {
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse("""
                class Counter {
                    int value;
                public:
                    Counter() : value(0) {}
                    void add(int n) { value += n; }
                    int get() const { return value; }
                };
                int f(int delta) { Counter c; c.add(delta); return c.get(); }
                """);
            final var unit = assertInstanceOf(TranslationUnit.class, graph.root());
            final var members = unit.classes().getFirst().members();
            final var field = assertInstanceOf(Declaration.class, members.getFirst()).declarators().getFirst();
            final var ctor = assertInstanceOf(Constructor.class, members.get(2));
            final var method = assertInstanceOf(Function.class, members.get(3));
            final var update = assignment(method.body().statements().getFirst());
            assertSingleOperandEvaluation(graph, update);
            assertEquals(List.of(field), targets(graph, update.left(), Relation.REFERS_TO));
            assertEquals(Set.of(method.parameters().getFirst()), graph.incoming(update.right(), Relation.DFG_READ));
            assertEquals(Set.of(update.left(), update.right()), graph.incoming(update, Relation.DFG_WRITE));

            // The old field value is receiver-specific, so its concrete provenance is visible at the call site.
            final var statements = unit.functions().getFirst().body().statements();
            final var receiver = assertInstanceOf(Declaration.class, statements.getFirst()).declarators().getFirst();
            final var add = assertInstanceOf(MemberCall.class,
                assertInstanceOf(ExpressionStatement.class, statements.get(1)).expression().orElseThrow());
            final var get = assertInstanceOf(MemberCall.class,
                assertInstanceOf(Return.class, statements.getLast()).expression().orElseThrow());
            final var reaching = graph.incoming(get, Relation.DFG_RETURN);
            assertEquals(1, reaching.size());
            final var newValue = assertInstanceOf(DataFlowOccurrence.class, reaching.iterator().next());
            assertEquals(List.of(field), targets(graph, newValue, Relation.FLOW_ORIGIN));
            assertEquals(List.of(add), targets(graph, newValue, Relation.FLOW_CALL));
            assertEquals(List.of(receiver), targets(graph, newValue, Relation.FLOW_RECEIVER));
            final var inputs = graph.incoming(newValue, Relation.DFG_WRITE);
            final var initialization = occurrenceFrom(graph, inputs, ctor.initializers().getFirst());
            assertEquals(List.of(receiver), targets(graph, initialization, Relation.FLOW_RECEIVER));
            final var formal = occurrenceFrom(graph, inputs, method.parameters().getFirst());
            assertEquals(Set.of(add.arguments().getFirst()), graph.incoming(formal, Relation.DFG_ARGUMENT));
        }
    }

    private static AdditionAssignment assignment(final Node statement) {
        return assertInstanceOf(AdditionAssignment.class,
            assertInstanceOf(ExpressionStatement.class, statement).expression().orElseThrow());
    }

    private static void assertSingleOperandEvaluation(final Graph graph, final AdditionAssignment assignment) {
        final var left = assertInstanceOf(Variable.class, assignment.left());
        assertEquals(List.of(left), assignment.children(Identifiers.LEFT));
        assertEquals(List.of(assignment.right()), assignment.children(Identifiers.RIGHT));
        assertSame(assignment, graph.parent(left).orElseThrow());

        // The modeled operands each have one evaluation in the group. Their relative order is not specified.
        final var predecessors = graph.incoming(assignment, Relation.CFG_NEXT);
        assertEquals(1, predecessors.size());
        final var group = assertInstanceOf(UnorderedEvaluation.class, predecessors.iterator().next());
        final var operands = targets(graph, group, Relation.CFG_EVALUATES);
        assertEquals(2, operands.size());
        assertEquals(Set.of(left, assignment.right()), Set.copyOf(operands));
        assertEquals(Set.of(group), graph.incoming(left, Relation.CFG_EVALUATES));
        assertTrue(graph.incoming(left, Relation.CFG_NEXT).isEmpty());
    }

    private static Node occurrenceFrom(final Graph graph, final Set<Node> nodes, final Node origin) {
        final var matches = nodes.stream().filter(node ->
            targets(graph, node, Relation.FLOW_ORIGIN).equals(List.of(origin))).toList();
        assertEquals(1, matches.size());
        return assertInstanceOf(DataFlowOccurrence.class, matches.getFirst());
    }

    private static List<Node> targets(final Graph graph, final Node source, final Relation relation) {
        return graph.edges(source).stream().filter(edge -> edge.relation() == relation).map(edge -> edge.node()).toList();
    }
}
