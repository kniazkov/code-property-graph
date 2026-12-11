/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * An abstract literal expression.
 *
 * <p>A literal has a source fragment and a set of typed properties, and never
 * has child nodes.</p>
 */
public abstract class Literal implements Expression {

    private static final List<Node> NO_CHILDREN = Collections.emptyList();

    private final Fragment fragment;
    private final Map<Property<?>, Object> properties;

    /**
     * Creates a literal expression.
     *
     * @param fragment   the source fragment, or {@code null} if absent
     * @param properties the literal properties
     */
    protected Literal(final Fragment fragment, final Map<Property<?>, Object> properties) {
        this.fragment = fragment;
        this.properties = Collections.unmodifiableMap(
            new LinkedHashMap<>(Objects.requireNonNull(properties, "properties"))
        );
    }

    @Override
    public final Optional<Fragment> fragment() {
        return Optional.ofNullable(fragment);
    }

    @Override
    public final Map<Property<?>, Object> properties() {
        return properties;
    }

    @Override
    public final List<Node> children(final String tag) {
        return NO_CHILDREN;
    }
}
