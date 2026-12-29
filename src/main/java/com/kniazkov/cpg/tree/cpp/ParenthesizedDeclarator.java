/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree.cpp;

import com.kniazkov.cpg.tree.AbstractType;
import com.kniazkov.cpg.tree.ArraySpecifier;
import com.kniazkov.cpg.tree.Builder;
import com.kniazkov.cpg.tree.ChildDescriptor;
import com.kniazkov.cpg.tree.DeclaratorOperator;
import com.kniazkov.cpg.tree.DeclaratorOperators;
import com.kniazkov.cpg.tree.DeclaratorSuffix;
import com.kniazkov.cpg.tree.DeclaratorSuffixes;
import com.kniazkov.cpg.tree.DeclaratorSuffixType;
import com.kniazkov.cpg.tree.DeclaratorOperatorType;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.NodeType;
import com.kniazkov.cpg.tree.PointerSpecifier;
import com.kniazkov.cpg.tree.Property;
import com.kniazkov.cpg.tree.Type;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** One explicit grouping of a direct declarator, not a separate declared entity. */
public final class ParenthesizedDeclarator implements Node {
    public static final Type TYPE = new Descriptor();

    private final Fragment fragment;
    private final DeclaratorOperators local;
    private final List<Node> groupNodes;
    private final DeclaratorSuffixes localSuffixes;

    public ParenthesizedDeclarator(final Fragment fragment, final List<? extends DeclaratorOperator> operators,
                                   final ParenthesizedDeclarator group) {
        this(fragment, operators, group, List.of());
    }

    public ParenthesizedDeclarator(final Fragment fragment, final List<? extends DeclaratorOperator> operators,
                                   final ParenthesizedDeclarator group, final List<? extends DeclaratorSuffix> suffixes) {
        this.fragment = fragment;
        this.local = new DeclaratorOperators(operators);
        this.groupNodes = group == null ? List.of() : List.of(group);
        this.localSuffixes = new DeclaratorSuffixes(suffixes);
    }

    /** Pointer occurrences directly inside this pair of parentheses. */
    public List<PointerSpecifier> pointers() { return local.pointers(); }

    /** All prefix operators directly inside this pair of parentheses. */
    public List<DeclaratorOperator> operators() { return local.operators(); }

    /** Direct array suffixes within these parentheses, in written order. */
    public List<ArraySpecifier> arrays() { return localSuffixes.arrays(); }

    /** All direct suffixes at this level, in written order. */
    public List<DeclaratorSuffix> suffixes() { return localSuffixes.suffixes(); }

    /** The next grouping towards the single declarator-id, if any. */
    public Optional<ParenthesizedDeclarator> group() {
        return groupNodes.isEmpty() ? Optional.empty() : Optional.of((ParenthesizedDeclarator) groupNodes.getFirst());
    }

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
        // Use this descriptor, not the still-initializing static TYPE, for recursion.
        private final Set<ChildDescriptor> children = ChildDescriptor.builder()
            .list(PointerSpecifier.TYPE, Identifiers.POINTER)
            .list(DeclaratorOperatorType.INSTANCE, Identifiers.DECLARATOR_OPERATOR)
            .optional(this, Identifiers.CPP_PARENTHESIZED_DECLARATOR)
            .list(ArraySpecifier.TYPE, Identifiers.ARRAY_SPECIFIER)
            .list(DeclaratorSuffixType.INSTANCE, Identifiers.DECLARATOR_SUFFIX).create();

        @Override public String name() { return Identifiers.CPP_PARENTHESIZED_DECLARATOR; }
        @Override public Set<AbstractType> parents() { return PARENTS; }
        @Override public Set<ChildDescriptor> children() { return children; }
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
                @Override public boolean valid() { return true; }
                @Override public Node create() { return new ParenthesizedDeclarator(fragment, operators.create(), group, suffixes.create()); }
            };
        }
    }
}
