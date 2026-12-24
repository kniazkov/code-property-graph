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

/** Independent explicit-type and placement-shaped parses awaiting contextual category proof. */
public final class AmbiguousNew implements Expression, AlternativeNode {
    public static final Type TYPE = new Descriptor();
    public static final String INVALID_INITIALIZER_CODE = "syntax.invalidNewInitializer";
    public static final String TYPE_POSTFIX_CODE = "syntax.newTypePostfix";
    private final Fragment fragment;
    private final Expression typeAlternative;
    private final PlacementNewCandidate placementAlternative;
    private final List<Node> typeNodes;
    private final List<Node> placementNodes;
    private final List<Node> alternatives;

    public AmbiguousNew(final Fragment fragment, final Expression typeAlternative,
                        final PlacementNewCandidate placementAlternative) {
        if (!valid(fragment, typeAlternative, placementAlternative)) {
            throw new IllegalArgumentException("new alternatives require a named type prefix and actual placement candidate");
        }
        this.fragment = fragment;
        this.typeAlternative = typeAlternative;
        this.placementAlternative = placementAlternative;
        this.typeNodes = List.of(typeAlternative);
        this.placementNodes = List.of(placementAlternative);
        this.alternatives = List.of(typeAlternative, placementAlternative);
    }

    private static NewExpression prefix(final Expression expression) {
        if (expression instanceof NewExpression value && value.initializer().isPresent()) return value;
        if (expression instanceof ErrorExpression error
            && (INVALID_INITIALIZER_CODE.equals(error.code()) || TYPE_POSTFIX_CODE.equals(error.code()))
            && error.children(Identifiers.ERROR_LOCATION).size() == 1 && !error.parameters().isEmpty()) {
            final var recovered = error.children("recoveredArgument");
            if (recovered.size() == 1 && recovered.getFirst() instanceof NewExpression value
                && value.initializer().isPresent() == TYPE_POSTFIX_CODE.equals(error.code())) return value;
        }
        return null;
    }

    private static boolean valid(final Fragment fragment, final Expression typeAlternative,
                                 final PlacementNewCandidate placementAlternative) {
        final NewExpression prefix = prefix(typeAlternative);
        return prefix != null && prefix.target().typeIdentifier().isPresent() && placementAlternative != null
            && Objects.equals(fragment, typeAlternative.fragment().orElse(null))
            && Objects.equals(fragment, placementAlternative.opaqueError().fragment().orElse(null));
    }

    public Expression typeAlternative() { return typeAlternative; }
    public NewExpression typePrefix() { return prefix(typeAlternative); }
    public PlacementNewCandidate placementAlternative() { return placementAlternative; }
    @Override public List<Node> alternatives() { return alternatives; }
    @Override public Type type() { return TYPE; }
    @Override public Optional<Fragment> fragment() { return Optional.ofNullable(fragment); }
    @Override public Map<Property<?>, Object> properties() { return Map.of(); }
    @Override public List<Node> children(final String tag) {
        if (Identifiers.TYPE_ALTERNATIVE.equals(tag)) return typeNodes;
        if (Identifiers.PLACEMENT_ALTERNATIVE.equals(tag)) return placementNodes;
        return List.of();
    }

    private static final class Descriptor implements Type {
        private static final Set<AbstractType> PARENTS = Set.of(ExpressionType.INSTANCE);
        private static final Set<ChildDescriptor> CHILDREN = ChildDescriptor.builder()
            .required(ExpressionType.INSTANCE, Identifiers.TYPE_ALTERNATIVE)
            .required(PlacementNewCandidate.TYPE, Identifiers.PLACEMENT_ALTERNATIVE).create();
        @Override public String name() { return Identifiers.CPP_AMBIGUOUS_NEW; }
        @Override public Set<AbstractType> parents() { return PARENTS; }
        @Override public Set<ChildDescriptor> children() { return CHILDREN; }
        @Override public Builder builder() {
            return new Builder() {
                private Fragment fragment;
                private Expression typeAlternative;
                private PlacementNewCandidate placementAlternative;
                @Override public void setFragment(final Fragment value) { fragment = Objects.requireNonNull(value); }
                @Override public <T> boolean setProperty(final Property<T> key, final T value) { return false; }
                @Override public boolean setChildren(final String tag, final List<Node> nodes) {
                    if (nodes.size() != 1) return false;
                    if (Identifiers.TYPE_ALTERNATIVE.equals(tag) && nodes.getFirst() instanceof Expression expression
                        && prefix(expression) != null) {
                        typeAlternative = expression;
                        return true;
                    }
                    if (Identifiers.PLACEMENT_ALTERNATIVE.equals(tag) && nodes.getFirst() instanceof PlacementNewCandidate candidate) {
                        placementAlternative = candidate;
                        return true;
                    }
                    return false;
                }
                @Override public boolean valid() { return AmbiguousNew.valid(fragment, typeAlternative, placementAlternative); }
                @Override public Node create() { return new AmbiguousNew(fragment, typeAlternative, placementAlternative); }
            };
        }
    }
}
