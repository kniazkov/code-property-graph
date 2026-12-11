/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.algorithms;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.PropertyRegistry;
import com.kniazkov.cpg.tree.AbstractType;
import com.kniazkov.cpg.tree.Builder;
import com.kniazkov.cpg.tree.ChildDescriptor;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Property;
import com.kniazkov.cpg.tree.Type;
import com.kniazkov.cpg.tree.TypeFactory;
import com.kniazkov.json.Json;
import com.kniazkov.json.JsonException;
import com.kniazkov.json.JsonObject;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class GraphPropertyJsonTest {

    private static final long LARGE_NUMBER = 9_007_199_254_740_993L;
    private static final Map<Property<?>, Object> OWN_VALUES = values("test.own.");
    private static final Map<Property<?>, Object> GRAPH_VALUES = values("test.pass.");
    private static final Property<Long> WIDE_PROPERTY = new Property<>("test.validation.wide", Long.class);
    private static final Property<Boolean> FLAG_PROPERTY =
        new Property<>("test.validation.flag", Boolean.class);

    @Test
    void roundTripsNativeJsonScalarsOnBothLevels() throws JsonException {
        TypeFactory.instance().register(ScalarNode.TYPE);
        final var root = new ScalarNode(null, OWN_VALUES);
        final Graph.Builder builder = Graph.builder().setRoot(root);
        GRAPH_VALUES.forEach((key, value) -> addProperty(builder, root, key, value));

        final String text = GraphSerializer.serialize(builder.create());
        final JsonObject json = Json.parse(text).objectValueOrThrow();
        final JsonObject jsonRoot = object(json, "root");
        final JsonObject own = object(jsonRoot, "properties");
        final JsonObject pass = object(object(json, "properties"),
            Integer.toString(jsonRoot.element("id").orElseThrow().intValueOrThrow()));

        assertNativeScalars(own, "test.own.");
        assertNativeScalars(pass, "test.pass.");
        assertEquals(OWN_VALUES.size(), own.entrySet().size());
        assertEquals(GRAPH_VALUES.size(), pass.entrySet().size());
        assertTrue(pass.element("test.own.integer").isEmpty());
        assertTrue(own.element("test.pass.integer").isEmpty());

        final Graph restored = GraphDeserializer.deserializeOrThrow(text);
        final Node restoredRoot = restored.root();
        assertEquals(OWN_VALUES, restoredRoot.properties());
        final Map<Property<?>, Object> union = new HashMap<>(OWN_VALUES);
        union.putAll(GRAPH_VALUES);
        assertEquals(union, restored.properties(restoredRoot));
    }

    @Test
    void rejectsWrongTreeValueTypesAndIntegerOverflowWithThePropertyName() {
        for (final String value : List.of("\"42\"", "false", "42.5", "2147483648", "-2147483649")) {
            final String json = """
                {"root":{"id":0,"type":"integer","properties":{"value":%s}}}
                """.formatted(value);
            assertNamedError(json, "value");
        }
    }

    @Test
    void rejectsWrongPassValueTypesAndLongOverflowWithTheFullPropertyName() {
        final PropertyRegistry registry = PropertyRegistry.instance();
        registry.register(WIDE_PROPERTY);
        registry.register(FLAG_PROPERTY);

        for (final String value : List.of("\"42\"", "42.5", "9223372036854775808", "null")) {
            assertNamedError(passProperty(WIDE_PROPERTY.name(), value), WIDE_PROPERTY.name());
        }
        assertNamedError(passProperty(FLAG_PROPERTY.name(), "\"false\""), FLAG_PROPERTY.name());
        assertNamedError(passProperty(FLAG_PROPERTY.name(), "0"), FLAG_PROPERTY.name());
    }

    private static void assertNamedError(final String json, final String name) {
        final var error = assertThrows(IllegalArgumentException.class,
            () -> GraphDeserializer.deserializeOrThrow(json));
        assertTrue(error.getMessage().contains("'" + name + "'"), error.getMessage());
        assertTrue(GraphDeserializer.deserialize(json).isEmpty());
    }

    private static String passProperty(final String name, final String value) {
        return """
            {"root":{"id":0,"type":"integer","properties":{"value":0}},
             "properties":{"0":{"%s":%s}}}
            """.formatted(name, value);
    }

    private static Map<Property<?>, Object> values(final String prefix) {
        return Map.of(
            new Property<>(prefix + "integer", Integer.class), 42,
            new Property<>(prefix + "long", Long.class), 42L,
            new Property<>(prefix + "large", Long.class), LARGE_NUMBER,
            new Property<>(prefix + "numberText", String.class), "42",
            new Property<>(prefix + "boolean", Boolean.class), false,
            new Property<>(prefix + "booleanText", String.class), "false"
        );
    }

    private static void assertNativeScalars(final JsonObject object, final String prefix) {
        assertEquals(42, object.element(prefix + "integer").orElseThrow().intValueOrThrow());
        assertEquals(42L, object.element(prefix + "long").orElseThrow().longValueOrThrow());
        assertEquals(LARGE_NUMBER, object.element(prefix + "large").orElseThrow().longValueOrThrow());
        assertEquals("42", object.element(prefix + "numberText").orElseThrow().stringValueOrThrow());
        assertFalse(object.element(prefix + "boolean").orElseThrow().booleanValueOrThrow());
        assertEquals("false", object.element(prefix + "booleanText").orElseThrow().stringValueOrThrow());
    }

    private static JsonObject object(final JsonObject parent, final String name) {
        return parent.element(name).orElseThrow().objectValueOrThrow();
    }

    private static <T> void addProperty(
        final Graph.Builder builder, final Node node, final Property<T> key, final Object value
    ) {
        builder.addProperty(node, key, key.valueType().cast(value));
    }

    private record ScalarNode(Fragment range, Map<Property<?>, Object> properties) implements Node {

        private static final Type TYPE = new Type() {
            @Override
            public String name() {
                return "test.json.scalars";
            }

            @Override
            public Set<AbstractType> parents() {
                return Collections.emptySet();
            }

            @Override
            public Set<ChildDescriptor> children() {
                return Collections.emptySet();
            }

            @Override
            public Set<Property<?>> properties() {
                return OWN_VALUES.keySet();
            }

            @Override
            public Builder builder() {
                return new ScalarBuilder();
            }
        };

        @Override
        public Type type() {
            return TYPE;
        }

        @Override
        public Optional<Fragment> fragment() {
            return Optional.ofNullable(range);
        }

        @Override
        public List<Node> children(final String tag) {
            return Collections.emptyList();
        }
    }

    private static final class ScalarBuilder implements Builder {

        private final Map<Property<?>, Object> values = new HashMap<>();
        private Fragment range;

        @Override
        public void setFragment(final Fragment fragment) {
            range = fragment;
        }

        @Override
        public <T> boolean setProperty(final Property<T> key, final T value) {
            if (!OWN_VALUES.containsKey(key) || !key.valueType().isInstance(value)) {
                return false;
            }
            values.put(key, value);
            return true;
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
            return new ScalarNode(range, Map.copyOf(values));
        }
    }
}
