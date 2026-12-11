/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.graph;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.tree.Property;
import org.junit.jupiter.api.Test;

class PropertyRegistryTest {

    @Test
    void resolvesFullNamesAndKeepsTheFirstCompatibleDescription() {
        final PropertyRegistry registry = PropertyRegistry.instance();
        final var first = new Property<>("test.registry.count", Integer.class);
        final var other = new Property<>("other.registry.count", Long.class);
        registry.register(first);
        registry.register(new Property<>(first.name(), Integer.class));
        registry.register(other);

        final var error = assertThrows(IllegalStateException.class,
            () -> registry.register(new Property<>(first.name(), Long.class)));
        assertTrue(error.getMessage().contains(first.name()));
        assertSame(first, registry.byName(first.name()).orElseThrow());
        assertSame(other, registry.byName(other.name()).orElseThrow());
        assertTrue(registry.byName("count").isEmpty());
    }
}
