/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;

/**
 * Describes a child node by its type, cardinality, and tag.
 *
 * <p>This is an immutable value object. All three components are required and
 * must not be {@code null}.</p>
 */
public final class ChildDescriptor {

    private final AbstractType type;
    private final Cardinality cardinality;
    private final String tag;

    private ChildDescriptor(
        final AbstractType type,
        final Cardinality cardinality,
        final String tag
    ) {
        this.type = Objects.requireNonNull(type, "type");
        this.cardinality = Objects.requireNonNull(cardinality, "cardinality");
        this.tag = Objects.requireNonNull(tag, "tag");
    }

    /**
     * Returns the expected child type.
     *
     * @return the child type
     */
    public AbstractType type() {
        return type;
    }

    /**
     * Returns the child cardinality.
     *
     * @return the child cardinality
     */
    public Cardinality cardinality() {
        return cardinality;
    }

    /**
     * Returns the child tag.
     *
     * @return the child tag
     */
    public String tag() {
        return tag;
    }

    @Override
    public boolean equals(final Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof ChildDescriptor other)) {
            return false;
        }
        return type.equals(other.type)
            && cardinality == other.cardinality
            && tag.equals(other.tag);
    }

    @Override
    public int hashCode() {
        return Objects.hash(type, cardinality, tag);
    }

    @Override
    public String toString() {
        return "ChildDescriptor{type=" + type
            + ", cardinality=" + cardinality
            + ", tag='" + tag + "'}";
    }

    /**
     * Creates a builder for a set of child descriptors.
     *
     * @return a new builder
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * Builds an immutable set of child descriptors.
     */
    public static final class Builder {

        private final Set<ChildDescriptor> items = new LinkedHashSet<>();

        private Builder() {
        }

        /**
         * Adds a required child.
         *
         * @param type the child type
         * @param tag  the child tag
         * @return this builder
         */
        public Builder required(final AbstractType type, final String tag) {
            items.add(new ChildDescriptor(type, Cardinality.REQUIRED, tag));
            return this;
        }

        /**
         * Adds an optional child.
         *
         * @param type the child type
         * @param tag  the child tag
         * @return this builder
         */
        public Builder optional(final AbstractType type, final String tag) {
            items.add(new ChildDescriptor(type, Cardinality.OPTIONAL, tag));
            return this;
        }

        /**
         * Adds a list child.
         *
         * @param type the child type
         * @param tag  the child tag
         * @return this builder
         */
        public Builder list(final AbstractType type, final String tag) {
            items.add(new ChildDescriptor(type, Cardinality.LIST, tag));
            return this;
        }

        /**
         * Creates an immutable set of all described child nodes.
         *
         * @return an immutable set of child descriptors
         */
        public Set<ChildDescriptor> create() {
            return Collections.unmodifiableSet(new LinkedHashSet<>(items));
        }
    }
}
