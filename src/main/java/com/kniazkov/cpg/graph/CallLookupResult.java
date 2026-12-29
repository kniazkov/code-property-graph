/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.graph;

import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Scope;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** Ordinary called-name lookup before overload selection or argument-dependent lookup. */
public record CallLookupResult(Status status, Optional<Scope> scope, List<Function> candidates) {
    public enum Status {
        /** All visible function occurrences from the first matching lexical scope. */
        FOUND,
        /** A proven nonfunction name in the first matching scope prevents further ordinary lookup. */
        HIDDEN,
        /** The lexical name search cannot be proved; no candidate set is available. */
        UNPROVEN,
        /** No visible name was found by ordinary lexical lookup. */
        NOT_FOUND
    }

    public CallLookupResult {
        Objects.requireNonNull(status);
        Objects.requireNonNull(scope);
        candidates = List.copyOf(candidates);
        if ((status == Status.FOUND) != !candidates.isEmpty()
            || (status == Status.FOUND || status == Status.HIDDEN) && scope.isEmpty()
            || status == Status.NOT_FOUND && scope.isPresent()) {
            throw new IllegalArgumentException("Inconsistent called-name lookup result");
        }
    }

    /** Orders actual occurrences, retaining the graph's snapshot order only for tied legacy positions. */
    public static List<Function> orderedOccurrences(final Graph graph, final List<Function> candidates) {
        if (candidates.size() < 2) return List.copyOf(candidates);
        final Comparator<Function> position = Comparator.comparingInt(function ->
            function.property(Properties.TOKEN_ORDINAL).orElseGet(() ->
                graph.property(function, Properties.DECLARATION_OFFSET).orElseGet(() ->
                    function.fragment().map(fragment -> fragment.begin().offset()).orElse(Integer.MAX_VALUE))));
        final var sorted = new ArrayList<>(candidates);
        sorted.sort(position);
        // Modern declarations have distinct token ordinals. Only historical
        // snapshots may need a deterministic structural fallback for tied positions.
        for (int index = 1; index < sorted.size(); index++) {
            if (position.compare(sorted.get(index - 1), sorted.get(index)) == 0) {
                final var order = new IdentityHashMap<Function, Integer>();
                int ordinal = 0;
                for (final var node : graph.nodes()) {
                    if (node instanceof Function function) order.put(function, ordinal++);
                }
                sorted.sort(position.thenComparingInt(function -> order.getOrDefault(function, Integer.MAX_VALUE)));
                break;
            }
        }
        return List.copyOf(sorted);
    }
}
