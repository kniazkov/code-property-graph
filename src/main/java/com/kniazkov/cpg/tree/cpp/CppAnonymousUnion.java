/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree.cpp;

import com.kniazkov.cpg.tree.AbstractType;
import com.kniazkov.cpg.tree.Builder;
import com.kniazkov.cpg.tree.ChildDescriptor;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.DeclarationOccurrenceType;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.FunctionSuffix;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.NodeType;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Property;
import com.kniazkov.cpg.tree.ReferenceSpecifier;
import com.kniazkov.cpg.tree.StorageClass;
import com.kniazkov.cpg.tree.Type;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** The standalone global static anonymous-union syntax, without a synthetic name or type. */
public final class CppAnonymousUnion implements Node {

    public static final Type TYPE = new Descriptor();

    private static final Map<Property<?>, Object> WRITTEN = Map.of(
        Properties.CLASS_KEY, CppClass.Key.UNION.spelling(), Properties.STORAGE_CLASS, StorageClass.STATIC.name());

    private final Fragment fragment;
    private final List<Node> members;

    /** Retains the written, ordered public data-member declarations and explicit public labels. */
    public CppAnonymousUnion(final Fragment fragment, final List<? extends Node> members) {
        this.fragment = fragment;
        this.members = List.copyOf(members);
        if (!this.members.stream().allMatch(CppAnonymousUnion::supportedMember)) {
            throw new IllegalArgumentException("Unsupported anonymous union member");
        }
    }

    /** A syntax-only boundary: no implicit label or object name is manufactured. */
    public AccessLabel.Visibility defaultVisibility() { return AccessLabel.Visibility.PUBLIC; }

    public CppClass.Key key() { return CppClass.Key.UNION; }

    public StorageClass storageClass() { return StorageClass.STATIC; }

    public List<Node> members() { return members; }

    /** The supported data-member subset is not a proof of general union legality or layout. */
    public static boolean supportedMember(final Node node) {
        if (node instanceof AccessLabel label) return label.visibility() == AccessLabel.Visibility.PUBLIC;
        if (!(node instanceof Declaration declaration) || declaration.isTypedef() || declaration.storageClass().isPresent()
            || declaration.initDeclarators().size() != declaration.declarators().size()) return false;
        return declaration.declarators().stream().allMatch(item -> item.initializer().isEmpty()
            && item.modifiers().stream().noneMatch(modifier -> modifier instanceof FunctionSuffix || modifier instanceof ReferenceSpecifier));
    }

    @Override public Type type() { return TYPE; }
    @Override public Optional<Fragment> fragment() { return Optional.ofNullable(fragment); }
    @Override public Map<Property<?>, Object> properties() { return WRITTEN; }
    @Override public List<Node> children(final String tag) {
        return Identifiers.MEMBER.equals(tag) ? members : List.of();
    }

    private static final class Descriptor implements Type {
        private static final Set<AbstractType> PARENTS = Set.of(DeclarationOccurrenceType.INSTANCE);
        private static final Set<Property<?>> KEYS = Set.of(Properties.CLASS_KEY, Properties.STORAGE_CLASS);
        private static final Set<ChildDescriptor> CHILDREN = ChildDescriptor.builder()
            .list(NodeType.INSTANCE, Identifiers.MEMBER).create();

        @Override public String name() { return Identifiers.CPP_ANONYMOUS_UNION; }
        @Override public Set<AbstractType> parents() { return PARENTS; }
        @Override public Set<Property<?>> properties() { return KEYS; }
        @Override public Set<ChildDescriptor> children() { return CHILDREN; }
        @Override public Builder builder() {
            return new Builder() {
                private Fragment fragment;
                private boolean key, storage;
                private List<Node> members = List.of();

                @Override public void setFragment(final Fragment value) {
                    fragment = Objects.requireNonNull(value, "fragment");
                }

                @Override public <T> boolean setProperty(final Property<T> property, final T value) {
                    if (Properties.CLASS_KEY.equals(property) && CppClass.Key.UNION.spelling().equals(value)) {
                        key = true;
                        return true;
                    }
                    if (Properties.STORAGE_CLASS.equals(property) && StorageClass.STATIC.name().equals(value)) {
                        storage = true;
                        return true;
                    }
                    return false;
                }

                @Override public boolean setChildren(final String tag, final List<Node> nodes) {
                    if (!Identifiers.MEMBER.equals(tag) || !nodes.stream().allMatch(CppAnonymousUnion::supportedMember)) return false;
                    members = List.copyOf(nodes);
                    return true;
                }

                @Override public boolean valid() { return key && storage; }
                @Override public Node create() {
                    if (!valid()) throw new IllegalStateException("Anonymous union requires its written key and static storage");
                    return new CppAnonymousUnion(fragment, members);
                }
            };
        }
    }
}
