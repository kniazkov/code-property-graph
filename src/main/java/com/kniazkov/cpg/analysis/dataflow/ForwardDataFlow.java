/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis.dataflow;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiFunction;
import java.util.function.Function;

/** Computes the least fixed point of a forward data-flow problem without depending on a graph representation. */
public final class ForwardDataFlow {

    private ForwardDataFlow() {
    }

    /**
     * Solves a problem with stable successors, a finite set of points, and a monotone transfer over a
     * finite-height domain. Bottom is never passed to transfer: absent paths cannot generate facts.
     * Each seed contributes to its point's input even on graphs with incoming back edges.
     *
     * @param lattice the abstract domain
     * @param seeds initial contributions to one or more points
     * @param successors the intraprocedural successor function chosen by the caller
     * @param transfer the pure point transfer function
     * @param <P> the program point type, with stable equality and hash code
     * @param <S> the immutable abstract state type
     * @return snapshots of the input and output states; absent points read as bottom
     */
    public static <P, S> Result<P, S> solve(final JoinSemilattice<S> lattice, final Map<P, S> seeds,
                                             final Function<? super P, ? extends Iterable<P>> successors,
                                             final BiFunction<? super P, ? super S, ? extends S> transfer) {
        Objects.requireNonNull(successors, "successors");
        Objects.requireNonNull(transfer, "transfer");
        final S bottom = Objects.requireNonNull(lattice.bottom(), "bottom");
        final var inputs = new HashMap<P, S>();
        final var outputs = new HashMap<P, S>();
        final var queue = new ArrayDeque<P>();
        final var queued = new HashSet<P>();
        seeds.forEach((point, seed) -> {
            Objects.requireNonNull(point, "seed point");
            Objects.requireNonNull(seed, "seed state");
            if (!seed.equals(bottom)) {
                inputs.put(point, seed);
                queue.addLast(point);
                queued.add(point);
            }
        });
        while (!queue.isEmpty()) {
            final P point = queue.removeFirst();
            queued.remove(point);
            final S out = Objects.requireNonNull(transfer.apply(point, inputs.get(point)), "transfer result");
            if (out.equals(outputs.getOrDefault(point, bottom))) {
                continue;
            }
            outputs.put(point, out);
            for (final P next : successors.apply(point)) {
                Objects.requireNonNull(next, "successor");
                final S old = inputs.getOrDefault(next, bottom);
                if (!lattice.lessOrEqual(out, old)) {
                    inputs.put(next, lattice.join(old, out));
                    // A pending point sees its latest joined input, so duplicate queue entries are unnecessary.
                    if (queued.add(next)) {
                        queue.addLast(next);
                    }
                }
            }
        }
        return new Result<>(bottom, inputs, outputs);
    }

    /**
     * Immutable result of the fixed-point computation.
     *
     * @param bottom the state at points with no contributions
     * @param inputs inputs that differ from bottom, keyed by point
     * @param outputs outputs that differ from bottom, keyed by point
     * @param <P> the program point type
     * @param <S> the immutable abstract state type
     */
    public record Result<P, S>(S bottom, Map<P, S> inputs, Map<P, S> outputs) {

        /** Takes immutable snapshots of the result maps. */
        public Result {
            Objects.requireNonNull(bottom, "bottom");
            inputs = Map.copyOf(inputs);
            outputs = Map.copyOf(outputs);
        }

        /** Returns the state before the transfer at a point. */
        public S inputAt(final P point) {
            return inputs.getOrDefault(point, bottom);
        }

        /** Returns the state after the transfer at a point. */
        public S outputAt(final P point) {
            return outputs.getOrDefault(point, bottom);
        }
    }
}
