/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.tree;

import com.kniazkov.cpg.tree.cpp.ParenthesizedDeclarator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** Name-free recursive declarator structure shared by parameters, functions and type-ids. A name belongs only to its enclosing occurrence. */
public final class ParameterDeclarator implements Node {
    public static final Type TYPE = new Descriptor();
    private final Fragment fragment;
    private final DeclaratorOperators local;
    private final List<Node> groupNodes;
    private final DeclaratorSuffixes localSuffixes;
    private final List<DeclaratorModifier> modifiers;

    public ParameterDeclarator(final Fragment fragment, final List<? extends DeclaratorOperator> operators,
                               final ParenthesizedDeclarator group, final List<? extends DeclaratorSuffix> suffixes) {
        this.fragment = fragment;
        this.local = new DeclaratorOperators(operators);
        this.groupNodes = group == null ? List.of() : List.of(group);
        this.localSuffixes = new DeclaratorSuffixes(suffixes);
        this.modifiers = DeclaratorModifiers.flatten(local.operators(), group, localSuffixes.suffixes());
        if (modifiers.isEmpty() && group == null) {
            throw new IllegalArgumentException("Empty parameter declarator structure");
        }
    }

    public List<DeclaratorOperator> operators() { return local.operators(); }
    public List<ArraySpecifier> arrays() { return localSuffixes.arrays(); }

    /** All direct suffixes at this level, in written order. */
    public List<DeclaratorSuffix> suffixes() { return localSuffixes.suffixes(); }
    public Optional<ParenthesizedDeclarator> group() {
        return groupNodes.isEmpty() ? Optional.empty() : Optional.of((ParenthesizedDeclarator) groupNodes.getFirst());
    }
    public List<DeclaratorModifier> modifiers() { return modifiers; }

    @Override public Type type() { return TYPE; }
    @Override public Optional<Fragment> fragment() { return Optional.ofNullable(fragment); }
    @Override public Map<Property<?>, Object> properties() { return Map.of(); }
    @Override public List<Node> children(final String tag) {
        return switch (tag) {
            case Identifiers.POINTER, Identifiers.DECLARATOR_OPERATOR -> local.children(tag);
            case Identifiers.CPP_PARENTHESIZED_DECLARATOR -> groupNodes;
            case Identifiers.ARRAY_SPECIFIER, Identifiers.DECLARATOR_SUFFIX -> localSuffixes.children(tag);
            default -> List.of();
        };
    }

    private static final class Descriptor implements Type {
        private static final Set<AbstractType> PARENTS = Set.of(NodeType.INSTANCE);
        private static final Set<ChildDescriptor> CHILDREN = ChildDescriptor.builder()
            .list(PointerSpecifier.TYPE, Identifiers.POINTER)
            .list(DeclaratorOperatorType.INSTANCE, Identifiers.DECLARATOR_OPERATOR)
            .optional(ParenthesizedDeclarator.TYPE, Identifiers.CPP_PARENTHESIZED_DECLARATOR)
            .list(ArraySpecifier.TYPE, Identifiers.ARRAY_SPECIFIER)
            .list(DeclaratorSuffixType.INSTANCE, Identifiers.DECLARATOR_SUFFIX).create();

        @Override public String name() { return Identifiers.PARAMETER_DECLARATOR; }
        @Override public Set<AbstractType> parents() { return PARENTS; }
        @Override public Set<ChildDescriptor> children() { return CHILDREN; }
        @Override public Builder builder() {
            return new Builder() {
                private Fragment fragment;
                private final DeclaratorOperators.Builder operators = new DeclaratorOperators.Builder();
                private ParenthesizedDeclarator group;
                private final DeclaratorSuffixes.Builder suffixes = new DeclaratorSuffixes.Builder();
                @Override public void setFragment(final Fragment value) { fragment = Objects.requireNonNull(value); }
                @Override public <T> boolean setProperty(final Property<T> key, final T value) { return false; }
                @Override public boolean setChildren(final String tag, final List<Node> nodes) {
                    if (Identifiers.POINTER.equals(tag) || Identifiers.DECLARATOR_OPERATOR.equals(tag)) {
                        return operators.setChildren(tag, nodes);
                    }
                    if (Identifiers.ARRAY_SPECIFIER.equals(tag) || Identifiers.DECLARATOR_SUFFIX.equals(tag)) {
                        return suffixes.setChildren(tag, nodes);
                    }
                    if (!Identifiers.CPP_PARENTHESIZED_DECLARATOR.equals(tag)) {
                        return false;
                    }
                    if (nodes.isEmpty()) {
                        group = null;
                        return true;
                    }
                    if (nodes.size() != 1 || !(nodes.getFirst() instanceof ParenthesizedDeclarator nested)) {
                        return false;
                    }
                    group = nested;
                    return true;
                }
                @Override public boolean valid() {
                    return group != null || !suffixes.create().isEmpty() || !operators.create().isEmpty();
                }
                @Override public Node create() {
                    return new ParameterDeclarator(fragment, operators.create(), group, suffixes.create());
                }
            };
        }
    }
}
