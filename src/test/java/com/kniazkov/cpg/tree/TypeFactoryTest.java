/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.graph.Graph;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

class TypeFactoryTest {

    private static final Type CPP = new SampleType("cpp.sample", CppSample::new);
    private static final Type JAVA = new SampleType("java.sample", JavaSample::new);
    private final TypeFactory factory = TypeFactory.instance();

    @Test
    void keepsFirstInstanceEvenIfTheDuplicateIsEqual() {
        final Type first = new SampleType("test.identity");
        final Type duplicate = new SampleType(first.name());
        assertEquals(first, duplicate);
        factory.register(first);
        assertSame(first, factory.byName(first.name()).orElseThrow());

        factory.register(first);
        final var error = assertThrows(IllegalStateException.class,
            () -> factory.register(duplicate));
        assertTrue(error.getMessage().contains(first.name()));
        assertSame(first, factory.byName(first.name()).orElseThrow());
    }

    @Test
    void qualifiedTypesStayDistinctAndRoundTripWithCommonTypes() {
        registerPair(CPP, JAVA);
        registerPair(new SampleType("java.reverse"), new SampleType("cpp.reverse"));
        assertTrue(factory.byName("sample").isEmpty());
        assertSame(Addition.TYPE, factory.byName("addition").orElseThrow());
        assertSame(IntegerLiteral.TYPE, factory.byName("integer").orElseThrow());

        final var nested = new Addition(Optional.empty(), new JavaSample(Optional.empty()),
            new IntegerLiteral(Optional.empty(), 42));
        final var root = new Addition(Optional.empty(), new CppSample(Optional.empty()), nested);
        final var json = GraphSerializer.serialize(Graph.builder().setRoot(root).create());
        assertTrue(json.contains("\"cpp.sample\""));
        assertTrue(json.contains("\"java.sample\""));
        final var restored = assertInstanceOf(Addition.class,
            GraphDeserializer.deserialize(json).orElseThrow().root());
        assertSame(CPP, assertInstanceOf(CppSample.class, restored.left()).type());
        final var restoredNested = assertInstanceOf(Addition.class, restored.right());
        assertSame(JAVA, assertInstanceOf(JavaSample.class, restoredNested.left()).type());
        assertEquals(42, assertInstanceOf(IntegerLiteral.class, restoredNested.right()).value());
    }

    @Test
    void registersAndReadsConcurrentlyWithoutLosingTypes() throws Exception {
        final int workers = 8;
        final int typesPerWorker = 64;
        final var start = new CyclicBarrier(workers);
        final var tasks = new ArrayList<Callable<List<Type>>>();
        final Type shared = new SampleType("test.concurrent.shared");
        final String contestedName = "test.concurrent.contested";
        final var winners = new ConcurrentLinkedQueue<Type>();

        for (int index = 0; index < workers; index++) {
            final int worker = index;
            tasks.add(() -> {
                start.await(5, TimeUnit.SECONDS);
                factory.register(shared);
                assertSame(shared, factory.byName(shared.name()).orElseThrow());
                final Type contender = new SampleType(contestedName);
                try {
                    factory.register(contender);
                    winners.add(contender);
                } catch (final IllegalStateException expected) {
                    assertTrue(expected.getMessage().contains(contestedName));
                }
                final var candidates = new ArrayList<Type>();
                for (int offset = 0; offset < typesPerWorker; offset++) {
                    final Type type = new SampleType("test.concurrent." + worker + "." + offset);
                    factory.register(type);
                    assertSame(type, factory.byName(type.name()).orElseThrow());
                    assertSame(Addition.TYPE, factory.byName("addition").orElseThrow());
                    candidates.add(type);
                }
                return candidates;
            });
        }

        try (var pool = Executors.newFixedThreadPool(workers)) {
            for (final var result : pool.invokeAll(tasks, 15, TimeUnit.SECONDS)) {
                for (final Type type : result.get()) {
                    assertSame(type, factory.byName(type.name()).orElseThrow());
                }
            }
        }
        assertEquals(1, winners.size());
        assertSame(winners.element(), factory.byName(contestedName).orElseThrow());
    }

    private void registerPair(final Type first, final Type second) {
        factory.register(first);
        factory.register(second);
        assertSame(first, factory.byName(first.name()).orElseThrow());
        assertSame(second, factory.byName(second.name()).orElseThrow());
    }

    private record SampleType(String name, Function<Optional<Fragment>, Expression> createNode)
        implements Type {

        private SampleType(final String name) {
            this(name, null);
        }

        @Override
        public Set<ChildDescriptor> children() {
            return Set.of();
        }

        @Override
        public Set<AbstractType> parents() {
            return Set.of(ExpressionType.INSTANCE);
        }

        @Override
        public Builder builder() {
            if (createNode == null) {
                throw new UnsupportedOperationException("Registry-only test type");
            }
            return new Builder() {
                private Optional<Fragment> fragment = Optional.empty();

                @Override
                public void setFragment(final Fragment value) {
                    fragment = Optional.of(value);
                }

                @Override
                public boolean setProperty(final String name, final String value) {
                    return false;
                }

                @Override
                public boolean setChildren(final String tag, final List<Node> nodes) {
                    return false;
                }

                @Override
                public boolean valid() {
                    return true;
                }

                @Override
                public Node create() {
                    return createNode.apply(fragment);
                }
            };
        }
    }

    private static final class CppSample extends Literal {
        CppSample(final Optional<Fragment> fragment) {
            super(fragment, Map.of());
        }

        @Override
        public Type type() {
            return CPP;
        }
    }

    private static final class JavaSample extends Literal {
        JavaSample(final Optional<Fragment> fragment) {
            super(fragment, Map.of());
        }

        @Override
        public Type type() {
            return JAVA;
        }
    }
}
