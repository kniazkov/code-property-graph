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

/** Actual tokens from a recovered bare named header, not a function or declaration. */
public record RejectedAliasHeader(Fragment body, Identifier typeIdentifier, Identifier name) implements Node {
    public static final Type TYPE = new HeaderType();

    public RejectedAliasHeader {
        Objects.requireNonNull(body);
        Objects.requireNonNull(typeIdentifier);
        Objects.requireNonNull(name);
        if (!validTokens(typeIdentifier, name)) throw new IllegalArgumentException("Actual consecutive header tokens required");
    }

    private static boolean validTokens(final Identifier type, final Identifier name) {
        if (type == null || name == null || type == name || type.fragment().isEmpty() || name.fragment().isEmpty()) return false;
        final Integer first = NameOrder.from(type).ordinal();
        final Integer second = NameOrder.from(name).ordinal();
        return first != null && second != null && first.longValue() + 1 == second;
    }

    @Override public Type type() { return TYPE; }
    @Override public Optional<Fragment> fragment() { return Optional.of(body); }
    @Override public Map<Property<?>, Object> properties() { return Map.of(); }
    @Override public List<Node> children(final String tag) {
        return switch (tag) {
            case Identifiers.TYPE_IDENTIFIER -> List.of(typeIdentifier);
            case Identifiers.ALIAS_DECLARATOR -> List.of(name);
            default -> List.of();
        };
    }

    private static final class HeaderType implements Type {
        private static final Set<ChildDescriptor> CHILDREN = ChildDescriptor.builder()
            .required(Identifier.TYPE, Identifiers.TYPE_IDENTIFIER)
            .required(Identifier.TYPE, Identifiers.ALIAS_DECLARATOR).create();
        @Override public String name() { return Identifiers.REJECTED_ALIAS_HEADER; }
        @Override public Set<AbstractType> parents() { return Set.of(NodeType.INSTANCE); }
        @Override public Set<Property<?>> properties() { return Set.of(); }
        @Override public Set<ChildDescriptor> children() { return CHILDREN; }
        @Override public Builder builder() {
            return new Builder() {
                private Fragment fragment;
                private Identifier type;
                private Identifier name;
                @Override public void setFragment(final Fragment value) { fragment = Objects.requireNonNull(value); }
                @Override public <T> boolean setProperty(final Property<T> key, final T value) { return false; }
                @Override public boolean setChildren(final String tag, final List<Node> nodes) {
                    if (nodes.size() != 1 || !(nodes.getFirst() instanceof Identifier id)) return false;
                    if (Identifiers.TYPE_IDENTIFIER.equals(tag)) type = id;
                    else if (Identifiers.ALIAS_DECLARATOR.equals(tag)) name = id;
                    else return false;
                    return true;
                }
                @Override public boolean valid() { return fragment != null && validTokens(type, name); }
                @Override public Node create() {
                    if (!valid()) throw new IllegalStateException("Recovered header requires actual tokens and body");
                    return new RejectedAliasHeader(fragment, type, name);
                }
            };
        }
    }
}
