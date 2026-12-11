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
 * <p>A literal has a source fragment and a set of string properties, and never
 * has child nodes.</p>
 */
public abstract class Literal implements Expression {

    private static final List<Node> NO_CHILDREN = Collections.emptyList();

    private final Optional<Fragment> fragment;
    private final Map<String, String> properties;

    /**
     * Creates a literal expression.
     *
     * @param fragment   the optional source fragment
     * @param properties the literal properties
     */
    protected Literal(final Optional<Fragment> fragment, final Map<String, String> properties) {
        this.fragment = Objects.requireNonNull(fragment, "fragment");
        this.properties = Collections.unmodifiableMap(
            new LinkedHashMap<>(Objects.requireNonNull(properties, "properties"))
        );
    }

    @Override
    public final Optional<Fragment> fragment() {
        return fragment;
    }

    @Override
    public final Map<String, String> properties() {
        return properties;
    }

    @Override
    public final List<Node> children(final String tag) {
        return NO_CHILDREN;
    }
}
