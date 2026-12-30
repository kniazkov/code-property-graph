/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.graph;

import com.kniazkov.cpg.tree.Expression;
import com.kniazkov.cpg.tree.Parameter;
import java.util.List;
import java.util.Objects;

/** Persisted default availability at one function declaration, not a call argument list. */
public record DefaultArguments(Status status, List<Slot> slots) {
    public enum Status {
        /** The complete supported declaration prefix has been proved, even if its default set is empty. */
        COMPLETE,
        /** No availability claim is made for an incomplete or unsupported prefix. */
        UNPROVEN
    }

    /** A signature position and the actual earlier or current written parameter owning its expression. */
    public record Slot(int position, Parameter parameter) {
        public Slot {
            Objects.requireNonNull(parameter);
            if (position < 0 || parameter.defaultArgument().isEmpty()) {
                throw new IllegalArgumentException("A default slot requires an actual written expression");
            }
        }

        public Expression expression() {
            return parameter.defaultArgument().orElseThrow();
        }
    }

    public DefaultArguments {
        Objects.requireNonNull(status);
        slots = List.copyOf(slots);
        if (status == Status.UNPROVEN && !slots.isEmpty()) {
            throw new IllegalArgumentException("Unproved availability cannot publish slots");
        }
        for (int index = 1; index < slots.size(); index++) {
            if (slots.get(index - 1).position() >= slots.get(index).position()) {
                throw new IllegalArgumentException("Default slots must be in signature order");
            }
        }
    }
}
