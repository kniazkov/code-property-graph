/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** A written parameter declaration. Its name may be omitted. */
public final class Parameter implements Node {

    /** The shared syntax type of this node. */
    public static final Type TYPE = new ParameterType();

    private final Fragment fragment;
    private final String typeName;
    private final String typeSpelling;
    private final String name;
    private final Map<Property<?>, Object> properties;

    /** Creates a parameter with its base name, full type spelling and optional parameter name. */
    public Parameter(final Fragment fragment, final String typeName, final String typeSpelling, final String name) {
        this(fragment, typeName, typeSpelling, name, NameOrder.ABSENT);
    }

    /** Creates a named or unnamed parameter; only named parameters can have name coordinates. */
    public Parameter(final Fragment fragment, final String typeName, final String typeSpelling,
                     final String name, final NameOrder order) {
        this(fragment, typeName, typeSpelling, name, order, null);
    }

    /** Retains canonical expanded type syntax, including the supported pointer operators. */
    public Parameter(final Fragment fragment, final String typeName, final String typeSpelling,
                     final String name, final NameOrder order, final String normalizedType) {
        this(fragment, typeName, typeSpelling, name, order, normalizedType, null, null);
    }

    /** Keeps the explicit storage class out of the written and canonical type. */
    public Parameter(final Fragment fragment, final String typeName, final String typeSpelling,
                     final String name, final NameOrder order, final String normalizedType,
                     final StorageClass storage, final String declSpecifierSpelling) {
        if (name == null && order.ordinal() != null) {
            throw new IllegalArgumentException("An unnamed parameter has no name token");
        }
        this.fragment = fragment;
        this.typeName = Objects.requireNonNull(typeName, "typeName");
        this.typeSpelling = Objects.requireNonNull(typeSpelling, "typeSpelling");
        this.name = name;
        final Map<Property<?>, Object> values = new HashMap<>();
        values.put(Properties.TYPE_NAME, typeName);
        if (!typeName.equals(typeSpelling)) {
            values.put(Properties.TYPE_SPELLING, typeSpelling);
        }
        if (normalizedType != null && !normalizedType.equals(typeSpelling)) {
            values.put(Properties.NORMALIZED_TYPE_SPELLING, normalizedType);
        }
        if (name != null) {
            values.put(Properties.NAME, name);
        }
        if (storage != null) {
            values.put(Properties.STORAGE_CLASS, storage.name());
        }
        if (declSpecifierSpelling != null) {
            values.put(Properties.DECL_SPECIFIER_SPELLING, declSpecifierSpelling);
        }
        this.properties = order.properties(values, true);
    }

    /** Returns the written base type name without resolving it. */
    public String typeName() {
        return typeName;
    }

    /** Returns the written type specifiers and pointer operators. */
    public String typeSpelling() {
        return typeSpelling;
    }

    /** Canonical expanded type syntax; historical parameters keep their written spelling. */
    public String normalizedType() {
        return property(Properties.NORMALIZED_TYPE_SPELLING).orElse(typeSpelling);
    }

    public Optional<StorageClass> storageClass() {
        return property(Properties.STORAGE_CLASS).map(StorageClass::valueOf);
    }

    public Optional<String> declSpecifierSpelling() {
        return property(Properties.DECL_SPECIFIER_SPELLING);
    }

    /** Returns the parameter name if one was written. */
    public Optional<String> name() {
        return Optional.ofNullable(name);
    }

    @Override
    public Type type() {
        return TYPE;
    }

    @Override
    public Optional<Fragment> fragment() {
        return Optional.ofNullable(fragment);
    }

    @Override
    public Map<Property<?>, Object> properties() {
        return properties;
    }

    @Override
    public List<Node> children(final String tag) {
        return List.of();
    }

    private static final class ParameterType implements Type {

        private static final Set<AbstractType> PARENTS = Set.of(NodeType.INSTANCE);
        private static final Set<Property<?>> KEYS = Set.of(Properties.TYPE_NAME, Properties.TYPE_SPELLING, Properties.NORMALIZED_TYPE_SPELLING, Properties.NAME,
            Properties.TOKEN_ORDINAL, Properties.DECLARATION_ORDER,
            Properties.STORAGE_CLASS, Properties.DECL_SPECIFIER_SPELLING);

        @Override
        public String name() {
            return Identifiers.PARAMETER;
        }

        @Override
        public Set<AbstractType> parents() {
            return PARENTS;
        }

        @Override
        public Set<Property<?>> properties() {
            return KEYS;
        }

        @Override
        public Set<ChildDescriptor> children() {
            return Set.of();
        }

        @Override
        public Builder builder() {
            return new Builder() {
                private final NameOrder.Builder order = new NameOrder.Builder(true);
                private Fragment fragment;
                private String typeName;
                private String spelling;
                private String normalizedType;
                private StorageClass storage;
                private String declSpecifierSpelling;
                private String name;

                @Override
                public void setFragment(final Fragment value) {
                    fragment = Objects.requireNonNull(value, "fragment");
                }

                @Override
                public <T> boolean setProperty(final Property<T> key, final T value) {
                    if (order.set(key, value)) {
                        return true;
                    }
                    if (!(value instanceof String text)) {
                        return false;
                    }
                    if (Properties.TYPE_NAME.equals(key)) {
                        typeName = text;
                    } else if (Properties.TYPE_SPELLING.equals(key)) {
                        spelling = text;
                    } else if (Properties.NORMALIZED_TYPE_SPELLING.equals(key)) {
                        normalizedType = text;
                    } else if (Properties.STORAGE_CLASS.equals(key)) {
                        storage = StorageClass.fromProperty(text);
                        return storage != null;
                    } else if (Properties.DECL_SPECIFIER_SPELLING.equals(key)) {
                        declSpecifierSpelling = text;
                    } else if (Properties.NAME.equals(key)) {
                        name = text;
                    } else {
                        return false;
                    }
                    return true;
                }

                @Override
                public boolean setChildren(final String tag, final List<Node> nodes) {
                    return false;
                }

                @Override
                public boolean valid() {
                    return typeName != null && order.valid() && (name != null || order.create().ordinal() == null);
                }

                @Override
                public Node create() {
                    if (!valid()) {
                        throw new IllegalStateException("Parameter requires a written type");
                    }
                    return new Parameter(fragment, typeName, spelling == null ? typeName : spelling, name, order.create(), normalizedType, storage, declSpecifierSpelling);
                }
            };
        }
    }
}
