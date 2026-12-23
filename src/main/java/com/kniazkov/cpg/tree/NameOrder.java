/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.HashMap;
import java.util.Map;

/** Optional name coordinates in one translation unit's preprocessed token stream. */
public record NameOrder(Integer ordinal, Integer declaration) {
    public static final NameOrder ABSENT = new NameOrder(null, null);

    public NameOrder {
        if (ordinal == null ? declaration != null
            : ordinal < 0 || declaration != null && declaration <= ordinal) {
            throw new IllegalArgumentException("Invalid preprocessed name position");
        }
    }

    /** Copies the coordinates when a syntax selection becomes a named/member call. */
    public static NameOrder from(final Node node) {
        return new NameOrder(node.property(Properties.TOKEN_ORDINAL).orElse(null),
            node.property(Properties.DECLARATION_ORDER).orElse(null));
    }

    /** Includes the optional coordinates in the node's immutable own properties. */
    public Map<Property<?>, Object> properties(final Map<Property<?>, Object> existing,
                                                final boolean declaring) {
        if (ordinal == null) {
            return Map.copyOf(existing);
        }
        if (declaring != (declaration != null)) {
            throw new IllegalArgumentException("Unexpected declaration boundary");
        }
        final Map<Property<?>, Object> result = new HashMap<>(existing);
        result.put(Properties.TOKEN_ORDINAL, ordinal);
        if (declaration != null) {
            result.put(Properties.DECLARATION_ORDER, declaration);
        }
        return Map.copyOf(result);
    }

    /** Shared optional-property decoder for the normal syntax node builders. */
    public static final class Builder {
        private final boolean declaring;
        private Integer ordinal;
        private Integer declaration;

        public Builder(final boolean declaring) {
            this.declaring = declaring;
        }

        public <T> boolean set(final Property<T> key, final T value) {
            if (!(value instanceof Integer number) || number < 0) {
                return false;
            }
            if (Properties.TOKEN_ORDINAL.equals(key)) {
                ordinal = number;
                return true;
            }
            if (declaring && Properties.DECLARATION_ORDER.equals(key)) {
                declaration = number;
                return true;
            }
            return false;
        }

        /** Both declaration coordinates must be present together; old nodes may omit both. */
        public boolean valid() {
            return ordinal == null ? declaration == null
                : !declaring && declaration == null || declaring && declaration != null && declaration > ordinal;
        }

        public NameOrder create() {
            if (!valid()) {
                throw new IllegalStateException("Incomplete preprocessed name position");
            }
            return ordinal == null ? ABSENT : new NameOrder(ordinal, declaration);
        }
    }
}
