/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.tree;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Two actual parses of a parenthesized identifier, neither a committed declaration nor a computed type. */
public final class AmbiguousParameter extends Parameter implements AlternativeNode {
    public static final Type TYPE = new Descriptor();
    private final Parameter typeAlternative;
    private final Parameter nameAlternative;
    private final List<Parameter> alternatives;

    public AmbiguousParameter(final Fragment fragment, final Parameter typeAlternative, final Parameter nameAlternative) {
        // The positional parameter slot is real; the name and declarator
        // are not committed. The superclass holds only their shared base.
        super(fragment, nameAlternative.typeName(), nameAlternative.typeName(), null);
        if (!valid(fragment,typeAlternative,nameAlternative)) {
            throw new IllegalArgumentException("Inconsistent parenthesized parameter alternatives");
        }
        this.typeAlternative = typeAlternative;
        this.nameAlternative = nameAlternative;
        this.alternatives = List.of(typeAlternative,nameAlternative);
    }

    private static boolean valid(final Fragment range, final Parameter typed, final Parameter named) {
        if (typed == null || named == null || typed == named || typed instanceof AmbiguousParameter
            || named instanceof AmbiguousParameter || typed.name().isPresent() || named.name().isEmpty()
            || named.isParenthesizedNameProved() || !typed.typeName().equals(named.typeName())
            || !Objects.equals(range,typed.fragment().orElse(null)) || !Objects.equals(range,named.fragment().orElse(null))
            || !groupedName(named.name().orElse(null),named.declarator().orElse(null))
            || NameOrder.from(named).ordinal() == null
            || typed.structuralBaseQualifiers() != named.structuralBaseQualifiers()
            || !typed.storageClass().equals(named.storageClass())
            || typed.defaultArgument().isPresent() != named.defaultArgument().isPresent()
            || typed.defaultArgument().isPresent() && (typed.defaultArgument().orElseThrow() == named.defaultArgument().orElseThrow()
                || !typed.defaultArgument().orElseThrow().fragment().equals(named.defaultArgument().orElseThrow().fragment()))) return false;
        final var suffixes = typed.declarator().stream().flatMap(shape -> shape.modifiers().stream())
            .filter(FunctionSuffix.class::isInstance).map(FunctionSuffix.class::cast).toList();
        if (suffixes.size() != 1 || suffixes.getFirst().parameters().size() != 1) return false;
        final var inner = suffixes.getFirst().parameters().getFirst();
        return inner.name().isEmpty() && inner.typeIdentifier().filter(id ->
            id.name().equals(named.name().orElseThrow()) && Objects.equals(NameOrder.from(id).ordinal(),NameOrder.from(named).ordinal())
        ).isPresent();
    }

    public Parameter typeAlternative() { return typeAlternative; }
    public Parameter nameAlternative() { return nameAlternative; }
    public String ambiguousName() { return nameAlternative.name().orElseThrow(); }
    @Override public List<Parameter> alternatives() { return alternatives; }
    @Override public Type type() { return TYPE; }
    @Override public Map<Property<?>, Object> properties() { return Map.of(); }
    @Override public List<Node> children(final String tag) {
        if (Identifiers.TYPE_ALTERNATIVE.equals(tag)) return List.of(typeAlternative);
        if (Identifiers.NAME_ALTERNATIVE.equals(tag)) return List.of(nameAlternative);
        return List.of();
    }

    private static final class Descriptor implements Type {
        private static final Set<ChildDescriptor> CHILDREN = ChildDescriptor.builder()
            .required(Parameter.TYPE, Identifiers.TYPE_ALTERNATIVE)
            .required(Parameter.TYPE, Identifiers.NAME_ALTERNATIVE).create();
        @Override public String name() { return Identifiers.CPP_AMBIGUOUS_PARAMETER; }
        @Override public Set<AbstractType> parents() { return Set.of(Parameter.TYPE); }
        @Override public Set<ChildDescriptor> children() { return CHILDREN; }
        @Override public Builder builder() {
            return new Builder() {
                private Fragment fragment;
                private Parameter typed;
                private Parameter named;
                @Override public void setFragment(final Fragment value) { fragment = Objects.requireNonNull(value); }
                @Override public <T> boolean setProperty(final Property<T> key, final T value) { return false; }
                @Override public boolean setChildren(final String tag, final List<Node> nodes) {
                    if (nodes.size() != 1 || !(nodes.getFirst() instanceof Parameter param)) return false;
                    if (Identifiers.TYPE_ALTERNATIVE.equals(tag)) typed = param;
                    else if (Identifiers.NAME_ALTERNATIVE.equals(tag)) named = param;
                    else return false;
                    return true;
                }
                @Override public boolean valid() { return AmbiguousParameter.valid(fragment,typed,named); }
                @Override public Node create() {
                    if (!valid()) throw new IllegalStateException("Missing parenthesized parameter alternatives");
                    return new AmbiguousParameter(fragment,typed,named);
                }
            };
        }
    }
}
