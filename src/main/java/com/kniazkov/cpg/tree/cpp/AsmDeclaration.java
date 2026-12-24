/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree.cpp;

import com.kniazkov.cpg.tree.AbstractType;
import com.kniazkov.cpg.tree.Builder;
import com.kniazkov.cpg.tree.ChildDescriptor;
import com.kniazkov.cpg.tree.DeclarationOccurrenceType;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Property;
import com.kniazkov.cpg.tree.Statement;
import com.kniazkov.cpg.tree.StatementType;
import com.kniazkov.cpg.tree.StringLiteral;
import com.kniazkov.cpg.tree.Type;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** An opaque C++ asm declaration. Its string is syntax, not an evaluated expression. */
public final class AsmDeclaration implements Statement {

    public static final Type TYPE = new Descriptor();

    private final Fragment fragment;
    private final StringLiteral operand;
    private final List<Node> children;

    public AsmDeclaration(final Fragment fragment, final StringLiteral operand) {
        this.fragment = fragment;
        this.operand = Objects.requireNonNull(operand, "operand");
        if (operand.wide()) {
            throw new IllegalArgumentException("The asm profile requires a narrow string");
        }
        this.children = List.of(operand);
    }

    /** The decoded operand with its own original physical spelling and range. */
    public StringLiteral operand() {
        return operand;
    }

    @Override
    public Type type() { return TYPE; }

    @Override
    public Optional<Fragment> fragment() { return Optional.ofNullable(fragment); }

    @Override
    public Map<Property<?>, Object> properties() { return Map.of(); }

    @Override
    public List<Node> children(final String tag) {
        return Identifiers.OPERAND.equals(tag) ? children : List.of();
    }

    private static final class Descriptor implements Type {
        private static final Set<AbstractType> PARENTS = Set.of(StatementType.INSTANCE, DeclarationOccurrenceType.INSTANCE);
        private static final Set<ChildDescriptor> CHILDREN = ChildDescriptor.builder()
            .required(StringLiteral.TYPE, Identifiers.OPERAND).create();

        @Override public String name() { return Identifiers.CPP_ASM_DECLARATION; }
        @Override public Set<AbstractType> parents() { return PARENTS; }
        @Override public Set<ChildDescriptor> children() { return CHILDREN; }
        @Override public Builder builder() {
            return new Builder() {
                private Fragment fragment;
                private StringLiteral operand;

                @Override public void setFragment(final Fragment value) {
                    fragment = Objects.requireNonNull(value, "fragment");
                }

                @Override public <T> boolean setProperty(final Property<T> key, final T value) {
                    return false;
                }

                @Override public boolean setChildren(final String tag, final List<Node> nodes) {
                    if (!Identifiers.OPERAND.equals(tag) || nodes.size() != 1
                        || !(nodes.getFirst() instanceof StringLiteral literal) || literal.wide()) {
                        return false;
                    }
                    operand = literal;
                    return true;
                }

                @Override public boolean valid() { return operand != null; }

                @Override public Node create() {
                    return new AsmDeclaration(fragment, operand);
                }
            };
        }
    }
}
