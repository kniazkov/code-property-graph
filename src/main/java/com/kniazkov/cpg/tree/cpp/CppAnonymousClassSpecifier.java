/*
 * Copyright 2027 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.tree.cpp;

import com.kniazkov.cpg.tree.AbstractType;
import com.kniazkov.cpg.tree.Builder;
import com.kniazkov.cpg.tree.ChildDescriptor;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.FunctionSuffix;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.NodeType;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Property;
import com.kniazkov.cpg.tree.Type;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** A written unnamed class-specifier in a declaration, not a standalone anonymous union. */
public final class CppAnonymousClassSpecifier implements Node {

    public static final Type TYPE = new Descriptor();

    private final Fragment fragment;
    private final CppClass.Key key;
    private final List<Node> members;

    /** Retains the actual class-key and complete supported body without a synthetic name. */
    public CppAnonymousClassSpecifier(final Fragment fragment, final CppClass.Key key,
                                      final List<? extends Node> members) {
        this.fragment=fragment;
        this.key=Objects.requireNonNull(key,"key");
        this.members=List.copyOf(members);
        if (!this.members.stream().allMatch(CppAnonymousClassSpecifier::supportedMember)) {
            throw new IllegalArgumentException("Unsupported unnamed class member");
        }
    }

    public CppClass.Key key() { return key; }

    public AccessLabel.Visibility defaultVisibility() {
        return key==CppClass.Key.CLASS ? AccessLabel.Visibility.PRIVATE : AccessLabel.Visibility.PUBLIC;
    }

    public List<Node> members() { return members; }

    /** The initial grammar retains data members and explicit access transitions, not methods or nested definitions. */
    public static boolean supportedMember(final Node node) {
        if (node instanceof AccessLabel) return true;
        if (!(node instanceof Declaration group) || group.isTypedef() || group.storageClass().isPresent()
            || group.inlineClassSpecifier().isPresent() || group.initDeclarators().size()!=group.declarators().size()
            || group.declarators().isEmpty()) return false;
        return group.declarators().stream().allMatch(item->item.initializer().isEmpty()
            && item.modifiers().stream().noneMatch(FunctionSuffix.class::isInstance));
    }

    @Override public Type type() { return TYPE; }

    @Override public Optional<Fragment> fragment() { return Optional.ofNullable(fragment); }

    @Override public Map<Property<?>,Object> properties() { return Map.of(Properties.CLASS_KEY,key.spelling()); }

    @Override public List<Node> children(final String tag) {
        return Identifiers.MEMBER.equals(tag) ? members : List.of();
    }

    private static final class Descriptor implements Type {
        private static final Set<AbstractType> PARENTS=Set.of(CppClassSpecifierType.INSTANCE);
        private static final Set<Property<?>> KEYS=Set.of(Properties.CLASS_KEY);
        private static final Set<ChildDescriptor> CHILDREN=ChildDescriptor.builder()
            .list(NodeType.INSTANCE,Identifiers.MEMBER).create();

        @Override public String name() { return Identifiers.CPP_ANONYMOUS_CLASS_SPECIFIER; }
        @Override public Set<AbstractType> parents() { return PARENTS; }
        @Override public Set<Property<?>> properties() { return KEYS; }
        @Override public Set<ChildDescriptor> children() { return CHILDREN; }
        @Override public Builder builder() {
            return new Builder() {
                private Fragment fragment;
                private CppClass.Key key;
                private List<Node> members=List.of();
                @Override public void setFragment(final Fragment value) {
                    fragment=Objects.requireNonNull(value,"fragment");
                }
                @Override public <T> boolean setProperty(final Property<T> property,final T value) {
                    if(Properties.CLASS_KEY.equals(property)) {
                        for(final var candidate:CppClass.Key.values()) {
                            if(candidate.spelling().equals(value)) {key=candidate;return true;}
                        }
                    }
                    return false;
                }
                @Override public boolean setChildren(final String tag,final List<Node> nodes) {
                    if(!Identifiers.MEMBER.equals(tag) || !nodes.stream().allMatch(CppAnonymousClassSpecifier::supportedMember)) return false;
                    members=List.copyOf(nodes);return true;
                }
                @Override public boolean valid() {return key!=null;}
                @Override public Node create() {
                    if(!valid())throw new IllegalStateException("An unnamed class-specifier requires its written key");
                    return new CppAnonymousClassSpecifier(fragment,key,members);
                }
            };
        }
    }
}
