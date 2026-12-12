/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** A translation unit containing top-level function definitions. */
public final class TranslationUnit implements Node {

    /** The role for functions. */
    public static final String FUNCTION = "function";

    /** The shared syntax type of this node. */
    public static final Type TYPE = new TranslationUnitType();

    private final Fragment fragment;
    private final List<Function> functions;
    private final List<Node> childNodes;

    /**
     * Creates a translation unit containing top-level function definitions.
     *
     * @param fragment the original source fragment, or {@code null} if absent
     * @param functions the ordered functions
     */
    public TranslationUnit(final Fragment fragment, final List<? extends Function> functions) {
        this.fragment = fragment;
        this.functions = List.copyOf(functions);
        this.childNodes = List.copyOf(this.functions);
    }

    /** Returns the functions in source order. */
    public List<Function> functions() {
        return functions;
    }

    @Override
    public Map<Property<?>, Object> properties() {
        return Collections.emptyMap();
    }

    @Override
    public List<Node> children(final String tag) {
        return FUNCTION.equals(tag) ? childNodes : Collections.emptyList();
    }

    @Override
    public Type type() {
        return TYPE;
    }

    @Override
    public Optional<Fragment> fragment() {
        return Optional.ofNullable(fragment);
    }

    private static final class TranslationUnitType implements Type {

        private static final Set<ChildDescriptor> CHILDREN = ChildDescriptor.builder()
            .list(Function.TYPE, FUNCTION).create();
        private static final Set<AbstractType> PARENTS = Set.of(NodeType.INSTANCE);

        @Override
        public String name() {
            return "translationUnit";
        }

        @Override
        public Set<ChildDescriptor> children() {
            return CHILDREN;
        }

        @Override
        public Set<AbstractType> parents() {
            return PARENTS;
        }

        @Override
        public Builder builder() {
            return new TranslationUnitBuilder();
        }
    }

    /** Builds a {@link TranslationUnit}. */
    public static final class TranslationUnitBuilder implements Builder {

        private Fragment fragment;
        private List<Function> functions = Collections.emptyList();

        /** Sets the functions in source order. */
        public TranslationUnitBuilder setFunctions(final List<? extends Function> functions) {
            this.functions = List.copyOf(functions);
            return this;
        }

        @Override
        public void setFragment(final Fragment fragment) {
            this.fragment = Objects.requireNonNull(fragment, "fragment");
        }

        @Override
        public <T> boolean setProperty(final Property<T> key, final T value) {
            return false;
        }

        @Override
        public boolean setChildren(final String tag, final List<Node> nodes) {
            if (!FUNCTION.equals(tag)) {
                return false;
            }
            final var ordered = new ArrayList<Function>(nodes.size());
            for (final Node node : nodes) {
                if (!(node instanceof Function item)) {
                    return false;
                }
                ordered.add(item);
            }
            // Do not overwrite the previous children if any item failed validation.
            setFunctions(ordered);
            return true;
        }

        @Override
        public boolean valid() {
            return true;
        }

        @Override
        public TranslationUnit create() {
            return new TranslationUnit(fragment, functions);
        }
    }
}
