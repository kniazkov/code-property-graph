/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** Detached identity shared by proved compatible declaration occurrences within one declarative region. */
public final class DeclarationEntity implements Node {
    public static final Type TYPE = new Descriptor();

    /** Entity category independent of the declaration/definition role of each occurrence. */
    public enum Kind {
        FUNCTION, OBJECT
    }

    private final String name;
    private final Kind kind;
    private final Map<Property<?>, Object> properties;

    public DeclarationEntity(final String name, final Kind kind) {
        this.name = Objects.requireNonNull(name, "name");
        if (name.isEmpty()) throw new IllegalArgumentException("An entity must have a name");
        this.kind = Objects.requireNonNull(kind, "kind");
        this.properties = Map.of(Properties.NAME, name, Properties.ENTITY_KIND, kind.name());
    }

    public String name() { return name; }
    public Kind kind() { return kind; }
    @Override public Type type() { return TYPE; }
    // Source positions belong to every distinct written occurrence, never
    // to the identity vertex that connects them.
    @Override public Optional<Fragment> fragment() { return Optional.empty(); }
    @Override public Map<Property<?>, Object> properties() { return properties; }
    @Override public List<Node> children(final String tag) { return List.of(); }

    private static final class Descriptor implements Type {
        private static final Set<AbstractType> PARENTS = Set.of(NodeType.INSTANCE);
        private static final Set<Property<?>> KEYS = Set.of(Properties.NAME, Properties.ENTITY_KIND);
        @Override public String name() { return Identifiers.DECLARATION_ENTITY; }
        @Override public Set<AbstractType> parents() { return PARENTS; }
        @Override public Set<ChildDescriptor> children() { return Set.of(); }
        @Override public Set<Property<?>> properties() { return KEYS; }
        @Override public Builder builder() {
            return new Builder() {
                private String name;
                private Kind kind;
                @Override public void setFragment(final Fragment fragment) {
                    throw new IllegalArgumentException("An entity has no written source range");
                }
                @Override public <T> boolean setProperty(final Property<T> key, final T value) {
                    if (Properties.NAME.equals(key) && value instanceof String text) {
                        name = text;
                        return true;
                    }
                    if (Properties.ENTITY_KIND.equals(key) && value instanceof String text) {
                        try {
                            kind = Kind.valueOf(text);
                            return true;
                        } catch (final IllegalArgumentException unknown) {
                            return false;
                        }
                    }
                    return false;
                }
                @Override public boolean setChildren(final String tag, final List<Node> nodes) { return false; }
                @Override public boolean valid() { return name != null && !name.isEmpty() && kind != null; }
                @Override public Node create() {
                    if (!valid()) throw new IllegalStateException("Entity requires a name and kind");
                    return new DeclarationEntity(name,kind);
                }
            };
        }
    }
}
