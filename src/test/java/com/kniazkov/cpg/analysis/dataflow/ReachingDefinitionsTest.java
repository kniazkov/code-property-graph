/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis.dataflow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ReachingDefinitionsTest {

    private final ReachingDefinitions<String, Integer> lattice = new ReachingDefinitions<>();

    @Test
    void inclusionAndUnionArePointwiseRatherThanGlobal() {
        final var left = lattice.reachable(Map.of("x", Set.of(1, 2), "y", Set.of(3)));
        final var right = lattice.reachable(Map.of("x", Set.of(2, 3), "z", Set.of(4)));
        final var larger = lattice.reachable(Map.of("x", Set.of(1, 2, 3), "y", Set.of(3), "z", Set.of(4)));
        assertFalse(lattice.lessOrEqual(left, right));
        assertFalse(lattice.lessOrEqual(right, left));
        assertTrue(lattice.lessOrEqual(lattice.reachable(Map.of("x", Set.of(2))), left));
        assertFalse(lattice.lessOrEqual(lattice.reachable(Map.of("y", Set.of(2))), left));
        assertEquals(larger, lattice.join(left, right));
        assertTrue(lattice.lessOrEqual(left, larger));
        assertTrue(lattice.lessOrEqual(right, larger));
        assertFalse(lattice.lessOrEqual(larger, left));
    }

    @Test
    void reachableEmptyStateIsNotBottomAndExplicitEmptySetsNormalize() {
        final var empty = lattice.reachable(Map.of());
        final var bottom = lattice.bottom();
        assertTrue(empty.reachable());
        assertFalse(bottom.reachable());
        assertNotEquals(bottom, empty);
        assertTrue(lattice.lessOrEqual(bottom, empty));
        assertFalse(lattice.lessOrEqual(empty, bottom));
        assertEquals(empty, lattice.reachable(Map.of("x", Set.of())));
        assertEquals(Set.of(), empty.definitionsAt("x"));
        assertThrows(IllegalArgumentException.class,
            () -> new ReachingDefinitions.State<>(false, Map.of("x", Set.of(1))));
    }

    @Test
    void joinSatisfiesLawsAndIsLeastAmongUpperBoundsOnTheFiniteExample() {
        final var states = new ArrayList<ReachingDefinitions.State<String, Integer>>();
        states.add(lattice.bottom());
        // Enumerate the full domain for two locations and two definition IDs.
        final var subsets = List.of(Set.<Integer>of(), Set.of(1), Set.of(2), Set.of(1, 2));
        for (final var x : subsets) {
            for (final var y : subsets) {
                states.add(lattice.reachable(Map.of("x", x, "y", y)));
            }
        }
        for (final var a : states) {
            assertEquals(a, lattice.join(lattice.bottom(), a));
            assertEquals(a, lattice.join(a, lattice.bottom()));
            assertEquals(a, lattice.join(a, a));
            for (final var b : states) {
                final var merged = lattice.join(a, b);
                assertEquals(merged, lattice.join(b, a));
                assertTrue(lattice.lessOrEqual(a, merged));
                assertTrue(lattice.lessOrEqual(b, merged));
                assertEquals(a.equals(b), lattice.lessOrEqual(a, b) && lattice.lessOrEqual(b, a));
                for (final var c : states) {
                    assertEquals(lattice.join(merged, c), lattice.join(a, lattice.join(b, c)));
                    if (lattice.lessOrEqual(a, c) && lattice.lessOrEqual(b, c)) {
                        assertTrue(lattice.lessOrEqual(merged, c));
                    }
                }
            }
        }
    }

    @Test
    void snapshotsSetsAndMapAndDoesNotChangeEitherInputWhenJoining() {
        final var suppliedSet = new HashSet<>(Set.of(1));
        final var suppliedMap = new HashMap<>(Map.<String, Set<Integer>>of("x", suppliedSet));
        final var left = lattice.reachable(suppliedMap);
        final var right = lattice.reachable(Map.of("x", Set.of(2), "y", Set.of(3)));
        suppliedSet.add(99);
        suppliedMap.clear();
        final var merged = lattice.join(left, right);
        assertEquals(Map.of("x", Set.of(1)), left.definitions());
        assertEquals(Map.of("x", Set.of(2), "y", Set.of(3)), right.definitions());
        assertEquals(Map.of("x", Set.of(1, 2), "y", Set.of(3)), merged.definitions());
        assertThrows(UnsupportedOperationException.class, () -> merged.definitions().clear());
        assertThrows(UnsupportedOperationException.class, () -> merged.definitionsAt("x").add(99));
    }
}
