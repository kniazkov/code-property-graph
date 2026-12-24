/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** Shared data and schema of typed error nodes, independent of message localization. */
public abstract class SyntaxError implements Node {

    private static final Set<Property<?>> KEYS = Set.of(Properties.ERROR_CODE, Properties.ERROR_PARAMETERS);

    private final List<Expression> recovered;
    private final Fragment fragment;
    private final ErrorLocation location;
    private final String code;
    private final ErrorParameters parameters;
    private final Map<Property<?>, Object> properties;

    SyntaxError(final Fragment fragment, final String code, final List<String> parameters) {
        this(fragment, code, parameters, List.of());
    }

    SyntaxError(final Fragment fragment, final String code, final List<String> parameters,
                final List<Expression> recovered) {
        this(fragment, code, parameters, recovered, null);
    }

    SyntaxError(final Fragment fragment, final String code, final List<String> parameters,
                final List<Expression> recovered, final ErrorLocation location) {
        this(fragment, code, parameters, recovered, location, null);
    }

    SyntaxError(final Fragment fragment, final String code, final List<String> parameters,
                final List<Expression> recovered, final ErrorLocation location, final Integer recoveryOrdinal) {
        if (recoveryOrdinal != null && (recoveryOrdinal < 0 || !code.startsWith("preprocessing."))) {
            throw new IllegalArgumentException("Invalid macro recovery position");
        }
        this.fragment = fragment;
        this.location = location;
        this.recovered = List.copyOf(recovered);
        this.code = Objects.requireNonNull(code, "code");
        this.parameters = new ErrorParameters(parameters);
        final Map<Property<?>, Object> values = new HashMap<>(Map.of(Properties.ERROR_CODE, this.code,
            Properties.ERROR_PARAMETERS, this.parameters));
        if (recoveryOrdinal != null) {
            values.put(Properties.RECOVERY_ORDINAL, recoveryOrdinal);
        }
        this.properties = Map.copyOf(values);
    }

    /** Returns the stable code, without displaying a localized message. */
    public final String code() {
        return code;
    }

    /** Returns the immutable ordered message arguments. */
    public final List<String> parameters() {
        return parameters.values();
    }

    @Override
    public final Optional<Fragment> fragment() {
        return Optional.ofNullable(fragment);
    }

    /** Exact failure site, when distinct from the range occupied by the recovery node. */
    public final Optional<Fragment> diagnosticFragment() {
        return location == null ? fragment() : location.fragment();
    }

    @Override
    public final Map<Property<?>, Object> properties() {
        return properties;
    }

    @Override
    public final List<Node> children(final String tag) {
        if (Identifiers.ERROR_LOCATION.equals(tag)) {
            return location == null ? List.of() : List.of(location);
        }
        return "recoveredArgument".equals(tag) ? List.copyOf(recovered) : List.of();
    }

    static Type descriptor(final String name, final AbstractType parent, final Factory factory) {
        return descriptor(name, parent, false, (fragment, code, parameters, ignored) ->
            factory.create(fragment, code, parameters));
    }

    static Type descriptor(final String name, final AbstractType parent, final boolean arguments,
                           final ArgumentFactory factory) {
        return descriptor(name, parent, arguments, false, false, (fragment, code, parameters, recovered, ignored, ordinal) ->
            factory.create(fragment, code, parameters, recovered));
    }

    static Type locationDescriptor(final String name, final AbstractType parent, final LocationFactory factory) {
        return descriptor(name, parent, false, true, false, (fragment, code, parameters, ignored, location, ordinal) ->
            factory.create(fragment, code, parameters, location));
    }

    static Type recoveryDescriptor(final String name, final AbstractType parent, final RecoveryFactory factory) {
        return descriptor(name, parent, true, false, true, (fragment, code, parameters, recovered, location, ordinal) ->
            factory.create(fragment, code, parameters, recovered, ordinal));
    }

    private static Type descriptor(final String name, final AbstractType parent, final boolean arguments,
                                   final boolean located, final boolean recovery, final FullFactory factory) {
        return new Type() {
            private final Set<AbstractType> parents = Set.of(parent);

            @Override
            public String name() {
                return name;
            }

            @Override
            public Set<ChildDescriptor> children() {
                if (located) {
                    return ChildDescriptor.builder().optional(ErrorLocation.TYPE, Identifiers.ERROR_LOCATION).create();
                }
                return arguments ? ChildDescriptor.builder().list(ExpressionType.INSTANCE, "recoveredArgument").create()
                    : Set.of();
            }

            @Override
            public Set<Property<?>> properties() {
                return recovery ? Set.of(Properties.ERROR_CODE, Properties.ERROR_PARAMETERS, Properties.RECOVERY_ORDINAL) : KEYS;
            }

            @Override
            public Set<AbstractType> parents() {
                return parents;
            }

            @Override
            public Builder builder() {
                return new Builder() {
                    private Fragment fragment;
                    private String code;
                    private List<String> parameters = List.of();
                    private List<Expression> recovered = List.of();
                    private ErrorLocation location;
                    private Integer recoveryOrdinal;

                    @Override
                    public void setFragment(final Fragment value) {
                        fragment = Objects.requireNonNull(value, "fragment");
                    }

                    @Override
                    public <T> boolean setProperty(final Property<T> key, final T value) {
                        if (Properties.ERROR_CODE.equals(key) && value instanceof String errorCode) {
                            code = errorCode;
                        } else if (Properties.ERROR_PARAMETERS.equals(key) && value instanceof ErrorParameters args) {
                            parameters = args.values();
                        } else if (recovery && Properties.RECOVERY_ORDINAL.equals(key) && value instanceof Integer ordinal && ordinal >= 0) {
                            recoveryOrdinal = ordinal;
                        } else {
                            return false;
                        }
                        return true;
                    }

                    @Override
                    public boolean setChildren(final String tag, final List<Node> nodes) {
                        if (located && Identifiers.ERROR_LOCATION.equals(tag)) {
                            if (nodes.size() > 1 || nodes.stream().anyMatch(node -> !(node instanceof ErrorLocation))) {
                                return false;
                            }
                            location = nodes.isEmpty() ? null : (ErrorLocation) nodes.getFirst();
                            return true;
                        }
                        if (!arguments || !"recoveredArgument".equals(tag)
                            || nodes.stream().anyMatch(node -> !(node instanceof Expression))) {
                            return false;
                        }
                        recovered = nodes.stream().map(Expression.class::cast).toList();
                        return true;
                    }

                    @Override
                    public boolean valid() {
                        return code != null && (recoveryOrdinal == null || code.startsWith("preprocessing."));
                    }

                    @Override
                    public Node create() {
                        if (!valid()) {
                            throw new IllegalStateException(name + " requires an error code");
                        }
                        return factory.create(fragment, code, parameters, recovered, location, recoveryOrdinal);
                    }
                };
            }
        };
    }

    @FunctionalInterface
    interface LocationFactory {
        SyntaxError create(Fragment fragment, String code, List<String> parameters, ErrorLocation location);
    }

    @FunctionalInterface
    private interface FullFactory {
        SyntaxError create(Fragment fragment, String code, List<String> parameters,
                           List<Expression> recovered, ErrorLocation location, Integer recoveryOrdinal);
    }

    @FunctionalInterface
    interface RecoveryFactory {
        SyntaxError create(Fragment fragment, String code, List<String> parameters,
                           List<Expression> recovered, Integer recoveryOrdinal);
    }

    @FunctionalInterface
    interface ArgumentFactory {
        SyntaxError create(Fragment fragment, String code, List<String> parameters, List<Expression> recovered);
    }

    @FunctionalInterface
    interface Factory {

        SyntaxError create(Fragment fragment, String code, List<String> parameters);
    }
}
