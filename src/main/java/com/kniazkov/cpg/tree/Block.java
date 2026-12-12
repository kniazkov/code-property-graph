/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** A block containing an ordered sequence of statements. */
public final class Block implements Statement {

    /** The role for statements. */
    public static final String STATEMENT = "statement";

    /** The shared syntax type of this node. */
    public static final Type TYPE = new BlockType();

    private final Fragment fragment;
    private final List<Statement> statements;
    private final List<Node> childNodes;

    /**
     * Creates a block containing an ordered sequence of statements.
     *
     * @param fragment the original source fragment, or {@code null} if absent
     * @param statements the ordered statements
     */
    public Block(final Fragment fragment, final List<? extends Statement> statements) {
        this.fragment = fragment;
        this.statements = List.copyOf(statements);
        this.childNodes = List.copyOf(this.statements);
    }

    /** Returns the statements in source order. */
    public List<Statement> statements() {
        return statements;
    }

    @Override
    public Map<Property<?>, Object> properties() {
        return Collections.emptyMap();
    }

    @Override
    public List<Node> children(final String tag) {
        return STATEMENT.equals(tag) ? childNodes : Collections.emptyList();
    }

    @Override
    public Type type() {
        return TYPE;
    }

    @Override
    public Optional<Fragment> fragment() {
        return Optional.ofNullable(fragment);
    }

    private static final class BlockType implements Type {

        private static final Set<ChildDescriptor> CHILDREN = ChildDescriptor.builder()
            .list(StatementType.INSTANCE, STATEMENT).create();
        private static final Set<AbstractType> PARENTS = Set.of(StatementType.INSTANCE);

        @Override
        public String name() {
            return "block";
        }

        @Override
        public Set<ChildDescriptor> children() {
            return CHILDREN;
        }

        @Override
        public Set<AbstractType> parents() {
            return PARENTS;
        }

        @Override
        public Builder builder() {
            return new BlockBuilder();
        }
    }

    /** Builds a {@link Block}. */
    public static final class BlockBuilder implements Builder {

        private Fragment fragment;
        private List<Statement> statements = Collections.emptyList();

        /** Sets the statements in source order. */
        public BlockBuilder setStatements(final List<? extends Statement> statements) {
            this.statements = List.copyOf(statements);
            return this;
        }

        @Override
        public void setFragment(final Fragment fragment) {
            this.fragment = Objects.requireNonNull(fragment, "fragment");
        }

        @Override
        public <T> boolean setProperty(final Property<T> key, final T value) {
            return false;
        }

        @Override
        public boolean setChildren(final String tag, final List<Node> nodes) {
            if (!STATEMENT.equals(tag)) {
                return false;
            }
            final var ordered = new ArrayList<Statement>(nodes.size());
            for (final Node node : nodes) {
                if (!(node instanceof Statement item)) {
                    return false;
                }
                ordered.add(item);
            }
            // Do not overwrite the previous children if any item failed validation.
            setStatements(ordered);
            return true;
        }

        @Override
        public boolean valid() {
            return true;
        }

        @Override
        public Block create() {
            return new Block(fragment, statements);
        }
    }
}
