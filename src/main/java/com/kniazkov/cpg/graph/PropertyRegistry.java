/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.graph;

import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Property;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Thread-safe registry of the descriptions of properties written by graph passes.
 * Own properties are described separately by their node types.
 */
public final class PropertyRegistry {

    private static final PropertyRegistry INSTANCE = new PropertyRegistry();

    private final ConcurrentMap<String, Property<?>> keys = new ConcurrentHashMap<>();

    private PropertyRegistry() {
        register(Properties.DECLARATION_OFFSET);
        register(Properties.DECLARATION_KIND);
        register(Properties.DEFAULT_ARGUMENT_STATUS);
        register(Properties.DEFAULT_ARGUMENT_COUNT);
        register(Properties.EFFECTIVE_ARGUMENT_STATUS);
        register(Properties.EFFECTIVE_ARGUMENT_COUNT);
        register(Properties.CALL_LOOKUP_STATUS);
        register(Properties.CALL_CANDIDATE_COUNT);
        register(Properties.INVALID_FUNCTION_TYPE);
        register(Properties.INVALID_DEFAULT_NAME);
        register(Properties.IDENTIFIER_RESERVATION);
        register(Properties.BASE_CONST);
        register(Properties.BASE_VOLATILE);
        register(Properties.STORAGE_CLASS);
        register(Properties.TYPEDEF);
        register(Properties.CONSTANT_VALUE);
        register(Properties.BOOLEAN_CONSTANT_VALUE);
        register(Properties.UNSIGNED_CONSTANT_VALUE);
        register(Properties.STRING_ELEMENT_CODE);
        register(Properties.FLOATING_CONSTANT_COEFFICIENT);
        register(Properties.FLOATING_CONSTANT_EXPONENT);
        register(Properties.CPP_CHAR_BITS);
        register(Properties.CPP_SHORT_BITS);
        register(Properties.CPP_INT_BITS);
        register(Properties.CPP_LONG_BITS);
        register(Properties.CPP_POINTER_BITS);
        register(Properties.CPP_PLAIN_CHAR_SIGNED);
        register(Properties.CPP_NARROW_STRING_ENCODING);
        register(Properties.CPP_NARROW_ENCODING);
        register(Properties.CPP_WIDE_ENCODING);
        register(Properties.CPP_WCHAR_UNDERLYING);
        register(Properties.CPP_NARROW_FALLBACK);
        register(Properties.CPP_WIDE_FALLBACK);
        register(Properties.CPP_FLOAT_FORMAT);
        register(Properties.CPP_DOUBLE_FORMAT);
        register(Properties.CPP_LONG_DOUBLE_FORMAT);
        register(PresumedLocations.PHYSICAL_LINE_START);
        register(PresumedLocations.PRESUMED_LINE_START);
        register(PresumedLocations.PRESUMED_SOURCE_NAME);
        register(com.kniazkov.cpg.tree.Properties.MAY_BE_ABSENT);
        register(com.kniazkov.cpg.tree.cpp.DirectiveOccurrence.BRANCH_MAY_CHANGE);
        register(com.kniazkov.cpg.tree.cpp.DirectiveOccurrence.INCLUDE_ORDINAL);
        register(com.kniazkov.cpg.tree.cpp.DirectiveOccurrence.INCLUDE_SPELLING);
        register(com.kniazkov.cpg.tree.cpp.DirectiveOccurrence.INCLUDE_ENTRY_PATH);
        register(com.kniazkov.cpg.tree.cpp.DirectiveOccurrence.INCLUDE_SOURCE_IDENTITY);
        register(com.kniazkov.cpg.tree.cpp.DirectiveOccurrence.INCLUDE_FAILURE_KIND);
        register(com.kniazkov.cpg.tree.cpp.DirectiveOccurrence.INCLUDE_FAILED_CANDIDATE);
    }

    /**
     * Returns the shared registry used by graph builders and the JSON reader.
     *
     * @return the shared registry
     */
    public static PropertyRegistry instance() {
        return INSTANCE;
    }

    /**
     * Registers a key. An identical description can be registered again.
     *
     * @param key the property key
     * @throws IllegalStateException if the name already has a different description
     */
    public void register(final Property<?> key) {
        Objects.requireNonNull(key, "key");
        final Property<?> previous = keys.putIfAbsent(key.name(), key);
        if (previous != null && !previous.equals(key)) {
            throw new IllegalStateException("conflicting descriptions for property: " + key.name());
        }
    }

    /**
     * Finds a key by its full name.
     *
     * @param name the full property name
     * @return the registered key, or empty
     */
    public Optional<Property<?>> byName(final String name) {
        return Optional.ofNullable(keys.get(Objects.requireNonNull(name, "name")));
    }
}
