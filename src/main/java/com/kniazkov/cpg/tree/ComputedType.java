/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.math.BigInteger;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** A detached semantic type; syntax nodes retain their own tree descriptors. */
public final class ComputedType implements Node {

    /** Descriptor used to serialize a computed type node. */
    public static final Type TYPE = new Descriptor();

    /** Stable serialized type kinds. Related types and declarations are graph edges. */
    public enum Kind {
        INT, BOOL, VOID, DOUBLE, POINTER, CLASS, UNSIGNED_INT, LONG, UNSIGNED_LONG, CHAR, WCHAR_T, FLOAT, LONG_DOUBLE,
        SIGNED_CHAR, UNSIGNED_CHAR, SHORT, UNSIGNED_SHORT, REFERENCE, ARRAY, FUNCTION
    }

    private final Kind kind;
    private final CvQualifiers qualifiers;
    private final BigInteger arrayBound;
    private final Integer functionParameterCount;
    private final Map<Property<?>, Object> properties;

    /** Creates a type node. Use the analysis type pool to share canonical instances. */
    public ComputedType(final Kind kind) {
        this(kind, CvQualifiers.NONE);
    }

    /** Creates a distinct cv version of the same type kind and representation. */
    public ComputedType(final Kind kind, final CvQualifiers qualifiers) {
        this(kind, qualifiers, null);
    }

    /** Creates a type with a proven, positive array element count, or an omitted bound. */
    public ComputedType(final Kind kind, final CvQualifiers qualifiers, final BigInteger arrayBound) {
        this(kind, qualifiers, arrayBound, null);
    }

    /** Creates the unqualified function type node; its result and ordered slots are semantic edges. */
    public static ComputedType function(final int parameterCount) {
        return new ComputedType(Kind.FUNCTION, CvQualifiers.NONE, null, parameterCount);
    }

    private ComputedType(final Kind kind, final CvQualifiers qualifiers, final BigInteger arrayBound,
                         final Integer functionParameterCount) {
        this.kind = Objects.requireNonNull(kind, "kind");
        this.qualifiers = Objects.requireNonNull(qualifiers, "qualifiers");
        if ((kind == Kind.REFERENCE || kind == Kind.ARRAY || kind == Kind.FUNCTION) && qualifiers != CvQualifiers.NONE) {
            throw new IllegalArgumentException("This type kind has no supported direct cv qualification");
        }
        if (arrayBound != null && (kind != Kind.ARRAY || arrayBound.signum() <= 0)) {
            throw new IllegalArgumentException("A known array bound must be positive and belong to an array");
        }
        if ((kind == Kind.FUNCTION) != (functionParameterCount != null)
            || functionParameterCount != null && functionParameterCount < 0) {
            throw new IllegalArgumentException("Only a function type has a nonnegative parameter count");
        }
        this.arrayBound = arrayBound;
        this.functionParameterCount = functionParameterCount;
        // Historical unqualified types retain exactly their original serialized properties.
        this.properties = kind == Kind.FUNCTION
            ? Map.of(Properties.TYPE_KIND, kind.name(), Properties.FUNCTION_PARAMETER_COUNT, functionParameterCount)
            : switch (qualifiers) {
            case NONE -> arrayBound == null ? Map.of(Properties.TYPE_KIND, kind.name())
                : Map.of(Properties.TYPE_KIND, kind.name(), Properties.ARRAY_BOUND, arrayBound);
            case CONST -> Map.of(Properties.TYPE_KIND, kind.name(), Properties.CONST, true);
            case VOLATILE -> Map.of(Properties.TYPE_KIND, kind.name(), Properties.VOLATILE, true);
            case CONST_VOLATILE -> Map.of(Properties.TYPE_KIND, kind.name(), Properties.CONST, true, Properties.VOLATILE, true);
        };
    }

    /** Returns the computed type kind. */
    public Kind kind() {
        return kind;
    }

    /** Whether this is an object type, independently of its completeness or qualification. */
    public boolean isObjectType() {
        return switch (kind) {
            case VOID, REFERENCE, FUNCTION -> false;
            default -> true;
        };
    }

    /** Returns qualifiers of this level only, not of a pointer's element. */
    public CvQualifiers qualifiers() {
        return qualifiers;
    }

    /** Exact element count of a complete array; absent for an incomplete array or non-array type. */
    public Optional<BigInteger> arrayBound() { return Optional.ofNullable(arrayBound); }

    /** Number of fixed positions; an empty parameter list has count zero, not an unknown count. */
    public Optional<Integer> functionParameterCount() { return Optional.ofNullable(functionParameterCount); }

    @Override
    public Type type() {
        return TYPE;
    }

    @Override
    public Optional<Fragment> fragment() {
        return Optional.empty();
    }

    @Override
    public Map<Property<?>, Object> properties() {
        return properties;
    }

    @Override
    public List<Node> children(final String tag) {
        return List.of();
    }

    private static final class Descriptor implements Type {

        private static final Set<AbstractType> PARENTS = Set.of(NodeType.INSTANCE);
        private static final Set<Property<?>> PROPERTIES = Set.of(Properties.TYPE_KIND, Properties.CONST, Properties.VOLATILE, Properties.ARRAY_BOUND, Properties.FUNCTION_PARAMETER_COUNT);

        @Override
        public String name() {
            return Identifiers.COMPUTED_TYPE;
        }

        @Override
        public Set<AbstractType> parents() {
            return PARENTS;
        }

        @Override
        public Set<ChildDescriptor> children() {
            return Set.of();
        }

        @Override
        public Set<Property<?>> properties() {
            return PROPERTIES;
        }

        @Override
        public Builder builder() {
            return new Builder() {
                private Kind kind;
                private boolean constQualified;
                private boolean volatileQualified;
                private BigInteger arrayBound;
                private Integer functionParameterCount;

                @Override
                public void setFragment(final Fragment fragment) {
                    throw new IllegalArgumentException("A computed type does not own source text");
                }

                @Override
                public <T> boolean setProperty(final Property<T> key, final T value) {
                    if (Properties.TYPE_KIND.equals(key) && value instanceof String text) {
                        try {
                            kind = Kind.valueOf(text);
                            return true;
                        } catch (final IllegalArgumentException unknown) {
                            return false;
                        }
                    }
                    if (Properties.ARRAY_BOUND.equals(key) && value instanceof BigInteger count) {
                        arrayBound = count;
                        return true;
                    }
                    if (Properties.FUNCTION_PARAMETER_COUNT.equals(key) && value instanceof Integer count) {
                        functionParameterCount = count;
                        return true;
                    }
                    if (Properties.CONST.equals(key) && value instanceof Boolean qualifier) {
                        constQualified = qualifier;
                        return true;
                    }
                    if (Properties.VOLATILE.equals(key) && value instanceof Boolean qualifier) {
                        volatileQualified = qualifier;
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
                    return kind != null && (kind != Kind.REFERENCE && kind != Kind.ARRAY && kind != Kind.FUNCTION || !constQualified && !volatileQualified)
                        && (arrayBound == null || kind == Kind.ARRAY && arrayBound.signum() > 0)
                        && ((kind == Kind.FUNCTION) == (functionParameterCount != null))
                        && (functionParameterCount == null || functionParameterCount >= 0);
                }

                @Override
                public Node create() {
                    return new ComputedType(kind, CvQualifiers.of(constQualified, volatileQualified), arrayBound, functionParameterCount);
                }
            };
        }
    }
}
