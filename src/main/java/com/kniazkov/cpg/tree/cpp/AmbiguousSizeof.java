/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.tree.cpp;

import com.kniazkov.cpg.tree.AbstractType;
import com.kniazkov.cpg.tree.AlternativeNode;
import com.kniazkov.cpg.tree.Builder;
import com.kniazkov.cpg.tree.ChildDescriptor;
import com.kniazkov.cpg.tree.Expression;
import com.kniazkov.cpg.tree.ExpressionType;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Property;
import com.kniazkov.cpg.tree.Type;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** Two independent parses of one sizeof occurrence, pending contextual name classification. */
public final class AmbiguousSizeof implements Expression, AlternativeNode {
    public static final Type TYPE = new Descriptor();
    private final Fragment fragment;
    private final Sizeof typeAlternative;
    private final Sizeof expressionAlternative;
    private final List<Node> typeNodes;
    private final List<Node> expressionNodes;
    private final List<Sizeof> alternatives;

    public AmbiguousSizeof(final Fragment fragment, final Sizeof typeAlternative, final Sizeof expressionAlternative) {
        if (!valid(fragment, typeAlternative, expressionAlternative)) {
            throw new IllegalArgumentException("sizeof alternatives require matching ranges and distinct operand forms");
        }
        this.fragment = fragment;
        this.typeAlternative = typeAlternative;
        this.expressionAlternative = expressionAlternative;
        this.typeNodes = List.of(typeAlternative);
        this.expressionNodes = List.of(expressionAlternative);
        this.alternatives = List.of(typeAlternative, expressionAlternative);
    }

    private static boolean valid(final Fragment fragment, final Sizeof typeAlternative, final Sizeof expressionAlternative) {
        return typeAlternative != null && expressionAlternative != null
            && typeAlternative.typeId().flatMap(CppTypeId::typeIdentifier).isPresent()
            && expressionAlternative.expression().isPresent()
            && Objects.equals(fragment, typeAlternative.fragment().orElse(null))
            && Objects.equals(fragment, expressionAlternative.fragment().orElse(null));
    }

    public Sizeof typeAlternative() { return typeAlternative; }
    public Sizeof expressionAlternative() { return expressionAlternative; }
    @Override public List<Sizeof> alternatives() { return alternatives; }
    @Override public Type type() { return TYPE; }
    @Override public Optional<Fragment> fragment() { return Optional.ofNullable(fragment); }
    @Override public Map<Property<?>, Object> properties() { return Map.of(); }
    @Override public List<Node> children(final String tag) {
        if (Identifiers.TYPE_ALTERNATIVE.equals(tag)) return typeNodes;
        if (Identifiers.EXPRESSION_ALTERNATIVE.equals(tag)) return expressionNodes;
        return List.of();
    }

    private static final class Descriptor implements Type {
        private static final Set<AbstractType> PARENTS = Set.of(ExpressionType.INSTANCE);
        private static final Set<ChildDescriptor> CHILDREN = ChildDescriptor.builder()
            .required(Sizeof.TYPE, Identifiers.TYPE_ALTERNATIVE)
            .required(Sizeof.TYPE, Identifiers.EXPRESSION_ALTERNATIVE).create();
        @Override public String name() { return Identifiers.CPP_AMBIGUOUS_SIZEOF; }
        @Override public Set<AbstractType> parents() { return PARENTS; }
        @Override public Set<ChildDescriptor> children() { return CHILDREN; }
        @Override public Builder builder() {
            return new Builder() {
                private Fragment fragment;
                private Sizeof typeAlternative;
                private Sizeof expressionAlternative;
                @Override public void setFragment(final Fragment value) { fragment = Objects.requireNonNull(value); }
                @Override public <T> boolean setProperty(final Property<T> key, final T value) { return false; }
                @Override public boolean setChildren(final String tag, final List<Node> nodes) {
                    if (nodes.size() != 1 || !(nodes.getFirst() instanceof Sizeof operand)) return false;
                    if (Identifiers.TYPE_ALTERNATIVE.equals(tag) && operand.typeId().isPresent()) {
                        typeAlternative = operand;
                        return true;
                    }
                    if (Identifiers.EXPRESSION_ALTERNATIVE.equals(tag) && operand.expression().isPresent()) {
                        expressionAlternative = operand;
                        return true;
                    }
                    return false;
                }
                @Override public boolean valid() { return AmbiguousSizeof.valid(fragment, typeAlternative, expressionAlternative); }
                @Override public Node create() { return new AmbiguousSizeof(fragment, typeAlternative, expressionAlternative); }
            };
        }
    }
}
