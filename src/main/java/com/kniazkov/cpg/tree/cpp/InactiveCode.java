/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree.cpp;

import com.kniazkov.cpg.tree.AbstractType;
import com.kniazkov.cpg.tree.Builder;
import com.kniazkov.cpg.tree.ChildDescriptor;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.NodeType;
import com.kniazkov.cpg.tree.Property;
import com.kniazkov.cpg.tree.Type;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** The original non-selected body of a preprocessing conditional branch. */
public record InactiveCode(Fragment range, String condition) implements Node {
    public static final Property<String> CONDITION = new Property<>("condition", String.class);
    public static final Type TYPE = new InactiveType();

    public InactiveCode {
        Objects.requireNonNull(range);
        Objects.requireNonNull(condition);
    }

    @Override
    public Type type() {
        return TYPE;
    }

    @Override
    public Optional<Fragment> fragment() {
        return Optional.of(range);
    }

    @Override
    public Map<Property<?>, Object> properties() {
        return Map.of(CONDITION, condition);
    }

    @Override
    public List<Node> children(final String tag) {
        return List.of();
    }

    private static final class InactiveType implements Type {
        @Override
        public String name() {
            return "cpp.inactiveCode";
        }

        @Override
        public Set<ChildDescriptor> children() {
            return Set.of();
        }

        @Override
        public Set<Property<?>> properties() {
            return Set.of(CONDITION);
        }

        @Override
        public Set<AbstractType> parents() {
            return Set.of(NodeType.INSTANCE);
        }

        @Override
        public Builder builder() {
            return new Builder() {
                private Fragment range;
                private String condition;

                @Override
                public void setFragment(final Fragment fragment) {
                    range = Objects.requireNonNull(fragment);
                }

                @Override
                public <T> boolean setProperty(final Property<T> key, final T value) {
                    if (CONDITION.equals(key) && value instanceof String text) {
                        condition = text;
                        return true;
                    }
                    return false;
                }

                @Override
                public boolean setChildren(final String tag, final List<Node> nodes) {
                    return false;
                }

                @Override
                public boolean valid() {
                    return range != null && condition != null;
                }

                @Override
                public Node create() {
                    return new InactiveCode(range, condition);
                }
            };
        }
    }
}
