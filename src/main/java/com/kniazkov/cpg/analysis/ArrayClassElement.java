/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.ComputedType.Kind;
import com.kniazkov.cpg.tree.CvQualifiers;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.function.Function;

/** Finds a class reached through only exact, known-bound array layers (or no array layer). */
final class ArrayClassElement {
    private ArrayClassElement() { }

    /** The current declaration pass uses exact interned identities before publishing edges. */
    static ComputedType leaf(final TypePool pool, final ComputedType type) {
        return leaf(type, pool::element);
    }

    /** A committed/imported graph must prove each exact element and its unqualified shape. */
    static ComputedType leaf(final Graph graph, final ComputedType type) {
        return leaf(type, array -> committedElement(graph, array));
    }

    private static ComputedType leaf(ComputedType type, final Function<ComputedType, ComputedType> element) {
        final Set<ComputedType> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        while (type != null && type.kind() == Kind.ARRAY) {
            // Unknown bounds are the distinct existing array-definition rule;
            // do not look through a pointer/reference or infer a bound.
            if (!seen.add(type) || type.arrayBound().isEmpty()) return null;
            type = element.apply(type);
        }
        return type != null && type.kind() == Kind.CLASS ? type : null;
    }

    private static ComputedType committedElement(final Graph graph, final ComputedType array) {
        final ComputedType actual = AddressCompatibility.related(graph, array, Relation.TYPE_ELEMENT);
        if (actual == null || actual.kind() != Kind.ARRAY && actual.kind() != Kind.CLASS) return null;
        final ComputedType base = unqualifiedArray(graph, array);
        final ComputedType elementBase = actual.kind() == Kind.ARRAY
            ? unqualifiedArray(graph, actual) : unqualifiedClass(graph, actual);
        // Array cv belongs to its element; each stripped layer must have the
        // same bound and its own unique, corresponding unqualified element.
        return base != null && elementBase != null && (base == array) == (actual == elementBase)
            && AddressCompatibility.related(graph, base, Relation.TYPE_ELEMENT) == elementBase ? actual : null;
    }

    private static ComputedType unqualifiedArray(final Graph graph, final ComputedType type) {
        if (type.kind() != Kind.ARRAY || type.qualifiers() != CvQualifiers.NONE) return null;
        final var edges = graph.edges(type).stream().filter(edge -> edge.relation() == Relation.TYPE_UNQUALIFIED).toList();
        if (edges.isEmpty()) return type;
        if (edges.size() != 1 || !(edges.getFirst().node() instanceof ComputedType base)
            || base == type || base.kind() != Kind.ARRAY || base.qualifiers() != CvQualifiers.NONE
            || !base.arrayBound().equals(type.arrayBound())
            || graph.edges(base).stream().anyMatch(edge -> edge.relation() == Relation.TYPE_UNQUALIFIED)) return null;
        return base;
    }

    private static ComputedType unqualifiedClass(final Graph graph, final ComputedType type) {
        final ComputedType base = AddressCompatibility.unqualified(graph, type);
        if (base == null || graph.edges(base).stream().anyMatch(edge -> edge.relation() == Relation.TYPE_UNQUALIFIED)) return null;
        return base;
    }
}
