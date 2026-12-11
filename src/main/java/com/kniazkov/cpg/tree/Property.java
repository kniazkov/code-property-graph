/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.Objects;

/**
 * A typed key for a property. Its name and value class identify the key,
 * independently of where the value is stored.
 *
 * @param name the property name
 * @param valueType the Java class of its immutable values
 * @param <T> the value type
 */
public record Property<T>(String name, Class<T> valueType) {

    /** Creates a key for a non-blank name and a reference type. */
    public Property {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(valueType, "valueType");
        if (name.isBlank() || valueType.isPrimitive()) {
            throw new IllegalArgumentException("property requires a non-blank name and a reference type");
        }
    }
}
