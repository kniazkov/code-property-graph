/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** Shared data and schema of typed error nodes, independent of message localization. */
public abstract class SyntaxError implements Node {

    private static final Set<Property<?>> KEYS = Set.of(Properties.ERROR_CODE, Properties.ERROR_PARAMETERS);

    private final Fragment fragment;
    private final String code;
    private final ErrorParameters parameters;
    private final Map<Property<?>, Object> properties;

    SyntaxError(final Fragment fragment, final String code, final List<String> parameters) {
        this.fragment = fragment;
        this.code = Objects.requireNonNull(code, "code");
        this.parameters = new ErrorParameters(parameters);
        this.properties = Map.of(Properties.ERROR_CODE, this.code, Properties.ERROR_PARAMETERS, this.parameters);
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

    @Override
    public final Map<Property<?>, Object> properties() {
        return properties;
    }

    @Override
    public final List<Node> children(final String tag) {
        return List.of();
    }

    static Type descriptor(final String name, final AbstractType parent, final Factory factory) {
        return new Type() {
            private final Set<AbstractType> parents = Set.of(parent);

            @Override
            public String name() {
                return name;
            }

            @Override
            public Set<ChildDescriptor> children() {
                return Set.of();
            }

            @Override
            public Set<Property<?>> properties() {
                return KEYS;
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
                        return code != null;
                    }

                    @Override
                    public Node create() {
                        if (!valid()) {
                            throw new IllegalStateException(name + " requires an error code");
                        }
                        return factory.create(fragment, code, parameters);
                    }
                };
            }
        };
    }

    @FunctionalInterface
    interface Factory {

        SyntaxError create(Fragment fragment, String code, List<String> parameters);
    }
}
