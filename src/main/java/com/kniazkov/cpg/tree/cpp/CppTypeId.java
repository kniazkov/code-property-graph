/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.tree.cpp;

import com.kniazkov.cpg.tree.AbstractType;
import com.kniazkov.cpg.tree.Builder;
import com.kniazkov.cpg.tree.ChildDescriptor;
import com.kniazkov.cpg.tree.CvQualifiers;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.Identifier;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.NodeType;
import com.kniazkov.cpg.tree.ParameterDeclarator;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Property;
import com.kniazkov.cpg.tree.Type;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** A written C++ type-id with an optional abstract declarator and no declared entity. */
public final class CppTypeId implements Node {
    public static final Type TYPE = new Descriptor();
    private final Fragment fragment;
    private final String typeName;
    private final String spelling;
    private final CvQualifiers qualifiers;
    private final List<Node> declaratorNodes;
    private final List<Node> typeIdentifierNodes;
    private final Map<Property<?>, Object> properties;

    public CppTypeId(final Fragment fragment, final String typeName, final String spelling,
                     final CvQualifiers qualifiers, final ParameterDeclarator declarator) {
        this(fragment, typeName, spelling, qualifiers, declarator, null);
    }

    /** The named base has its own actual token, not an invented declarator name. */
    public CppTypeId(final Fragment fragment, final String typeName, final String spelling,
                     final CvQualifiers qualifiers, final ParameterDeclarator declarator, final Identifier typeIdentifier) {
        this.fragment = fragment;
        this.typeName = Objects.requireNonNull(typeName, "typeName");
        this.spelling = Objects.requireNonNull(spelling, "spelling");
        this.qualifiers = Objects.requireNonNull(qualifiers, "qualifiers");
        if (typeName.isEmpty()) {
            throw new IllegalArgumentException("A type-id requires a base type");
        }
        if (typeIdentifier != null && !typeName.equals(typeIdentifier.name())) {
            throw new IllegalArgumentException("Type-id identifier disagrees with the base name");
        }
        this.declaratorNodes = declarator == null ? List.of() : List.of(declarator);
        this.typeIdentifierNodes = typeIdentifier == null ? List.of() : List.of(typeIdentifier);
        final Map<Property<?>, Object> values = new HashMap<>();
        values.put(Properties.TYPE_NAME, typeName);
        if (!typeName.equals(spelling)) {
            values.put(Properties.TYPE_SPELLING, spelling);
        }
        if (qualifiers.isConst()) {
            values.put(Properties.CONST, true);
        }
        if (qualifiers.isVolatile()) {
            values.put(Properties.VOLATILE, true);
        }
        this.properties = Map.copyOf(values);
    }

    public String typeName() { return typeName; }
    public String spelling() { return spelling; }
    /** Absent for fundamental types and historical nodes that carry only spelling. */
    public Optional<Identifier> typeIdentifier() {
        return typeIdentifierNodes.isEmpty() ? Optional.empty() : Optional.of((Identifier) typeIdentifierNodes.getFirst());
    }
    public CvQualifiers baseQualifiers() { return qualifiers; }
    public Optional<ParameterDeclarator> declarator() {
        return declaratorNodes.isEmpty() ? Optional.empty() : Optional.of((ParameterDeclarator) declaratorNodes.getFirst());
    }
    @Override public Type type() { return TYPE; }
    @Override public Optional<Fragment> fragment() { return Optional.ofNullable(fragment); }
    @Override public Map<Property<?>, Object> properties() { return properties; }
    @Override public List<Node> children(final String tag) {
        return Identifiers.TYPE_IDENTIFIER.equals(tag) ? typeIdentifierNodes
            : Identifiers.PARAMETER_DECLARATOR.equals(tag) ? declaratorNodes : List.of();
    }

    private static final class Descriptor implements Type {
        private static final Set<AbstractType> PARENTS = Set.of(NodeType.INSTANCE);
        private static final Set<Property<?>> PROPERTIES = Set.of(Properties.TYPE_NAME, Properties.TYPE_SPELLING, Properties.CONST, Properties.VOLATILE);
        private static final Set<ChildDescriptor> CHILDREN = ChildDescriptor.builder()
            .optional(ParameterDeclarator.TYPE, Identifiers.PARAMETER_DECLARATOR)
            .optional(Identifier.TYPE, Identifiers.TYPE_IDENTIFIER).create();

        @Override public String name() { return Identifiers.CPP_TYPE_ID; }
        @Override public Set<AbstractType> parents() { return PARENTS; }
        @Override public Set<Property<?>> properties() { return PROPERTIES; }
        @Override public Set<ChildDescriptor> children() { return CHILDREN; }
        @Override public Builder builder() {
            return new Builder() {
                private Fragment fragment;
                private String name;
                private String spelling;
                private boolean constant;
                private boolean volatileQualified;
                private ParameterDeclarator declarator;
                private Identifier typeIdentifier;
                @Override public void setFragment(final Fragment value) { fragment = Objects.requireNonNull(value); }
                @Override public <T> boolean setProperty(final Property<T> key, final T value) {
                    if (Properties.TYPE_NAME.equals(key) && value instanceof String text) {
                        name = text;
                        return true;
                    }
                    if (Properties.TYPE_SPELLING.equals(key) && value instanceof String text) {
                        spelling = text;
                        return true;
                    }
                    if (Properties.CONST.equals(key) && value instanceof Boolean flag) {
                        constant = flag;
                        return true;
                    }
                    if (Properties.VOLATILE.equals(key) && value instanceof Boolean flag) {
                        volatileQualified = flag;
                        return true;
                    }
                    return false;
                }
                @Override public boolean setChildren(final String tag, final List<Node> nodes) {
                    if (Identifiers.TYPE_IDENTIFIER.equals(tag)) {
                        if (nodes.isEmpty()) {
                            typeIdentifier = null;
                            return true;
                        }
                        if (nodes.size() == 1 && nodes.getFirst() instanceof Identifier identifier) {
                            typeIdentifier = identifier;
                            return true;
                        }
                        return false;
                    }
                    if (!Identifiers.PARAMETER_DECLARATOR.equals(tag)) {
                        return false;
                    }
                    if (nodes.isEmpty()) {
                        declarator = null;
                        return true;
                    }
                    if (nodes.size() != 1 || !(nodes.getFirst() instanceof ParameterDeclarator shape)) {
                        return false;
                    }
                    declarator = shape;
                    return true;
                }
                @Override public boolean valid() { return name != null && !name.isEmpty() && (typeIdentifier == null || name.equals(typeIdentifier.name())); }
                @Override public Node create() {
                    return new CppTypeId(fragment, name, spelling == null ? name : spelling,
                        CvQualifiers.of(constant, volatileQualified), declarator, typeIdentifier);
                }
            };
        }
    }
}
