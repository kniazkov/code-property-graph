/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.Call;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.ComputedType.Kind;
import com.kniazkov.cpg.tree.ExpressionCall;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Identifier;
import com.kniazkov.cpg.tree.NameOrder;
import com.kniazkov.cpg.tree.MemberCall;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Parameter;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(10)
class ExactCallResolverTest {

    @Test
    void preparedCandidatesRequireOneKnownExactSignature() {
        final var integer = new ComputedType(Kind.INT);
        final var floating = new ComputedType(Kind.DOUBLE);
        final var intFunction = signature("int");
        final var doubleFunction = signature("double");
        final var unknown = signature("Unknown");
        final var sameSignature = signature("int");
        final var graph = Graph.builder().setRoot(new TranslationUnit(null,
                List.of(intFunction, doubleFunction, unknown, sameSignature)))
            .addEdge(intFunction.parameters().getFirst(), integer, Relation.HAS_TYPE)
            .addEdge(doubleFunction.parameters().getFirst(), floating, Relation.HAS_TYPE)
            .addEdge(sameSignature.parameters().getFirst(), integer, Relation.HAS_TYPE).create();

        assertEquals(Optional.of(intFunction),
            ExactCallResolver.exact(graph, List.of(doubleFunction, intFunction), List.of(integer)));
        assertTrue(ExactCallResolver.exact(graph, List.of(intFunction, doubleFunction),
            Arrays.asList((ComputedType) null)).isEmpty());
        assertTrue(ExactCallResolver.exact(graph, List.of(intFunction, unknown), List.of(integer)).isEmpty());
        assertTrue(ExactCallResolver.exact(graph, List.of(intFunction, sameSignature), List.of(integer)).isEmpty());
        assertTrue(ExactCallResolver.exact(graph, List.of(doubleFunction), List.of(integer)).isEmpty());
    }

    @Test
    void incompleteAliasSignatureIsNotAZeroArityCallableOrEliminatedCompetitor() {
        final var alias = Function.aliasDeclaration(null, new Identifier(null,"F"), "F",
            new Identifier(null,"f"), NameOrder.ABSENT, null, null);
        final var zero = new Function(null,"f","int",List.of(),false,null);
        final var graph = Graph.builder().setRoot(new TranslationUnit(null,List.of(alias,zero))).create();
        assertTrue(ExactCallResolver.exact(graph,List.of(alias),List.of()).isEmpty());
        assertTrue(ExactCallResolver.exact(graph,List.of(zero,alias),List.of()).isEmpty());
        assertTrue(ExactCallResolver.exact(graph,List.of(alias,zero),List.of()).isEmpty());
    }

    @Test
    void publicParserFeedsInnerReturnTypesToOuterCallsWithoutGuessing() {
        final String source = """
            int f(int);
            double f(double);
            int g(int);
            double only(double);
            int main() { only(1); f(missing(1)); (f)(1); return f(g(1)); }
            """;
        try (var selected = new Parser(ParserConfiguration.builder(Language.CPP03)
                .analysis(AnalysisResult.CALLS).build());
             var typesOnly = new Parser(ParserConfiguration.builder(Language.CPP03)
                 .analysis(AnalysisResult.HAS_TYPE).build())) {
            final var graph = selected.parse(source);
            final var unit = (TranslationUnit) graph.root();
            final var fInt = unit.functions().getFirst();
            final var g = unit.functions().get(2);
            final var outer = calls(graph, NamedCall.class).stream().filter(call -> call.name().equals("f")
                && call.arguments().getFirst() instanceof NamedCall inner && inner.name().equals("g"))
                .findFirst().orElseThrow();
            final var inner = (NamedCall) outer.arguments().getFirst();
            assertSame(g, target(graph, inner, Relation.CALLS).orElseThrow());
            assertSame(fInt, target(graph, outer, Relation.CALLS).orElseThrow());
            assertSame(target(graph, g, Relation.HAS_TYPE).orElseThrow(),
                target(graph, inner, Relation.HAS_TYPE).orElseThrow());
            assertSame(target(graph, fInt, Relation.HAS_TYPE).orElseThrow(),
                target(graph, outer, Relation.HAS_TYPE).orElseThrow());
            for (final var call : calls(graph, Call.class)) {
                if (call != inner && call != outer) {
                    assertTrue(target(graph, call, Relation.CALLS).isEmpty());
                    assertTrue(target(graph, call, Relation.HAS_TYPE).isEmpty());
                }
            }
            assertEquals(1, calls(graph, ExpressionCall.class).size());
            final var noCalls = typesOnly.parse(source);
            assertTrue(calls(noCalls, Call.class).stream()
                .allMatch(call -> target(noCalls, call, Relation.CALLS).isEmpty()));
        }
    }

    @Test
    void counterMemberCallsSurviveJsonAndMissingMethodDoesNotHideLaterGet() throws Exception {
        final String source;
        try (var input = ExactCallResolverTest.class.getResourceAsStream("/fixtures/cpp/03/Counter.cpp")) {
            source = new String(input.readAllBytes(), StandardCharsets.UTF_8)
                .replace("c.add(i);", "{ c.add(i); c.missing(i); }");
        }
        try (var parser = new Parser(Language.CPP03)) {
            final Graph graph = parser.parse(source);
            final Graph restored = GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph));
            for (final var current : List.of(graph, restored)) {
                final var unit = (TranslationUnit) current.root();
                final var methods = unit.classes().getFirst().members().stream()
                    .filter(Function.class::isInstance).map(Function.class::cast).toList();
                final var add = member(current, "add");
                final var get = member(current, "get");
                final var missing = member(current, "missing");
                assertSame(methods.getFirst(), target(current, add, Relation.CALLS).orElseThrow());
                assertSame(methods.getLast(), target(current, get, Relation.CALLS).orElseThrow());
                assertSame(target(current, methods.getLast(), Relation.HAS_TYPE).orElseThrow(),
                    target(current, get, Relation.HAS_TYPE).orElseThrow());
                assertEquals(Kind.INT, assertInstanceOf(ComputedType.class,
                    target(current, get, Relation.HAS_TYPE).orElseThrow()).kind());
                assertEquals(1, missing.arguments().size());
                // The CFG still sequences the unresolved call; resolution must not invent a target or type.
                assertTrue(target(current, missing, Relation.CALLS).isEmpty());
                assertTrue(target(current, missing, Relation.HAS_TYPE).isEmpty());
            }
        }
    }

    @Test
    void localNamesHideOuterCandidatesAndPrivateMethodsRemainUnavailable() {
        final String source = """
            int f(int);
            class C {
                int hidden(int);
            public:
                int invoke(int x) { return hidden(x); }
            };
            int main() { int f; C c; f(1); c.hidden(1); return c.invoke(1); }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            final var hidden = calls(graph, NamedCall.class).stream().filter(call -> call.name().equals("hidden"))
                .findFirst().orElseThrow();
            assertTrue(target(graph, hidden, Relation.CALLS).isPresent());
            final var shadowed = calls(graph, NamedCall.class).stream().filter(call -> call.name().equals("f"))
                .findFirst().orElseThrow();
            assertTrue(target(graph, shadowed, Relation.CALLS).isEmpty());
            assertTrue(target(graph, member(graph, "hidden"), Relation.CALLS).isEmpty());
            assertTrue(target(graph, member(graph, "invoke"), Relation.CALLS).isPresent());
        }
    }

    @Test
    void writtenConstReceiversAndCvOverloadsDoNotProduceGuessedBindings() {
        final String source = """
            class C {
            public:
                int mutate();
                int pick(int);
                int pick(int) const;
            };
            int main() { const C frozen; C c; frozen.mutate(); c.pick(1); return 0; }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            // This subset does not compute qualified receiver types or rank cv overloads.
            assertTrue(target(graph, member(graph, "mutate"), Relation.CALLS).isEmpty());
            assertTrue(target(graph, member(graph, "pick"), Relation.CALLS).isEmpty());
        }
    }

    private static Function signature(final String type) {
        return new Function(null, "f", "int", List.of(new Parameter(null, type, type, null)), false, null);
    }

    private static MemberCall member(final Graph graph, final String name) {
        return calls(graph, MemberCall.class).stream().filter(call -> call.name().equals(name))
            .findFirst().orElseThrow();
    }

    private static <T extends Call> List<T> calls(final Graph graph, final Class<T> kind) {
        return graph.treeNodes().stream().filter(kind::isInstance).map(kind::cast).toList();
    }

    private static Optional<Node> target(final Graph graph, final Node node, final Relation relation) {
        final var edges = graph.edges(node).stream().filter(edge -> edge.relation() == relation).toList();
        assertTrue(edges.size() <= 1);
        return edges.stream().map(edge -> edge.node()).findFirst();
    }
}
