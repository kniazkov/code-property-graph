/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis.dataflow;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * The pointwise powerset domain for reaching definitions, lifted with an unreachable state.
 * Each analysis supplies a finite universe of locations and definition identifiers. Neither is
 * tied to syntax nodes or a language. Keys and identifiers must have stable equality and hash codes.
 *
 * @param <L> the storage location identifier type
 * @param <D> the definition identifier type
 */
public final class ReachingDefinitions<L, D> implements JoinSemilattice<ReachingDefinitions.State<L, D>> {

    private final State<L, D> unreachable = new State<>(false, Map.of());

    @Override
    public State<L, D> bottom() {
        return unreachable;
    }

    /** Returns a reachable state whose map omits locations with no definitions. */
    public State<L, D> reachable(final Map<L, Set<D>> definitions) {
        return new State<>(true, definitions);
    }

    @Override
    public boolean lessOrEqual(final State<L, D> left, final State<L, D> right) {
        if (!left.reachable()) {
            return true;
        }
        if (!right.reachable()) {
            return false;
        }
        for (final var entry : left.definitions().entrySet()) {
            if (!right.definitionsAt(entry.getKey()).containsAll(entry.getValue())) {
                return false;
            }
        }
        return true;
    }

    @Override
    public State<L, D> join(final State<L, D> left, final State<L, D> right) {
        // Bottom represents an absent path, not a reachable path with an empty environment.
        if (!left.reachable()) {
            return right;
        }
        if (!right.reachable() || left.equals(right)) {
            return left;
        }
        final var merged = new HashMap<>(left.definitions());
        right.definitions().forEach((location, definitions) ->
            merged.merge(location, definitions, ReachingDefinitions::union));
        return reachable(merged);
    }

    private static <D> Set<D> union(final Set<D> left, final Set<D> right) {
        final var result = new HashSet<>(left);
        result.addAll(right);
        return result;
    }

    /**
     * Immutable flow state. Missing locations have the empty set; reachability is tracked separately.
     *
     * @param reachable whether a path reaches this point
     * @param definitions reaching definition identifiers by location
     * @param <L> the storage location identifier type
     * @param <D> the definition identifier type
     */
    public record State<L, D>(boolean reachable, Map<L, Set<D>> definitions) {

        /** Takes a defensive snapshot of the map and every set. */
        public State {
            final var normalized = new HashMap<L, Set<D>>();
            Map.copyOf(definitions).forEach((location, entries) -> {
                final Set<D> copy = Set.copyOf(entries);
                // Normalize explicit empty sets so pointwise equality agrees with record equality.
                if (!copy.isEmpty()) {
                    normalized.put(location, copy);
                }
            });
            if (!reachable && !normalized.isEmpty()) {
                throw new IllegalArgumentException("An unreachable state cannot contain definitions");
            }
            definitions = Map.copyOf(normalized);
        }

        /** Returns the immutable set at a location, or the empty set if it is absent. */
        public Set<D> definitionsAt(final L location) {
            return definitions.getOrDefault(location, Set.of());
        }
    }
}
