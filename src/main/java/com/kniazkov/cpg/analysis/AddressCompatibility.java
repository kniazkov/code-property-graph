/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.AddressOf;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.ComputedType.Kind;
import com.kniazkov.cpg.tree.CvQualifiers;
import com.kniazkov.cpg.tree.Expression;
import com.kniazkov.cpg.tree.Grouping;
import java.util.function.Function;

/** The proven subset of pointer compatibility for a directly formed object address. */
final class AddressCompatibility {
    enum Result {
        SAME, ADD_CV, REMOVE_CV, DIFFERENT_POINTEE, UNKNOWN;

        boolean compatible() { return this == SAME || this == ADD_CV; }
        boolean rejected() { return this == REMOVE_CV || this == DIFFERENT_POINTEE; }
    }

    private AddressCompatibility() { }

    static Expression ungroup(final Expression expression) {
        Expression current = expression;
        while (current instanceof Grouping group) {
            current = group.expression();
        }
        return current;
    }

    static boolean address(final Expression expression) { return ungroup(expression) instanceof AddressOf; }

    static Result compare(final ComputedType target, final ComputedType source,
                          final Function<ComputedType, ComputedType> element,
                          final Function<ComputedType, ComputedType> unqualified) {
        if (target == null || source == null || target.kind() != Kind.POINTER || source.kind() != Kind.POINTER) {
            return Result.UNKNOWN;
        }
        final ComputedType wanted = element.apply(target);
        final ComputedType actual = element.apply(source);
        if (wanted == null || actual == null) {
            return Result.UNKNOWN;
        }
        if (wanted == actual) {
            return Result.SAME; // Top-level cv on the destination pointer is not pointee cv.
        }
        final ComputedType wantedBase = unqualified.apply(wanted);
        final ComputedType actualBase = unqualified.apply(actual);
        if (wantedBase != null && wantedBase == actualBase) {
            // Only immediate pointee qualification is changed. No nested type reconstruction.
            if (wanted.qualifiers() == actual.qualifiers()) {
                return Result.UNKNOWN; // Duplicate noncanonical type identities are not conversion evidence.
            }
            return wanted.qualifiers().includes(actual.qualifiers()) ? Result.ADD_CV : Result.REMOVE_CV;
        }
        if (wanted.kind() == Kind.CLASS || actual.kind() == Kind.CLASS || wanted.kind() == Kind.VOID
            || actual.kind() == Kind.VOID || wanted.kind() == Kind.POINTER || actual.kind() == Kind.POINTER) {
            // Base classes, void*, and general multi-level qualification conversions are later tasks.
            return Result.UNKNOWN;
        }
        return wanted.kind() != actual.kind() ? Result.DIFFERENT_POINTEE : Result.UNKNOWN;
    }

    static ComputedType related(final Graph graph, final ComputedType type, final Relation relation) {
        final var edges = graph.edges(type).stream().filter(edge -> edge.relation() == relation).toList();
        return edges.size() == 1 && edges.getFirst().node() instanceof ComputedType value ? value : null;
    }

    static ComputedType unqualified(final Graph graph, final ComputedType type) {
        if (type.qualifiers() == CvQualifiers.NONE) {
            return type;
        }
        final ComputedType base = related(graph, type, Relation.TYPE_UNQUALIFIED);
        if (base == null || base.kind() != type.kind() || base.qualifiers() != CvQualifiers.NONE) {
            return null;
        }
        if (type.kind() == Kind.POINTER) {
            final ComputedType element = related(graph, type, Relation.TYPE_ELEMENT);
            if (element == null || related(graph, base, Relation.TYPE_ELEMENT) != element) {
                return null;
            }
        }
        return base;
    }
}
