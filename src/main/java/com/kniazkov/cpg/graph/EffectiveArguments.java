/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.graph;

import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.DefaultApplication;
import com.kniazkov.cpg.tree.Expression;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.ImplicitConversion;
import com.kniazkov.cpg.tree.Parameter;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** Immutable effective argument projection; no slot changes the written argument list. */
public record EffectiveArguments(Status status, Optional<Function> target, List<Slot> slots) {
    public enum Status {
        /** A complete positional list was proved for the actual visible target. */
        COMPLETE,
        /** No effective argument list or target was proved. */
        UNPROVEN
    }

    public sealed interface Slot permits Written, Defaulted {
        int position();
        Expression source();
        ComputedType type();
    }

    /** The actual written call argument, with no contextual copy. */
    public record Written(int position, Expression source, ComputedType type) implements Slot {
        public Written {
            requireSlot(position, source, type);
        }
    }

    /** An independent application, referencing the original declaration and expression. */
    public record Defaulted(int position, Expression source, ComputedType type, DefaultApplication application,
                            Parameter parameter, Optional<ImplicitConversion> conversion) implements Slot {
        public Defaulted {
            requireSlot(position, source, type);
            Objects.requireNonNull(application);
            Objects.requireNonNull(parameter);
            Objects.requireNonNull(conversion);
            if (application.position() != position || parameter.defaultArgument().orElse(null) != source) {
                throw new IllegalArgumentException("Defaulted slot must refer to its actual original expression");
            }
        }
    }

    public EffectiveArguments {
        Objects.requireNonNull(status);
        Objects.requireNonNull(target);
        slots = List.copyOf(slots);
        if (status == Status.UNPROVEN ? target.isPresent() || !slots.isEmpty() : target.isEmpty()) {
            throw new IllegalArgumentException("Inconsistent effective argument proof");
        }
        boolean defaults = false;
        for (int index = 0; index < slots.size(); index++) {
            final Slot slot = slots.get(index);
            if (slot.position() != index || defaults && slot instanceof Written) {
                throw new IllegalArgumentException("Effective argument slots must be contiguous with trailing defaults");
            }
            defaults |= slot instanceof Defaulted;
        }
    }

    private static void requireSlot(final int position, final Expression source, final ComputedType type) {
        if (position < 0) throw new IllegalArgumentException("Negative argument position");
        Objects.requireNonNull(source);
        Objects.requireNonNull(type);
    }
}
