/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis.dataflow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.Constructor;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.For;
import com.kniazkov.cpg.tree.MemberCall;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ReceiverCallFlowTest {

    private static final String COUNTER = """
        class Counter {
            int value;
        public:
            Counter() : value(0) {}
            void add(int n) { if (n > 0) value += n; }
            int get() const { return value; }
        };
        """;

    @Test
    void variadicDefaultConstructorCandidatesDoNotFabricateReceiverFieldOrigins() {
        final String source = """
            class C { int n; public: C():n(1){} C(...):n(2){} int get()const{return n;} };
            class D { int n; public: D(...):n(3){} int get()const{return n;} };
            typedef void V; typedef int I;
            class A { int n; public: A():n(5){} A(V):n(6){} int get()const{return n;} };
            class B { int n; public: B():n(7){} B(Unknown):n(8){} int get()const{return n;} };
            class E { int n; public: E():n(4){} E(I):n(9){} int get()const{return n;} };
            int run(){ C c; D d; A a; B b; E e; c.get(); d.get(); a.get(); b.get(); return e.get(); }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            final var unit = (TranslationUnit) graph.root();
            final var function = unit.functions().getFirst();
            final var effects = ReceiverCallFlow.analyze(graph, function);
            final var body = function.body().statements();
            final var c = (MemberCall) ((ExpressionStatement) body.get(5)).expression().orElseThrow();
            final var d = (MemberCall) ((ExpressionStatement) body.get(6)).expression().orElseThrow();
            final var a = (MemberCall) ((ExpressionStatement) body.get(7)).expression().orElseThrow();
            final var b = (MemberCall) ((ExpressionStatement) body.get(8)).expression().orElseThrow();
            final var e = (MemberCall) ((Return) body.getLast()).expression().orElseThrow();
            final var init = unit.classes().getLast().members().stream().filter(Constructor.class::isInstance)
                .map(Constructor.class::cast).findFirst().orElseThrow().initializers().getFirst();
            assertTrue(effects.get(c).returnSources().isEmpty());
            assertTrue(effects.get(d).returnSources().isEmpty());
            assertTrue(effects.get(a).returnSources().isEmpty());
            assertTrue(effects.get(b).returnSources().isEmpty());
            assertEquals(Set.of(init), effects.get(e).returnSources());
        }
    }

    @Test
    void conditionalAddKeepsPreviousSourcesAndNeverWritesToTheOtherReceiver() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            for (final String order : List.of("a, b", "b, a")) {
                final var ready = parser.parse(COUNTER + "int f(int i) { Counter " + order
                    + "; a.add(i); b.get(); return a.get(); }");
                final var restored = GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(ready));
                for (final var graph : List.of(ready, restored)) {
                    final var unit = (TranslationUnit) graph.root();
                    final var clazz = unit.classes().getFirst();
                    final var field = ((Declaration) clazz.members().getFirst()).declarators().getFirst();
                    final var init = clazz.members().stream().filter(Constructor.class::isInstance)
                        .map(Constructor.class::cast).findFirst().orElseThrow().initializers().getFirst();
                    final var f = unit.functions().getFirst();
                    final var stmts = f.body().statements();
                    final var objects = ((Declaration) stmts.getFirst()).declarators();
                    final var a = objects.stream().filter(x -> x.name().equals("a")).findFirst().orElseThrow();
                    final var b = objects.stream().filter(x -> x.name().equals("b")).findFirst().orElseThrow();
                    final var aSlot = new StorageLocation.Field(a, field);
                    final var bSlot = new StorageLocation.Field(b, field);
                    final var add = (MemberCall) ((ExpressionStatement) stmts.get(1)).expression().orElseThrow();
                    final var bGet = (MemberCall) ((ExpressionStatement) stmts.get(2)).expression().orElseThrow();
                    final var aGet = (MemberCall) ((Return) stmts.getLast()).expression().orElseThrow();
                    final var effects = ReceiverCallFlow.analyze(graph, f);
                    assertEquals(Set.of(init, f.parameters().getFirst()), effects.get(add).writeSources().get(aSlot));
                    assertEquals(Set.of(init, add), effects.get(add).fieldsAfter().get(aSlot));
                    assertFalse(effects.get(add).fieldsAfter().containsKey(bSlot));
                    assertEquals(Set.of(init), effects.get(bGet).returnSources());
                    assertEquals(Set.of(init, add), effects.get(aGet).returnSources());
                }
            }
        }
    }

    @Test
    void loopFeedsTheSameCallAndCounterBackWithoutMixingObjects() {
        final String body = """
            int f() {
                Counter a, b;
                for (int i = 0; i < 3; ++i) a.add(i);
                return a.get() + b.get();
            }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(COUNTER + body);
            final var unit = (TranslationUnit) graph.root();
            final var clazz = unit.classes().getFirst();
            final var field = ((Declaration) clazz.members().getFirst()).declarators().getFirst();
            final var init = clazz.members().stream().filter(Constructor.class::isInstance)
                .map(Constructor.class::cast).findFirst().orElseThrow().initializers().getFirst();
            final var f = unit.functions().getFirst();
            final var stmts = f.body().statements();
            final var a = ((Declaration) stmts.getFirst()).declarators().getFirst();
            final var loop = (For) stmts.get(1);
            final var counter = ((Declaration) loop.initializer().orElseThrow()).declarators().getFirst();
            final var step = loop.step().orElseThrow();
            final var add = (MemberCall) ((ExpressionStatement) loop.body()).expression().orElseThrow();
            final var sum = (Addition) ((Return) stmts.getLast()).expression().orElseThrow();
            final var effects = ReceiverCallFlow.analyze(graph, f);
            assertEquals(Set.of(init, counter, step, add),
                effects.get(add).writeSources().get(new StorageLocation.Field(a, field)));
            assertEquals(Set.of(init, add), effects.get((MemberCall) sum.left()).returnSources());
            assertEquals(Set.of(init), effects.get((MemberCall) sum.right()).returnSources());
        }
    }

    @Test
    void unconditionalWriteKillsPriorDefinitionForThatReceiver() {
        final String source = """
            class Box {
                int value;
            public:
                Box() : value(0) {}
                void set(int n) { value = n; }
                int get() const { return value; }
            };
            int f(int n) { Box a, b; a.set(n); return a.get() + b.get(); }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            final var unit = (TranslationUnit) graph.root();
            final var f = unit.functions().getFirst();
            final var stmts = f.body().statements();
            final var set = (MemberCall) ((ExpressionStatement) stmts.get(1)).expression().orElseThrow();
            final var sum = (Addition) ((Return) stmts.getLast()).expression().orElseThrow();
            final var effects = ReceiverCallFlow.analyze(graph, f);
            assertEquals(Set.of(set), effects.get((MemberCall) sum.left()).returnSources());
            assertFalse(effects.get((MemberCall) sum.right()).returnSources().contains(set));
            assertTrue(effects.get(set).writeSources().values().stream()
                .allMatch(origins -> origins.equals(Set.of(f.parameters().getFirst()))));
        }
    }
}
