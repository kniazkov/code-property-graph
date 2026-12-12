/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** A named function definition with a written return type and a body. */
public final class Function implements Node {

    /** The declared function name. */
    public static final Property<String> NAME_PROPERTY = Declarator.NAME_PROPERTY;
    /** The return type spelling from source. */
    public static final Property<String> RETURN_TYPE_NAME_PROPERTY = new Property<>("returnType", String.class);
    /** The role for the function's body. */
    public static final String BODY = "body";

    /** The shared syntax type of this node. */
    public static final Type TYPE = new FunctionType();

    private final Fragment fragment;
    private final String name;
    private final String returnTypeName;
    private final Block body;
    private final Map<Property<?>, Object> properties;
    private final List<Node> bodyNodes;

    /**
     * Creates a named function definition with a written return type and a body.
     *
     * @param fragment the original source fragment, or {@code null} if absent
     * @param name the declared function name
     * @param returnTypeName the written return type
     * @param body the body block
     */
    public Function(final Fragment fragment, final String name, final String returnTypeName, final Block body) {
        this.fragment = fragment;
        this.name = Objects.requireNonNull(name, "name");
        this.returnTypeName = Objects.requireNonNull(returnTypeName, "returnTypeName");
        this.body = Objects.requireNonNull(body, "body");
        // The spelling is structural data; resolved types and graph edges are not needed.
        this.properties = Map.of(NAME_PROPERTY, name, RETURN_TYPE_NAME_PROPERTY, returnTypeName);
        this.bodyNodes = List.of(body);
    }

    /** Returns the declared function name. */
    public String name() {
        return name;
    }

    /** Returns the written return type, not a computed type. */
    public String returnTypeName() {
        return returnTypeName;
    }

    /** Returns the required body block. */
    public Block body() {
        return body;
    }

    @Override
    public Map<Property<?>, Object> properties() {
        return properties;
    }

    @Override
    public List<Node> children(final String tag) {
        return BODY.equals(tag) ? bodyNodes : Collections.emptyList();
    }

    @Override
    public Type type() {
        return TYPE;
    }

    @Override
    public Optional<Fragment> fragment() {
        return Optional.ofNullable(fragment);
    }

    private static final class FunctionType implements Type {

        private static final Set<ChildDescriptor> CHILDREN = ChildDescriptor.builder()
            .required(Block.TYPE, BODY).create();
        private static final Set<AbstractType> PARENTS = Set.of(NodeType.INSTANCE);
        private static final Set<Property<?>> PROPERTIES = Set.of(NAME_PROPERTY, RETURN_TYPE_NAME_PROPERTY);

        @Override
        public Set<Property<?>> properties() {
            return PROPERTIES;
        }

        @Override
        public String name() {
            return "function";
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
            return new FunctionBuilder();
        }
    }

    /** Builds a {@link Function}. */
    public static final class FunctionBuilder implements Builder {

        private Fragment fragment;
        private String name;
        private String returnTypeName;
        private Block body;

        /** Sets the declared function name. */
        public FunctionBuilder setName(final String name) {
            this.name = Objects.requireNonNull(name, "name");
            return this;
        }

        /** Sets the type as written in the declaration. */
        public FunctionBuilder setReturnTypeName(final String returnTypeName) {
            this.returnTypeName = Objects.requireNonNull(returnTypeName, "returnTypeName");
            return this;
        }

        /** Sets the body, which may be an empty block but cannot be absent. */
        public FunctionBuilder setBody(final Block body) {
            this.body = Objects.requireNonNull(body, "body");
            return this;
        }

        @Override
        public void setFragment(final Fragment fragment) {
            this.fragment = Objects.requireNonNull(fragment, "fragment");
        }

        @Override
        public <T> boolean setProperty(final Property<T> key, final T value) {
            if (!(value instanceof String text)) {
                return false;
            }
            if (NAME_PROPERTY.equals(key)) {
                setName(text);
            } else if (RETURN_TYPE_NAME_PROPERTY.equals(key)) {
                setReturnTypeName(text);
            } else {
                return false;
            }
            return true;
        }

        @Override
        public boolean setChildren(final String tag, final List<Node> nodes) {
            if (!BODY.equals(tag) || nodes.size() != 1 || !(nodes.getFirst() instanceof Block block)) {
                return false;
            }
            setBody(block);
            return true;
        }

        @Override
        public boolean valid() {
            return name != null && returnTypeName != null && body != null;
        }

        @Override
        public Function create() {
            if (!valid()) {
                throw new IllegalStateException("Function requires a name, a written return type and a body");
            }
            return new Function(fragment, name, returnTypeName, body);
        }
    }
}
