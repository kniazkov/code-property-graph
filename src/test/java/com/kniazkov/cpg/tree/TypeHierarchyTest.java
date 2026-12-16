/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.graph.Graph;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;

class TypeHierarchyTest {
    private final TypeFactory registry = TypeFactory.instance();

    private record Family(String name, Set<AbstractType> parents) implements AbstractType { }
    private record Leaf(String name, Set<AbstractType> parents) implements Type {
        public Set<ChildDescriptor> children() { return Set.of(); }
        public Builder builder() { throw new UnsupportedOperationException(); }
    }

    @Test
    void registersDiamondsAndSharesAncestors() {
        var base = new Family("hierarchy.base", Set.of());
        var left = new Family("hierarchy.left", Set.of(base));
        var right = new Family("hierarchy.right", Set.of(base));
        var leaf = new Leaf("hierarchy.leaf", Set.of(left, right));
        registry.register(leaf);
        for (var type : List.of(base, left, right, leaf)) {
            assertSame(type, registry.resolve(type.name()).orElseThrow());
        }
        registry.register(new Leaf("hierarchy.other", Set.of(base)));
        assertSame(base, registry.resolve(base.name()).orElseThrow());
        assertTrue(registry.byName(base.name()).isEmpty());
    }

    @Test
    void rejectsWholeTransactionsOnConflictsAndCycles() {
        var conflict = new Family("call", Set.of());
        var parent = new Family("hierarchy.rejectedParent", Set.of(conflict));
        assertThrows(IllegalStateException.class,
            () -> registry.register(new Leaf("hierarchy.rejectedLeaf", Set.of(parent))));
        assertTrue(registry.resolve(parent.name()).isEmpty());
        assertTrue(registry.resolve("hierarchy.rejectedLeaf").isEmpty());
        assertSame(CallType.INSTANCE, registry.resolve("call").orElseThrow());
        var links = new LinkedHashSet<AbstractType>();
        var cycle = new Family("hierarchy.cycle", links);
        links.add(new Family("hierarchy.loop", Set.of(cycle)));
        assertThrows(IllegalStateException.class, () -> registry.register(cycle));
        assertTrue(registry.resolve("hierarchy.cycle").isEmpty());
        assertTrue(registry.resolve("hierarchy.loop").isEmpty());
    }

    @Test
    void concurrentAbstractAndConcreteRegistrationsAgreeOnTheWinner() throws Exception {
        String name = "hierarchy.contested";
        var concrete = new Leaf(name, Set.of());
        var family = new Family(name, Set.of());
        try (var pool = Executors.newFixedThreadPool(2)) {
            var results = pool.invokeAll(List.<Callable<Boolean>>of(
                () -> attempt(concrete), () -> attempt(family)));
            assertNotEquals(results.getFirst().get(), results.getLast().get());
            var winner = results.getFirst().get() ? concrete : family;
            assertSame(winner, registry.resolve(name).orElseThrow());
            assertEquals(winner == concrete, registry.byName(name).isPresent());
        }
    }

    private boolean attempt(AbstractType type) {
        try {
            registry.register(type);
            return true;
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains(type.name()));
            return false;
        }
    }

    @Test
    void builtInFamiliesCanFilterButOnlyConcreteTypesCanDeserialize() {
        var family = registry.resolve("call").orElseThrow();
        for (var type : List.of(NamedCall.TYPE, MemberCall.TYPE, ExpressionCall.TYPE)) {
            assertSame(type, registry.resolve(type.name()).orElseThrow());
            assertTrue(type.isSubtypeOf(family));
            assertTrue(type.isSubtypeOf(registry.resolve("expression").orElseThrow()));
            assertTrue(type.isSubtypeOf(registry.resolve("node").orElseThrow()));
        }
        assertFalse(IntegerLiteral.TYPE.isSubtypeOf(family));
        assertTrue(IntegerLiteral.TYPE.isSubtypeOf(ExpressionType.INSTANCE));
        var root = new NamedCall(null, "f", List.of());
        String json = GraphSerializer.serialize(Graph.builder().setRoot(root).create());
        assertSame(root.type(), GraphDeserializer.deserialize(json).orElseThrow().root().type());
        assertTrue(GraphDeserializer.deserialize(json.replace("\"namedCall\"", "\"call\"")).isEmpty());
    }
}
