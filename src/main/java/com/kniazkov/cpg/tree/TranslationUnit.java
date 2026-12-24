/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import com.kniazkov.cpg.tree.cpp.CppClass;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** A translation unit with one ordered list of declaration occurrences. */
public final class TranslationUnit implements Node {

    public static final Type TYPE = new TranslationUnitType();

    private final Fragment fragment;
    private final List<Node> declarations;
    private final List<Function> functions;
    private final List<Node> functionNodes;
    private final List<CppClass> classes;
    private final List<Node> classNodes;
    private final boolean sequenceKnown;

    /** Creates a unit from the actual declaration sequence, never sorting its input. */
    public TranslationUnit(final Fragment fragment, final List<? extends Node> declarations) {
        this(fragment, new Sequence(List.copyOf(declarations), true));
    }

    /** Historical two-bucket input: recover its interleaving only when coordinates prove it. */
    public TranslationUnit(final Fragment fragment, final List<? extends Function> functions,
                           final List<? extends CppClass> classes) {
        this(fragment, mergeLegacy(functions, classes));
    }

    private TranslationUnit(final Fragment fragment, final Sequence sequence) {
        this.fragment = fragment;
        this.declarations = List.copyOf(sequence.nodes());
        if (!validDeclarations(declarations)) {
            throw new IllegalArgumentException("Invalid or duplicate translation unit declaration");
        }
        sequenceKnown = sequence.known();
        functions = declarations.stream().filter(Function.class::isInstance).map(Function.class::cast).toList();
        functionNodes = List.copyOf(functions);
        classes = declarations.stream().filter(CppClass.class::isInstance).map(CppClass.class::cast).toList();
        classNodes = List.copyOf(classes);
    }

    /** The sole traversal role, in preprocessed source order for a parsed unit. */
    public List<Node> declarations() {
        return declarations;
    }

    /** False if only deterministic legacy bucket order could be reconstructed. */
    public boolean declarationSequenceKnown() {
        return sequenceKnown;
    }

    /** A compatibility projection retaining the same function instances. */
    public List<Function> functions() {
        return functions;
    }

    /** A compatibility projection retaining the same class instances. */
    public List<CppClass> classes() {
        return classes;
    }

    @Override
    public Map<Property<?>, Object> properties() {
        // Ordinary units need no additional wire metadata. Persist uncertainty when migrating old data.
        return sequenceKnown ? Map.of() : Map.of(Properties.DECLARATION_SEQUENCE_KNOWN, false);
    }

    @Override
    public List<Node> children(final String tag) {
        return switch (tag) {
            case Identifiers.DECLARATION -> declarations;
            // Legacy roles are projections only: the descriptor set never traverses them twice.
            case Identifiers.FUNCTION -> functionNodes;
            case Identifiers.CPP_CLASS -> classNodes;
            case null, default -> Collections.emptyList();
        };
    }

    @Override public Type type() { return TYPE; }
    @Override public Optional<Fragment> fragment() { return Optional.ofNullable(fragment); }

    private static boolean validDeclarations(final List<? extends Node> nodes) {
        final Set<Node> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        return nodes.stream().allMatch(node -> node != null
            && node.type().isSubtypeOf(DeclarationOccurrenceType.INSTANCE) && seen.add(node));
    }

    private record Sequence(List<Node> nodes, boolean known) { }

    private static Sequence mergeLegacy(final List<? extends Function> functions,
                                        final List<? extends CppClass> classes) {
        final var grouped = new ArrayList<Node>(functions.size() + classes.size());
        grouped.addAll(functions);
        grouped.addAll(classes);
        if (functions.isEmpty() || classes.isEmpty()) {
            return new Sequence(grouped, true);
        }

        if (grouped.stream().allMatch(node -> node.property(Properties.TOKEN_ORDINAL).isPresent())) {
            final var ordered = grouped.stream().sorted(Comparator.comparingInt(
                node -> node.property(Properties.TOKEN_ORDINAL).orElseThrow())).toList();
            if (strictOrdinals(ordered) && preservesBuckets(ordered, functions, classes)) {
                return new Sequence(ordered, true);
            }
            // Conflicting logical positions do not become trustworthy just because physical offsets differ.
            return new Sequence(grouped, false);
        }

        // Physical positions are comparable only within one actual source occurrence and without overlap.
        // Equal source names, repeated includes and projected macro ranges are not sufficient evidence.
        if (grouped.stream().allMatch(node -> node.fragment().isPresent())) {
            final Source source = grouped.getFirst().fragment().orElseThrow().source();
            if (grouped.stream().allMatch(node -> node.fragment().orElseThrow().source() == source)) {
                final var ordered = grouped.stream().sorted(Comparator.comparingInt(
                    node -> node.fragment().orElseThrow().begin().offset())).toList();
                int end = -1;
                boolean separated = true;
                for (final Node node : ordered) {
                    final Fragment range = node.fragment().orElseThrow();
                    if (range.begin().offset() < end || range.begin().offset() >= range.end().offset()) {
                        separated = false;
                        break;
                    }
                    end = range.end().offset();
                }
                if (separated && strictOrdinals(ordered) && preservesBuckets(ordered, functions, classes)) {
                    return new Sequence(ordered, true);
                }
            }
        }
        return new Sequence(grouped, false);
    }

    private static boolean strictOrdinals(final List<Node> nodes) {
        int previous = -1;
        for (final Node node : nodes) {
            final var ordinal = node.property(Properties.TOKEN_ORDINAL);
            if (ordinal.isPresent()) {
                if (ordinal.orElseThrow() <= previous) {
                    return false;
                }
                previous = ordinal.orElseThrow();
            }
        }
        return true;
    }

    private static boolean preservesBuckets(final List<Node> ordered, final List<? extends Function> functions,
                                            final List<? extends CppClass> classes) {
        return ordered.stream().filter(Function.class::isInstance).toList().equals(functions)
            && ordered.stream().filter(CppClass.class::isInstance).toList().equals(classes);
    }

    private static final class TranslationUnitType implements Type {
        private static final Set<ChildDescriptor> CHILDREN = ChildDescriptor.builder()
            .list(DeclarationOccurrenceType.INSTANCE, Identifiers.DECLARATION).create();
        private static final Set<AbstractType> PARENTS = Set.of(NodeType.INSTANCE);
        private static final Set<Property<?>> PROPERTIES = Set.of(Properties.DECLARATION_SEQUENCE_KNOWN);

        @Override public String name() { return Identifiers.TRANSLATION_UNIT; }
        @Override public Set<ChildDescriptor> children() { return CHILDREN; }
        @Override public Set<AbstractType> parents() { return PARENTS; }
        @Override public Set<Property<?>> properties() { return PROPERTIES; }
        @Override public Builder builder() { return new TranslationUnitBuilder(); }
    }

    /** Builds either a canonical declaration list or historical buckets, but never both. */
    public static final class TranslationUnitBuilder implements Builder {
        private Fragment fragment;
        private List<Node> declarations;
        private List<Function> functions;
        private List<CppClass> classes;
        private Boolean sequenceKnown;

        /** Historical builder API. */
        public TranslationUnitBuilder setFunctions(final List<? extends Function> items) {
            if (!setChildren(Identifiers.FUNCTION, List.copyOf(items))) {
                throw new IllegalArgumentException("Invalid or mixed translation unit children");
            }
            return this;
        }

        /** Sets the sole canonical declaration role. */
        public TranslationUnitBuilder setDeclarations(final List<? extends Node> items) {
            if (!setChildren(Identifiers.DECLARATION, List.copyOf(items))) {
                throw new IllegalArgumentException("Invalid or mixed translation unit children");
            }
            return this;
        }

        @Override public void setFragment(final Fragment range) {
            fragment = Objects.requireNonNull(range, "fragment");
        }

        @Override
        public <T> boolean setProperty(final Property<T> key, final T value) {
            if (Properties.DECLARATION_SEQUENCE_KNOWN.equals(key) && value instanceof Boolean known) {
                sequenceKnown = known;
                return true;
            }
            return false;
        }

        @Override
        public boolean setChildren(final String tag, final List<Node> nodes) {
            if (!validDeclarations(nodes)) {
                return false;
            }
            if (Identifiers.DECLARATION.equals(tag)) {
                if (functions != null || classes != null) {
                    return false;
                }
                declarations = List.copyOf(nodes);
                return true;
            }
            if (declarations != null) {
                return false;
            }
            if (Identifiers.FUNCTION.equals(tag) && nodes.stream().allMatch(Function.class::isInstance)) {
                functions = nodes.stream().map(Function.class::cast).toList();
                return true;
            }
            if (Identifiers.CPP_CLASS.equals(tag) && nodes.stream().allMatch(CppClass.class::isInstance)) {
                classes = nodes.stream().map(CppClass.class::cast).toList();
                return true;
            }
            return false;
        }

        @Override public boolean valid() { return true; }

        @Override
        public TranslationUnit create() {
            final Sequence order = declarations != null ? new Sequence(declarations, true)
                : mergeLegacy(functions == null ? List.of() : functions, classes == null ? List.of() : classes);
            // A stored flag may preserve uncertainty, but never manufacture evidence for a legacy interleaving.
            return new TranslationUnit(fragment, new Sequence(order.nodes(), order.known() && !Boolean.FALSE.equals(sequenceKnown)));
        }
    }
}
