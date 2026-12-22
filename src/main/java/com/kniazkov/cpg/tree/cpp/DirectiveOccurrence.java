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
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Property;
import com.kniazkov.cpg.tree.Type;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** An occurrence of a C++ preprocessing directive, independent of syntax. */
public record DirectiveOccurrence(Fragment range, String name, Outcome outcome, String pragmaName,
                                  String macroName, String replacement, String resolvedIncludeName,
                                  String includeHeaderSpelling, String includeWrittenSpelling) implements Node {
    public static final Property<Boolean> BRANCH_MAY_CHANGE = new Property<>("branchMayChange", Boolean.class);
    public static final Property<Boolean> INVALID_CONDITION = new Property<>("invalidCondition", Boolean.class);
    public static final Property<String> OUTCOME = new Property<>("directiveOutcome", String.class);
    public static final Property<String> PRAGMA_NAME = new Property<>("pragmaName", String.class);
    public static final Property<String> MACRO_NAME = new Property<>("macroName", String.class);
    public static final Property<String> REPLACEMENT = new Property<>("replacement", String.class);
    public static final Property<String> RESOLVED_INCLUDE_NAME = new Property<>("resolvedIncludeName", String.class);
    public static final Property<Integer> INCLUDE_ORDINAL = new Property<>("includeOrdinal", Integer.class);
    public static final Property<String> INCLUDE_FAILURE_KIND = new Property<>("includeFailureKind", String.class);
    public static final Property<String> INCLUDE_FAILED_CANDIDATE = new Property<>("includeFailedCandidate", String.class);
    public static final Property<String> INCLUDE_HEADER_SPELLING = new Property<>("includeHeaderSpelling", String.class);
    public static final Property<String> INCLUDE_OPERAND_SPELLING = new Property<>("includeOperandSpelling", String.class);
    public static final Property<String> INCLUDE_SPELLING = new Property<>("includeSpelling", String.class);
    public static final Property<String> INCLUDE_ENTRY_PATH = new Property<>("includeEntryPath", String.class);
    public static final Property<String> INCLUDE_SOURCE_IDENTITY = new Property<>("includeSourceIdentity", String.class);
    public static final Type TYPE = new DirectiveType();

    /** Stable outcomes for the directive reader. */
    public enum Outcome {
        NO_EFFECT("noEffect"),
        UNSUPPORTED_DIRECTIVE("unsupportedDirective"),
        DEFERRED("deferred"),
        LINE_MAPPED("lineMapped"),
        INVALID_LINE("invalidLine"),
        CONDITIONAL("conditional"),
        INVALID_CONDITION("invalidCondition"),
        MACRO_DEFINED("macroDefined"),
        MACRO_UNDEFINED("macroUndefined"),
        INVALID_MACRO_DIRECTIVE("invalidMacroDirective"),
        REPORTED_ERROR("reportedError"),
        REPORTED_WARNING("reportedWarning"),
        IGNORED_PRAGMA("ignoredPragma"),
        APPLIED_PRAGMA_ONCE("appliedPragmaOnce"),
        INCLUDE_SKIPPED_PRAGMA_ONCE("includeSkippedPragmaOnce"),
        INCLUDE_RESOLVED("includeResolved"),
        INCLUDE_FAILED("includeFailed"),
        INCLUDE_MISSING_ALLOWED("includeMissingAllowed"),
        INCLUDE_SKIPPED_BY_CONFIGURATION("skippedByConfiguration"),
        INVALID_INCLUDE("invalidInclude"),
        INVALID_WHITESPACE("invalidWhitespace");

        private final String wire;

        Outcome(final String wire) {
            this.wire = wire;
        }
    }

    public DirectiveOccurrence {
        Objects.requireNonNull(range);
        Objects.requireNonNull(name);
        Objects.requireNonNull(outcome);
    }

    public DirectiveOccurrence(final Fragment range, final String name, final Outcome outcome) {
        this(range, name, outcome, null, null, null);
    }

    public DirectiveOccurrence(final Fragment range, final String name, final Outcome outcome, final String pragmaName) {
        this(range, name, outcome, pragmaName, null, null);
    }

    /** Preserves construction of occurrences without a resolved header. */
    public DirectiveOccurrence(final Fragment range, final String name, final Outcome outcome, final String pragmaName,
                               final String macroName, final String replacement) {
        this(range, name, outcome, pragmaName, macroName, replacement, null);
    }

    /** Preserves construction of directives without a captured header spelling. */
    public DirectiveOccurrence(final Fragment range, final String name, final Outcome outcome, final String pragmaName,
                               final String macroName, final String replacement, final String resolvedIncludeName) {
        this(range, name, outcome, pragmaName, macroName, replacement, resolvedIncludeName, null, null);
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
        if (outcome == Outcome.INVALID_CONDITION) {
            return Map.of(Properties.NAME, name, OUTCOME, outcome.wire, INVALID_CONDITION, true);
        }
        if (includeWrittenSpelling != null) {
            return includeHeaderSpelling == null
                ? Map.of(Properties.NAME, name, OUTCOME, outcome.wire, INCLUDE_OPERAND_SPELLING, includeWrittenSpelling)
                : Map.of(Properties.NAME, name, OUTCOME, outcome.wire, INCLUDE_OPERAND_SPELLING, includeWrittenSpelling,
                    INCLUDE_HEADER_SPELLING, includeHeaderSpelling);
        }
        if (resolvedIncludeName != null) {
            return Map.of(Properties.NAME, name, OUTCOME, outcome.wire, RESOLVED_INCLUDE_NAME, resolvedIncludeName);
        }
        if (macroName != null) {
            return replacement == null
                ? Map.of(Properties.NAME, name, OUTCOME, outcome.wire, MACRO_NAME, macroName)
                : Map.of(Properties.NAME, name, OUTCOME, outcome.wire, MACRO_NAME, macroName, REPLACEMENT, replacement);
        }
        return pragmaName == null ? Map.of(Properties.NAME, name, OUTCOME, outcome.wire)
            : Map.of(Properties.NAME, name, OUTCOME, outcome.wire, PRAGMA_NAME, pragmaName);
    }

    @Override
    public List<Node> children(final String tag) {
        return List.of();
    }

    private static final class DirectiveType implements Type {
        @Override
        public String name() {
            return "directiveOccurrence";
        }

        @Override
        public Set<ChildDescriptor> children() {
            return Set.of();
        }

        @Override
        public Set<Property<?>> properties() {
            return Set.of(Properties.NAME, OUTCOME, PRAGMA_NAME, MACRO_NAME, REPLACEMENT, INVALID_CONDITION, RESOLVED_INCLUDE_NAME, INCLUDE_HEADER_SPELLING, INCLUDE_OPERAND_SPELLING);
        }

        @Override
        public Set<AbstractType> parents() {
            return Set.of(NodeType.INSTANCE);
        }

        @Override
        public Builder builder() {
            return new Builder() {
                private Fragment range;
                private String name;
                private Outcome outcome;
                private String pragmaName;
                private String macroName;
                private String replacement;
                private String resolvedIncludeName;
                private String includeHeaderSpelling;
                private String includeWrittenSpelling;

                @Override
                public void setFragment(final Fragment fragment) {
                    range = Objects.requireNonNull(fragment);
                }

                @Override
                public <T> boolean setProperty(final Property<T> property, final T value) {
                    if (Properties.NAME.equals(property) && value instanceof String text) {
                        name = text;
                        return true;
                    }
                    if (PRAGMA_NAME.equals(property) && value instanceof String text) {
                        pragmaName = text;
                        return true;
                    }
                    if (MACRO_NAME.equals(property) && value instanceof String text) {
                        macroName = text;
                        return true;
                    }
                    if (REPLACEMENT.equals(property) && value instanceof String text) {
                        replacement = text;
                        return true;
                    }
                    if (INCLUDE_OPERAND_SPELLING.equals(property) && value instanceof String text) {
                        includeWrittenSpelling = text;
                        return true;
                    }
                    if (INCLUDE_HEADER_SPELLING.equals(property) && value instanceof String text) {
                        includeHeaderSpelling = text;
                        return true;
                    }
                    if (RESOLVED_INCLUDE_NAME.equals(property) && value instanceof String text) {
                        resolvedIncludeName = text;
                        return true;
                    }
                    if (INVALID_CONDITION.equals(property) && Boolean.TRUE.equals(value)) {
                        // This flag is derived from the persisted outcome; old JSON remains valid.
                        return true;
                    }
                    if (OUTCOME.equals(property) && value instanceof String text) {
                        for (final Outcome item : Outcome.values()) {
                            if (item.wire.equals(text)) {
                                outcome = item;
                                return true;
                            }
                        }
                    }
                    return false;
                }

                @Override
                public boolean setChildren(final String tag, final List<Node> children) {
                    return false;
                }

                @Override
                public boolean valid() {
                    return range != null && name != null && outcome != null;
                }

                @Override
                public Node create() {
                    return new DirectiveOccurrence(range, name, outcome, pragmaName, macroName, replacement, resolvedIncludeName, includeHeaderSpelling, includeWrittenSpelling);
                }
            };
        }
    }
}
