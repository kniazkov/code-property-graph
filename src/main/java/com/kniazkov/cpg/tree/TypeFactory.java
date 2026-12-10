/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * A singleton registry of node types that looks them up by name.
 */
public final class TypeFactory {

    private static final TypeFactory INSTANCE = new TypeFactory();

    private final Map<String, Type> types = new LinkedHashMap<>();

    private TypeFactory() {
        register(Addition.TYPE);
        register(IntegerLiteral.TYPE);
        register(Variable.TYPE);
        register(Declarator.TYPE);
        register(Declaration.TYPE);
    }

    /**
     * Returns the singleton factory instance.
     *
     * @return the factory
     */
    public static TypeFactory instance() {
        return INSTANCE;
    }

    /**
     * Registers a type, replacing any type with the same name.
     *
     * @param type the type to register
     */
    public void register(final Type type) {
        Objects.requireNonNull(type, "type");
        types.put(type.name(), type);
    }

    /**
     * Looks up a type by its name.
     *
     * @param name the type name
     * @return the type, or an empty {@link Optional} if no type has this name
     */
    public Optional<Type> byName(final String name) {
        Objects.requireNonNull(name, "name");
        return Optional.ofNullable(types.get(name));
    }
}
