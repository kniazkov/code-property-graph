/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/** A call written through dot or arrow member selection. */
public final class MemberCall extends Call {

    /** The shared syntax type of this node. */
    public static final Type TYPE = PostfixType.MEMBER_CALL;

    private final List<Node> receiver;
    private final String name;
    private final MemberAccessKind access;
    private final Map<Property<?>, Object> properties;

    /** Creates a member call with the written receiver, name, access mode and arguments. */
    public MemberCall(final Fragment fragment, final Expression receiver, final String name,
                      final MemberAccessKind access, final List<? extends Expression> arguments) {
        this(fragment, receiver, name, access, arguments, NameOrder.ABSENT);
    }

    /** Creates a named syntax occurrence with optional preprocessed coordinates. */
    public MemberCall(final Fragment fragment, final Expression receiver, final String name,
                      final MemberAccessKind access, final List<? extends Expression> arguments, final NameOrder order) {
        super(fragment, arguments);
        this.receiver = List.of(receiver);
        this.name = Objects.requireNonNull(name, "name");
        this.access = Objects.requireNonNull(access, "access");
        this.properties = order.properties(Map.of(Properties.NAME, name, Properties.ACCESS, access.spelling()), false);
    }

    /** Returns the receiver with its own source range, excluding the member selection. */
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
    public Map<Property<?>, Object> properties() {
        return properties;
    }

    @Override
    public List<Node> children(final String tag) {
        return Identifiers.RECEIVER.equals(tag) ? receiver : super.children(tag);
    }
}
