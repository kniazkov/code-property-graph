/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.tree.cpp;

import com.kniazkov.cpg.tree.AbstractType;
import com.kniazkov.cpg.tree.Builder;
import com.kniazkov.cpg.tree.ChildDescriptor;
import com.kniazkov.cpg.tree.ErrorExpression;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.Grouping;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.NodeType;
import com.kniazkov.cpg.tree.Property;
import com.kniazkov.cpg.tree.Type;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** Independent placement-shaped syntax, never committed as allocation semantics. */
public final class PlacementNewCandidate implements Node {
    public static final Type TYPE = new Descriptor();
    public static final String UNSUPPORTED_CODE = "syntax.unsupportedPlacementNew";
    private final Fragment fragment;
    private final Grouping placement;
    private final CppTypeId target;
    private final ErrorExpression opaqueError;
    private final List<Node> placementNodes;
    private final List<Node> targetNodes;
    private final List<Node> initializerNodes;
    private final List<Node> errorNodes;

    public PlacementNewCandidate(final Fragment fragment, final Grouping placement, final CppTypeId target,
                                 final NewInitializer initializer, final ErrorExpression opaqueError) {
        if (!valid(placement, target, initializer, opaqueError)) {
            throw new IllegalArgumentException("Placement candidate requires actual groups and opaque recovery");
        }
        this.fragment = fragment;
        this.placement = placement;
        this.target = target;
        this.opaqueError = opaqueError;
        this.placementNodes = List.of(placement);
        this.targetNodes = List.of(target);
        this.initializerNodes = initializer == null ? List.of() : List.of(initializer);
        this.errorNodes = List.of(opaqueError);
    }

    private static boolean valid(final Grouping placement, final CppTypeId target, final NewInitializer initializer,
                                 final ErrorExpression opaqueError) {
        if (placement == null || target == null || opaqueError == null || opaqueError.parameters().isEmpty()
            || opaqueError.children(Identifiers.ERROR_LOCATION).size() != 1
            || !(UNSUPPORTED_CODE.equals(opaqueError.code())
                || initializer != null && AmbiguousNew.INVALID_INITIALIZER_CODE.equals(opaqueError.code()))) return false;
        final var recovered = opaqueError.children("recoveredArgument");
        return recovered.size() == 1 && recovered.getFirst() instanceof OpaquePlacementNew opaque
            && opaque.initializerGroup().isPresent() == (initializer != null)
            && Objects.equals(opaque.fragment(), opaqueError.fragment());
    }

    public Grouping placement() { return placement; }
    public CppTypeId target() { return target; }
    public Optional<NewInitializer> initializer() {
        return initializerNodes.isEmpty() ? Optional.empty() : Optional.of((NewInitializer) initializerNodes.getFirst());
    }
    public ErrorExpression opaqueError() { return opaqueError; }
    @Override public Type type() { return TYPE; }
    @Override public Optional<Fragment> fragment() { return Optional.ofNullable(fragment); }
    @Override public Map<Property<?>, Object> properties() { return Map.of(); }
    @Override public List<Node> children(final String tag) {
        return switch (tag) {
            case Identifiers.PLACEMENT_OPERAND -> placementNodes;
            case Identifiers.CPP_TYPE_ID -> targetNodes;
            case Identifiers.INITIALIZER -> initializerNodes;
            case Identifiers.OPAQUE_ERROR -> errorNodes;
            default -> List.of();
        };
    }

    private static final class Descriptor implements Type {
        private static final Set<AbstractType> PARENTS = Set.of(NodeType.INSTANCE);
        private static final Set<ChildDescriptor> CHILDREN = ChildDescriptor.builder()
            .required(Grouping.TYPE, Identifiers.PLACEMENT_OPERAND)
            .required(CppTypeId.TYPE, Identifiers.CPP_TYPE_ID)
            .optional(NewInitializer.TYPE, Identifiers.INITIALIZER)
            .required(ErrorExpression.TYPE, Identifiers.OPAQUE_ERROR).create();
        @Override public String name() { return Identifiers.CPP_PLACEMENT_NEW_CANDIDATE; }
        @Override public Set<AbstractType> parents() { return PARENTS; }
        @Override public Set<ChildDescriptor> children() { return CHILDREN; }
        @Override public Builder builder() {
            return new Builder() {
                private Fragment fragment;
                private Grouping placement;
                private CppTypeId target;
                private NewInitializer initializer;
                private ErrorExpression opaqueError;
                @Override public void setFragment(final Fragment value) { fragment = Objects.requireNonNull(value); }
                @Override public <T> boolean setProperty(final Property<T> key, final T value) { return false; }
                @Override public boolean setChildren(final String tag, final List<Node> nodes) {
                    if (Identifiers.INITIALIZER.equals(tag) && nodes.isEmpty()) {
                        initializer = null;
                        return true;
                    }
                    if (nodes.size() != 1) return false;
                    final Node n = nodes.getFirst();
                    if (Identifiers.PLACEMENT_OPERAND.equals(tag) && n instanceof Grouping expression) {
                        placement = expression;
                        return true;
                    }
                    if (Identifiers.CPP_TYPE_ID.equals(tag) && n instanceof CppTypeId typeId) {
                        target = typeId;
                        return true;
                    }
                    if (Identifiers.INITIALIZER.equals(tag) && n instanceof NewInitializer value) {
                        initializer = value;
                        return true;
                    }
                    if (Identifiers.OPAQUE_ERROR.equals(tag) && n instanceof ErrorExpression error) {
                        opaqueError = error;
                        return true;
                    }
                    return false;
                }
                @Override public boolean valid() { return PlacementNewCandidate.valid(placement, target, initializer, opaqueError); }
                @Override public Node create() { return new PlacementNewCandidate(fragment, placement, target, initializer, opaqueError); }
            };
        }
    }
}
