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

/** A syntactic member selection that is not directly called. */
public final class MemberAccess implements Expression {

    /** The shared syntax type of this node. */
    public static final Type TYPE = PostfixType.MEMBER_ACCESS;

    private final Fragment fragment;
    private final List<Node> receiver;
    private final String name;
    private final MemberAccessKind access;
    private final Map<Property<?>, Object> properties;

    /** Creates a selection preserving the written access mode and receiver. */
    public MemberAccess(final Fragment fragment, final Expression receiver, final String name,
                        final MemberAccessKind access) {
        this(fragment, receiver, name, access, NameOrder.ABSENT);
    }

    /** Creates a named syntax occurrence with optional preprocessed coordinates. */
    public MemberAccess(final Fragment fragment, final Expression receiver, final String name,
                        final MemberAccessKind access, final NameOrder order) {
        this.fragment = fragment;
        this.receiver = List.of(receiver);
        this.name = Objects.requireNonNull(name, "name");
        this.access = Objects.requireNonNull(access, "access");
        this.properties = order.properties(Map.of(Properties.NAME, name, Properties.ACCESS, access.spelling()), false);
    }

    /** Returns the written receiver expression. */
    public Expression receiver() {
        return (Expression) receiver.getFirst();
    }

    /** Returns the written member name. */
    public String name() {
        return name;
    }

    /** Returns whether the source used dot or arrow. */
    public MemberAccessKind access() {
        return access;
    }

    @Override
    public Type type() {
        return TYPE;
    }

    @Override
    public Optional<Fragment> fragment() {
        return Optional.ofNullable(fragment);
    }

    @Override
    public Map<Property<?>, Object> properties() {
        return properties;
    }

    @Override
    public List<Node> children(final String tag) {
        return Identifiers.RECEIVER.equals(tag) ? receiver : List.of();
    }
}
