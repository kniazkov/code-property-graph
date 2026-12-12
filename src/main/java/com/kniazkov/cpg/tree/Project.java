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

/** A project containing its independent translation units in input order. */
public final class Project implements Node {

    /** The shared syntax type of this node. */
    public static final Type TYPE = new ProjectType();

    private final Fragment fragment;
    private final List<TranslationUnit> units;
    private final List<Node> childNodes;

    /**
     * Creates a project with ordered translation units.
     *
     * @param fragment the original source fragment, or {@code null} if absent
     * @param units the ordered units
     */
    public Project(final Fragment fragment, final List<? extends TranslationUnit> units) {
        this.fragment = fragment;
        this.units = List.copyOf(units);
        this.childNodes = List.copyOf(this.units);
    }

    /** Returns the translation units in input order. */
    public List<TranslationUnit> translationUnits() {
        return units;
    }

    @Override
    public Map<Property<?>, Object> properties() {
        return Collections.emptyMap();
    }

    @Override
    public List<Node> children(final String tag) {
        return Identifiers.TRANSLATION_UNIT.equals(tag) ? childNodes : Collections.emptyList();
    }

    @Override
    public Type type() {
        return TYPE;
    }

    @Override
    public Optional<Fragment> fragment() {
        return Optional.ofNullable(fragment);
    }

    private static final class ProjectType implements Type {

        private static final Set<ChildDescriptor> CHILDREN = ChildDescriptor.builder()
            .list(TranslationUnit.TYPE, Identifiers.TRANSLATION_UNIT).create();
        private static final Set<AbstractType> PARENTS = Set.of(NodeType.INSTANCE);

        @Override
        public String name() {
            return Identifiers.PROJECT;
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
            return new ProjectBuilder();
        }
    }

    /** Builds a {@link Project}. */
    public static final class ProjectBuilder implements Builder {

        private Fragment fragment;
        private List<TranslationUnit> units = Collections.emptyList();

        /** Sets the translation units in input order. */
        public ProjectBuilder setTranslationUnits(final List<? extends TranslationUnit> units) {
            this.units = List.copyOf(units);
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
            if (!Identifiers.TRANSLATION_UNIT.equals(tag)) {
                return false;
            }
            final var ordered = new ArrayList<TranslationUnit>(nodes.size());
            for (final Node node : nodes) {
                if (!(node instanceof TranslationUnit item)) {
                    return false;
                }
                ordered.add(item);
            }
            // Do not overwrite the previous children if any item failed validation.
            setTranslationUnits(ordered);
            return true;
        }

        @Override
        public boolean valid() {
            return true;
        }

        @Override
        public Project create() {
            return new Project(fragment, units);
        }
    }
}
