/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.graph;

import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Expression;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.ImplicitConversion;
import com.kniazkov.cpg.tree.Parameter;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** Immutable declaration-prefix proof, before any invocation facts are published. */
public record EffectiveArgumentPlan(boolean affected, EffectiveArguments.Status status,
                                    Optional<Function> target, Optional<Function> latest, List<Slot> slots) {
    public sealed interface Slot permits Written, Defaulted {
        int position();
        Expression source();
        ComputedType type();
    }

    public record Written(int position, Expression source, ComputedType type) implements Slot {
        public Written {
            requireSlot(position, source, type);
        }
    }

    /** References the original default and existing conversion, not a new application node. */
    public record Defaulted(int position, Expression source, ComputedType type,
                            Parameter parameter, Optional<ImplicitConversion> conversion) implements Slot {
        public Defaulted {
            requireSlot(position, source, type);
            Objects.requireNonNull(parameter);
            Objects.requireNonNull(conversion);
            if (parameter.defaultArgument().orElse(null) != source) {
                throw new IllegalArgumentException("Default plan must reference the original expression");
            }
        }
    }

    public EffectiveArgumentPlan {
        Objects.requireNonNull(status);
        Objects.requireNonNull(target);
        Objects.requireNonNull(latest);
        slots = List.copyOf(slots);
        if (status == EffectiveArguments.Status.UNPROVEN
            ? target.isPresent() || latest.isPresent() || !slots.isEmpty()
            : target.isEmpty() || latest.isEmpty()) {
            throw new IllegalArgumentException("Inconsistent effective argument plan");
        }
        boolean omitted = false;
        for (int index = 0; index < slots.size(); index++) {
            final Slot slot = slots.get(index);
            if (slot.position() != index || omitted && slot instanceof Written) {
                throw new IllegalArgumentException("Plan positions must be contiguous with trailing defaults");
            }
            omitted |= slot instanceof Defaulted;
        }
        if (omitted && !affected) throw new IllegalArgumentException("An omitted slot requires a default");
    }

    /** No target/slots are exposed when proof is incomplete. */
    public static EffectiveArgumentPlan unproven(final boolean affected) {
        return new EffectiveArgumentPlan(affected, EffectiveArguments.Status.UNPROVEN,
            Optional.empty(), Optional.empty(), List.of());
    }

    private static void requireSlot(final int position, final Expression source, final ComputedType type) {
        if (position < 0) throw new IllegalArgumentException("Negative argument position");
        Objects.requireNonNull(source);
        Objects.requireNonNull(type);
    }
}
