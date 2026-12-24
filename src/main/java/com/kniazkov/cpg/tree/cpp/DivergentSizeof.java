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
import com.kniazkov.cpg.tree.ErrorExpression;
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

/** A shorter type-id prefix and a complete unary operand with a postfix suffix. */
public final class DivergentSizeof implements Expression, AlternativeNode {
    public static final Type TYPE = new Descriptor();
    public static final String POSTFIX_ERROR_CODE = "syntax.sizeofTypePostfix";
    private final Fragment fragment;
    private final ErrorExpression typeAlternative;
    private final Sizeof expressionAlternative;
    private final List<Node> typeNodes;
    private final List<Node> expressionNodes;
    private final List<Expression> alternatives;

    public DivergentSizeof(final Fragment fragment, final ErrorExpression typeAlternative, final Sizeof expressionAlternative) {
        if (!valid(fragment, typeAlternative, expressionAlternative)) {
            throw new IllegalArgumentException("Divergent sizeof requires a recovered type prefix and a full expression");
        }
        this.fragment = fragment;
        this.typeAlternative = typeAlternative;
        this.expressionAlternative = expressionAlternative;
        this.typeNodes = List.of(typeAlternative);
        this.expressionNodes = List.of(expressionAlternative);
        this.alternatives = List.of(typeAlternative, expressionAlternative);
    }

    private static boolean valid(final Fragment fragment, final ErrorExpression typeAlternative,
                                 final Sizeof expressionAlternative) {
        if (typeAlternative == null || expressionAlternative == null
            || !POSTFIX_ERROR_CODE.equals(typeAlternative.code()) || typeAlternative.parameters().isEmpty()
            || typeAlternative.children(Identifiers.ERROR_LOCATION).size() != 1
            || expressionAlternative.expression().isEmpty()
            || !Objects.equals(fragment, typeAlternative.fragment().orElse(null))
            || !Objects.equals(fragment, expressionAlternative.fragment().orElse(null))) return false;
        final var recovered = typeAlternative.children("recoveredArgument");
        if (recovered.size() != 1 || !(recovered.getFirst() instanceof Sizeof prefix)
            || prefix.typeId().flatMap(CppTypeId::typeIdentifier).isEmpty()) return false;
        // Physical macro ranges can coincide even when the logical token endpoints differ.
        final Fragment range = prefix.fragment().orElse(null);
        return fragment == null || range == null || fragment.source() != range.source()
            || fragment.begin().equals(range.begin()) && range.end().offset() <= fragment.end().offset();
    }

    public ErrorExpression typeAlternative() { return typeAlternative; }
    public Sizeof typePrefix() { return (Sizeof) typeAlternative.children("recoveredArgument").getFirst(); }
    public Sizeof expressionAlternative() { return expressionAlternative; }
    @Override public List<Expression> alternatives() { return alternatives; }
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
            .required(ErrorExpression.TYPE, Identifiers.TYPE_ALTERNATIVE)
            .required(Sizeof.TYPE, Identifiers.EXPRESSION_ALTERNATIVE).create();
        @Override public String name() { return Identifiers.CPP_DIVERGENT_SIZEOF; }
        @Override public Set<AbstractType> parents() { return PARENTS; }
        @Override public Set<ChildDescriptor> children() { return CHILDREN; }
        @Override public Builder builder() {
            return new Builder() {
                private Fragment fragment;
                private ErrorExpression typeAlternative;
                private Sizeof expressionAlternative;
                @Override public void setFragment(final Fragment value) { fragment = Objects.requireNonNull(value); }
                @Override public <T> boolean setProperty(final Property<T> key, final T value) { return false; }
                @Override public boolean setChildren(final String tag, final List<Node> nodes) {
                    if (nodes.size() != 1) return false;
                    if (Identifiers.TYPE_ALTERNATIVE.equals(tag) && nodes.getFirst() instanceof ErrorExpression error) {
                        typeAlternative = error;
                        return true;
                    }
                    if (Identifiers.EXPRESSION_ALTERNATIVE.equals(tag) && nodes.getFirst() instanceof Sizeof operand
                        && operand.expression().isPresent()) {
                        expressionAlternative = operand;
                        return true;
                    }
                    return false;
                }
                @Override public boolean valid() { return DivergentSizeof.valid(fragment, typeAlternative, expressionAlternative); }
                @Override public Node create() { return new DivergentSizeof(fragment, typeAlternative, expressionAlternative); }
            };
        }
    }
}
