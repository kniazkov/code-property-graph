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

/** A graph annotation reporting a problem, independent of the syntax tree and displayed text. */
public final class Diagnostic implements Node {

    /** The shared detached node type of a diagnostic. */
    public static final Type TYPE = new DiagnosticType();

    /** The processing phase that emitted the diagnostic. Names are stable on the wire. */
    public enum Phase {
        LEXICAL, PREPROCESSING, SYNTAX, SEMANTIC
    }

    /** The importance of the diagnostic. Names are stable on the wire. */
    public enum Severity {
        ERROR, WARNING, INFO
    }

    private final Fragment fragment;
    private final Phase phase;
    private final Severity severity;
    private final String code;
    private final ErrorParameters parameters;
    private final Map<Property<?>, Object> properties;

    /** Creates a diagnostic for the supplied range, or without a source range if not known. */
    public Diagnostic(final Fragment fragment, final Phase phase, final Severity severity,
                      final String code, final List<String> parameters) {
        this.fragment = fragment;
        this.phase = Objects.requireNonNull(phase, "phase");
        this.severity = Objects.requireNonNull(severity, "severity");
        this.code = Objects.requireNonNull(code, "code");
        if (code.isBlank()) {
            throw new IllegalArgumentException("Diagnostic code cannot be blank");
        }
        this.parameters = new ErrorParameters(parameters);
        // Codes and arguments are shared with syntax errors; no formatted text is stored.
        this.properties = Map.of(
            Properties.DIAGNOSTIC_PHASE, phase.name(), Properties.DIAGNOSTIC_SEVERITY, severity.name(),
            Properties.ERROR_CODE, code, Properties.ERROR_PARAMETERS, this.parameters);
    }

    /** Returns the phase that emitted this diagnostic. */
    public Phase phase() {
        return phase;
    }

    /** Returns the importance of this diagnostic. */
    public Severity severity() {
        return severity;
    }

    /** Returns the stable code used to identify the condition. */
    public String code() {
        return code;
    }

    /** Returns the immutable message arguments, in their original order. */
    public List<String> parameters() {
        return parameters.values();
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

    private static final class DiagnosticType implements Type {

        private static final Set<AbstractType> PARENTS = Set.of(NodeType.INSTANCE);
        private static final Set<Property<?>> KEYS = Set.of(
            Properties.DIAGNOSTIC_PHASE, Properties.DIAGNOSTIC_SEVERITY,
            Properties.ERROR_CODE, Properties.ERROR_PARAMETERS);

        @Override
        public String name() {
            return Identifiers.DIAGNOSTIC;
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
            return PARENTS;
        }

        @Override
        public Builder builder() {
            return new Builder() {
                private Fragment fragment;
                private Phase phase;
                private Severity severity;
                private String code;
                private List<String> parameters = List.of();

                @Override
                public void setFragment(final Fragment value) {
                    fragment = Objects.requireNonNull(value, "fragment");
                }

                @Override
                public <T> boolean setProperty(final Property<T> key, final T value) {
                    try {
                        if (Properties.DIAGNOSTIC_PHASE.equals(key) && value instanceof String text) {
                            phase = Phase.valueOf(text);
                        } else if (Properties.DIAGNOSTIC_SEVERITY.equals(key) && value instanceof String text) {
                            severity = Severity.valueOf(text);
                        } else if (Properties.ERROR_CODE.equals(key) && value instanceof String text
                            && !text.isBlank()) {
                            code = text;
                        } else if (Properties.ERROR_PARAMETERS.equals(key) && value instanceof ErrorParameters args) {
                            parameters = args.values();
                        } else {
                            return false;
                        }
                        return true;
                    } catch (final IllegalArgumentException invalidEnum) {
                        return false;
                    }
                }

                @Override
                public boolean setChildren(final String tag, final List<Node> nodes) {
                    return false;
                }

                @Override
                public boolean valid() {
                    return phase != null && severity != null && code != null;
                }

                @Override
                public Node create() {
                    if (!valid()) {
                        throw new IllegalStateException("A diagnostic requires a phase, severity and code");
                    }
                    return new Diagnostic(fragment, phase, severity, code, parameters);
                }
            };
        }
    }
}
