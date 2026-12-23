/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.algorithms;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.tree.AbstractType;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.Builder;
import com.kniazkov.cpg.tree.ChildDescriptor;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.ExpressionType;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Property;
import com.kniazkov.cpg.tree.Type;
import com.kniazkov.cpg.tree.Variable;
import com.kniazkov.json.Json;
import com.kniazkov.json.JsonException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class TypedPropertyTest {

    @Test
    void reusesImmutablePropertyDescriptorsAcrossLookups() {
        for (final Type type : List.of(Addition.TYPE, Declaration.TYPE, Declarator.TYPE,
            IntegerLiteral.TYPE, Variable.TYPE)) {
            assertSame(type.properties(), type.properties(), type.name());
        }
    }

    @Test
    void zeroAndEmptyStringArePresentWhileAnIncompatibleKeyIsAbsent() {
        final var literal = new IntegerLiteral(null, 0);
        final var wrongType = new Property<>("value", String.class);
        assertEquals(Set.of(Properties.VALUE, Properties.EXACT_INTEGER_VALUE, IntegerLiteral.SPELLING), literal.type().properties());
        assertTrue(literal.property(IntegerLiteral.SPELLING).isEmpty());
        assertEquals(Optional.of(literal.value()), literal.property(Properties.VALUE));
        assertEquals(Optional.of(0), literal.property(new Property<>("value", Integer.class)));
        assertEquals(Map.of(Properties.VALUE, 0), literal.properties());
        assertTrue(literal.property(wrongType).isEmpty());
        assertTrue(literal.property(Properties.NAME).isEmpty());
        assertThrows(UnsupportedOperationException.class,
            () -> literal.properties().put(Properties.VALUE, 5));
        assertThrows(UnsupportedOperationException.class,
            () -> literal.type().properties().clear());

        final Builder builder = Variable.TYPE.builder();
        assertEquals(Set.of(Properties.NAME, Properties.TOKEN_ORDINAL, Properties.DECLARATION_ORDER),
            Declarator.TYPE.properties());
        assertEquals(Set.of(Properties.NAME, Properties.TOKEN_ORDINAL), Variable.TYPE.properties());
        for (final var type : List.of(Declarator.TYPE, Variable.TYPE)) {
            assertSame(Properties.NAME, type.properties().stream()
                .filter(Properties.NAME::equals).findFirst().orElseThrow());
            assertSame(Properties.TOKEN_ORDINAL, type.properties().stream()
                .filter(Properties.TOKEN_ORDINAL::equals).findFirst().orElseThrow());
        }
        assertSame(Properties.DECLARATION_ORDER, Declarator.TYPE.properties().stream()
            .filter(Properties.DECLARATION_ORDER::equals).findFirst().orElseThrow());
        assertFalse(builder.setProperty(Properties.NAME, null));
        assertTrue(builder.setProperty(Properties.NAME, ""));
        assertEquals(Optional.of(""), builder.create().property(Properties.NAME));
    }

    @Test
    void rebuildingAnAncestorCopiesItsNumericPropertyWithoutStringConversion() {
        final var oldChild = new IntegerLiteral(null, 1);
        final var newChild = new IntegerLiteral(null, 2);
        final var original = new CountedNode(0, oldChild);
        final var rebuilt = assertInstanceOf(CountedNode.class,
            NodeReplacer.replace(original, Map.of(oldChild, newChild)).orElseThrow());

        assertSame(newChild, rebuilt.child());
        assertSame(oldChild, original.child());
        assertEquals(Optional.of(0), rebuilt.property(CountedNode.COUNT_PROPERTY));
        assertInstanceOf(Integer.class, rebuilt.properties().get(CountedNode.COUNT_PROPERTY));
    }

    @Test
    void numericJsonRestoresTypedValues() throws JsonException {
        final Graph graph = Graph.builder().setRoot(new IntegerLiteral(null, 0)).create();
        final String json = GraphSerializer.serialize(graph, "");
        final var root = Json.parse(json).objectValueOrThrow().element("root")
            .orElseThrow().objectValueOrThrow();
        final var properties = root.element("properties").orElseThrow().objectValueOrThrow();
        assertEquals(0, properties.element("value").orElseThrow().intValueOrThrow());
        final var restored = GraphDeserializer.deserialize(json).orElseThrow().root();
        assertEquals(Optional.of(0), restored.property(Properties.VALUE));
        final var emptyName = Graph.builder().setRoot(new Variable(null, "")).create();
        final var restoredName = GraphDeserializer.deserialize(GraphSerializer.serialize(emptyName))
            .orElseThrow().root();
        assertEquals(Optional.of(""), restoredName.property(Properties.NAME));
    }

    private record CountedNode(int count, Node child) implements Node {

        private static final Property<Integer> COUNT_PROPERTY = new Property<>("test.count", Integer.class);
        private static final Type TYPE = new CountedType();

        @Override
        public Type type() {
            return TYPE;
        }

        @Override
        public Optional<Fragment> fragment() {
            return Optional.empty();
        }

        @Override
        public Map<Property<?>, Object> properties() {
            return Map.of(COUNT_PROPERTY, count);
        }

        @Override
        public List<Node> children(final String tag) {
            return "child".equals(tag) ? List.of(child) : List.of();
        }

        private static final class CountedType implements Type {
            private static final Set<ChildDescriptor> CHILDREN = ChildDescriptor.builder()
                .required(ExpressionType.INSTANCE, "child").create();
            private static final Set<Property<?>> PROPERTIES = Set.of(COUNT_PROPERTY);


            @Override
            public String name() {
                return "test.counted";
            }

            @Override
            public Set<AbstractType> parents() {
                return Set.of();
            }

            @Override
            public Set<ChildDescriptor> children() {
                return CHILDREN;
            }

            @Override
            public Set<Property<?>> properties() {
                return PROPERTIES;
            }

            @Override
            public Builder builder() {
                return new CountedBuilder();
            }
        }

        private static final class CountedBuilder implements Builder {

            private Integer count;
            private Node child;

            @Override
            public void setFragment(final Fragment fragment) {
                throw new UnsupportedOperationException();
            }

            @Override
            public <T> boolean setProperty(final Property<T> key, final T value) {
                if (!COUNT_PROPERTY.equals(key) || !(value instanceof Integer number)) {
                    return false;
                }
                count = number;
                return true;
            }

            @Override
            public boolean setChildren(final String tag, final List<Node> nodes) {
                if (!"child".equals(tag) || nodes.size() != 1
                    || !nodes.getFirst().type().isSubtypeOf(ExpressionType.INSTANCE)) {
                    return false;
                }
                child = nodes.getFirst();
                return true;
            }

            @Override
            public boolean valid() {
                return child != null && count != null;
            }

            @Override
            public Node create() {
                return new CountedNode(count, child);
            }
        }
    }
}
