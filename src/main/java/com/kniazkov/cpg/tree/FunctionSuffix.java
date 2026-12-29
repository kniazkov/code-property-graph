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

/** The written parenthesized parameter clause, independent of a computed function type. */
public final class FunctionSuffix implements DeclaratorSuffix {
    public static final Type TYPE = new Descriptor();

    private final Fragment fragment;
    private final List<Parameter> parameters;
    private final List<Node> parameterNodes;
    private final List<Node> voidNodes;
    private final List<Node> ellipsisNodes;

    public FunctionSuffix(final Fragment fragment, final List<Parameter> parameters,
                          final VoidParameterClause writtenVoid, final Ellipsis ellipsis) {
        this.fragment = fragment;
        this.parameters = List.copyOf(parameters);
        if (!validShape(this.parameters, writtenVoid, ellipsis)) {
            throw new IllegalArgumentException("Inconsistent function parameter clause");
        }
        parameterNodes = List.copyOf(this.parameters);
        voidNodes = writtenVoid == null ? List.of() : List.of(writtenVoid);
        ellipsisNodes = ellipsis == null ? List.of() : List.of(ellipsis);
    }

    private static boolean validShape(final List<Parameter> parameters,
                                      final VoidParameterClause writtenVoid, final Ellipsis ellipsis) {
        return (writtenVoid == null || parameters.isEmpty() && ellipsis == null)
            && (ellipsis == null || !ellipsis.precededByComma() || !parameters.isEmpty());
    }

    public List<Parameter> parameters() { return parameters; }
    public Optional<VoidParameterClause> writtenVoid() {
        return voidNodes.isEmpty() ? Optional.empty() : Optional.of((VoidParameterClause) voidNodes.getFirst());
    }
    public Optional<Ellipsis> ellipsis() {
        return ellipsisNodes.isEmpty() ? Optional.empty() : Optional.of((Ellipsis) ellipsisNodes.getFirst());
    }

    @Override public Type type() { return TYPE; }
    @Override public Optional<Fragment> fragment() { return Optional.ofNullable(fragment); }
    @Override public Map<Property<?>, Object> properties() { return Map.of(); }
    @Override public List<Node> children(final String tag) {
        return switch (tag) {
            case Identifiers.PARAMETER -> parameterNodes;
            case Identifiers.VOID_PARAMETER_CLAUSE -> voidNodes;
            case Identifiers.ELLIPSIS -> ellipsisNodes;
            case null, default -> List.of();
        };
    }

    private static final class Descriptor implements Type {
        private static final Set<AbstractType> PARENTS = Set.of(DeclaratorSuffixType.INSTANCE);
        private static final Set<ChildDescriptor> CHILDREN = ChildDescriptor.builder()
            .list(Parameter.TYPE, Identifiers.PARAMETER)
            .optional(VoidParameterClause.TYPE, Identifiers.VOID_PARAMETER_CLAUSE)
            .optional(Ellipsis.TYPE, Identifiers.ELLIPSIS).create();
        @Override public String name() { return Identifiers.FUNCTION_SUFFIX; }
        @Override public Set<AbstractType> parents() { return PARENTS; }
        @Override public Set<ChildDescriptor> children() { return CHILDREN; }
        @Override public Builder builder() {
            return new Builder() {
                private Fragment fragment;
                private List<Parameter> parameters = List.of();
                private VoidParameterClause writtenVoid;
                private Ellipsis ellipsis;
                @Override public void setFragment(final Fragment value) { fragment = Objects.requireNonNull(value); }
                @Override public <T> boolean setProperty(final Property<T> key, final T value) { return false; }
                @Override public boolean setChildren(final String tag, final List<Node> nodes) {
                    if (Identifiers.PARAMETER.equals(tag) && nodes.stream().allMatch(Parameter.class::isInstance)) {
                        parameters = nodes.stream().map(Parameter.class::cast).toList();
                    } else if (Identifiers.VOID_PARAMETER_CLAUSE.equals(tag)
                        && (nodes.isEmpty() || nodes.size() == 1 && nodes.getFirst() instanceof VoidParameterClause)) {
                        writtenVoid = nodes.isEmpty() ? null : (VoidParameterClause) nodes.getFirst();
                    } else if (Identifiers.ELLIPSIS.equals(tag)
                        && (nodes.isEmpty() || nodes.size() == 1 && nodes.getFirst() instanceof Ellipsis)) {
                        ellipsis = nodes.isEmpty() ? null : (Ellipsis) nodes.getFirst();
                    } else {
                        return false;
                    }
                    return true;
                }
                @Override public boolean valid() { return validShape(parameters, writtenVoid, ellipsis); }
                @Override public Node create() { return new FunctionSuffix(fragment, parameters, writtenVoid, ellipsis); }
            };
        }
    }
}
