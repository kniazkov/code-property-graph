/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Describes the common child and property roles of member selections and calls. */
final class PostfixType implements Type {

    private static final Set<AbstractType> CALL_PARENT = Set.of(CallType.INSTANCE);
    private static final Set<AbstractType> EXPRESSION_PARENT = Set.of(ExpressionType.INSTANCE);
    private static final Set<Property<?>> NAME = Set.of(Properties.NAME, Properties.TOKEN_ORDINAL);
    private static final Set<Property<?>> MEMBER = Set.of(Properties.NAME, Properties.ACCESS, Properties.TOKEN_ORDINAL);

    static final Type NAMED_CALL = new PostfixType(Identifiers.NAMED_CALL, Form.NAMED, null, NAME);
    static final Type MEMBER_CALL = new PostfixType(Identifiers.MEMBER_CALL, Form.MEMBER, Identifiers.RECEIVER, MEMBER);
    static final Type EXPRESSION_CALL = new PostfixType(Identifiers.EXPRESSION_CALL, Form.EXPRESSION,
        Identifiers.CALLEE, Set.of());
    static final Type MEMBER_ACCESS = new PostfixType(Identifiers.MEMBER_ACCESS, Form.SELECTION,
        Identifiers.RECEIVER, MEMBER);

    private final String name;
    private final Form form;
    private final String targetRole;
    private final Set<Property<?>> properties;
    private final Set<ChildDescriptor> children;

    private PostfixType(final String name, final Form form, final String targetRole,
                        final Set<Property<?>> properties) {
        this.name = name;
        this.form = form;
        this.targetRole = targetRole;
        this.properties = properties;
        final var builder = ChildDescriptor.builder();
        if (targetRole != null) {
            builder.required(ExpressionType.INSTANCE, targetRole);
        }
        if (form != Form.SELECTION) {
            builder.list(ExpressionType.INSTANCE, Identifiers.ARGUMENT);
        }
        this.children = builder.create();
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public Set<ChildDescriptor> children() {
        return children;
    }

    @Override
    public Set<Property<?>> properties() {
        return properties;
    }

    @Override
    public Set<AbstractType> parents() {
        return form == Form.SELECTION ? EXPRESSION_PARENT : CALL_PARENT;
    }

    @Override
    public Builder builder() {
        return new Builder() {
            private final NameOrder.Builder order = new NameOrder.Builder(false);
            private Fragment fragment;
            private String writtenName;
            private MemberAccessKind access;
            private Expression target;
            private List<Expression> arguments = List.of();

            @Override
            public void setFragment(final Fragment value) {
                fragment = Objects.requireNonNull(value, "fragment");
            }

            @Override
            public <T> boolean setProperty(final Property<T> key, final T value) {
                if (key == null || !properties.contains(key)) {
                    return false;
                }
                if (order.set(key, value)) {
                    return true;
                }
                if (!(value instanceof String text)) {
                    return false;
                }
                if (Properties.NAME.equals(key)) {
                    writtenName = text;
                    return true;
                }
                final MemberAccessKind kind = MemberAccessKind.forSpelling(text);
                if (kind == null) {
                    return false;
                }
                access = kind;
                return true;
            }

            @Override
            public boolean setChildren(final String tag, final List<Node> nodes) {
                if (targetRole != null && targetRole.equals(tag)) {
                    if (nodes.size() != 1 || !(nodes.getFirst() instanceof Expression expression)) {
                        return false;
                    }
                    target = expression;
                    return true;
                }
                if (form == Form.SELECTION || !Identifiers.ARGUMENT.equals(tag)) {
                    return false;
                }
                final var ordered = new ArrayList<Expression>(nodes.size());
                for (final Node node : nodes) {
                    if (!(node instanceof Expression expression)) {
                        return false;
                    }
                    ordered.add(expression);
                }
                arguments = List.copyOf(ordered);
                return true;
            }

            @Override
            public boolean valid() {
                return switch (form) {
                    case NAMED -> writtenName != null;
                    case MEMBER, SELECTION -> writtenName != null && access != null && target != null;
                    case EXPRESSION -> target != null;
                };
            }

            @Override
            public Node create() {
                if (!valid()) {
                    throw new IllegalStateException("Missing required syntax for " + name);
                }
                return switch (form) {
                    case NAMED -> new NamedCall(fragment, writtenName, arguments, order.create());
                    case MEMBER -> new MemberCall(fragment, target, writtenName, access, arguments, order.create());
                    case EXPRESSION -> new ExpressionCall(fragment, target, arguments);
                    case SELECTION -> new MemberAccess(fragment, target, writtenName, access, order.create());
                };
            }
        };
    }

    private enum Form {
        NAMED, MEMBER, EXPRESSION, SELECTION
    }
}
