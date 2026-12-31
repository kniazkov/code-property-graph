/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.graph;

import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.CvQualifiers;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.SyntaxError;
import com.kniazkov.cpg.tree.Scope;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** One same-region array entity may refine its outer bound without changing any written type. */
final class ArrayCompletionProof {
    private ArrayCompletionProof() { }

    static Optional<Graph.ArrayCompletion> prove(final Graph graph, final List<Declarator> declarations) {
        if (declarations.size() < 2) return Optional.empty();
        final var first = declarations.getFirst();
        final var group = graph.parent(first).orElse(null);
        if (group == null || !(graph.parent(group).orElse(null) instanceof TranslationUnit unit)
            || !unit.declarationSequenceKnown()) return Optional.empty();
        final var scopes = graph.edges(unit).stream().filter(edge -> edge.relation() == Relation.HAS_SCOPE).toList();
        if (scopes.size() != 1 || !(scopes.getFirst().node() instanceof Scope scope)
            || !graph.incoming(scope, Relation.HAS_SCOPE).equals(Set.of(unit)) || !bucket(unit, first.name()).equals(declarations)) return Optional.empty();
        final var types = new ArrayList<ComputedType>();
        int previous = -1;
        for (final var declaration : declarations) {
            final int ordinal = declaration.property(Properties.TOKEN_ORDINAL).orElse(-1);
            if (ordinal <= previous || !graph.property(declaration, Properties.TOKEN_ORDINAL)
                .equals(declaration.property(Properties.TOKEN_ORDINAL))
                || !graph.incoming(declaration, Relation.DECLARES).equals(Set.of(scope))) return Optional.empty();
            previous = ordinal;
            final var type = graph.completionArrayType(declaration).orElse(null);
            if (type == null || !provedShape(graph, type)) return Optional.empty();
            types.add(type);
        }
        if (types.stream().noneMatch(type -> type.arrayBound().isEmpty())
            || types.stream().noneMatch(type -> type.arrayBound().isPresent())) return Optional.empty();
        return compare(graph, declarations, types);
    }

    private static Optional<Graph.ArrayCompletion> compare(final Graph graph, final List<Declarator> declarations,
                                                            final List<ComputedType> types) {
        final var conflicts = new ArrayList<Declarator>();
        ComputedType complete = null;
        for (int i = 0; i < types.size(); i++) {
            final var current = types.get(i);
            if (current.arrayBound().isPresent() && complete == null) complete = current;
            boolean conflict = false;
            for (int j = 0; j < i; j++) {
                final var prior = types.get(j);
                if (prior == current) continue;
                final var left = target(graph, prior, Relation.TYPE_ELEMENT);
                final var right = target(graph, current, Relation.TYPE_ELEMENT);
                if (left != right) {
                    if (!graph.differentOrdinaryObjectTypes(left, right)) return Optional.empty();
                    conflict = true;
                } else if (prior.arrayBound().equals(current.arrayBound())) {
                    // Two independent imported vertices are not canonical identity.
                    return Optional.empty();
                } else if (prior.arrayBound().isPresent() && current.arrayBound().isPresent()) {
                    conflict = true;
                }
            }
            if (conflict) conflicts.add(declarations.get(i));
        }
        return Optional.of(new Graph.ArrayCompletion(conflicts.isEmpty() ? complete : null, conflicts));
    }

    static List<Node> bucket(final TranslationUnit unit, final String name) {
        final var result = new ArrayList<Node>();
        for (final Node occurrence : unit.declarations()) {
            if (occurrence instanceof Declaration group) {
                group.declarators().stream().filter(item -> item.name().equals(name)).forEach(result::add);
            } else if (occurrence.property(Properties.NAME).filter(name::equals).isPresent()
                || occurrence instanceof SyntaxError error
                    && error.rejectedHeader().filter(header -> header.name().name().equals(name)).isPresent()) {
                result.add(occurrence);
            }
        }
        return result;
    }

    /** Reject missing/ambiguous qualifiers and element links, including imported cyclic shapes. */
    private static boolean provedShape(final Graph graph, final ComputedType root) {
        final Set<Node> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (ComputedType type = root; type != null && seen.add(type); ) {
            final var effective = graph.effectiveCvQualifiers(type).orElse(null);
            if (effective == null) return false;
            final var base = unqualified(graph, type, effective);
            if (base == null) return false;
            if (type.kind() != ComputedType.Kind.ARRAY && type.kind() != ComputedType.Kind.POINTER) return true;
            final var element = target(graph, type, Relation.TYPE_ELEMENT);
            if (element == null) return false;
            final var baseElement = target(graph, base, Relation.TYPE_ELEMENT);
            if (type.kind() == ComputedType.Kind.ARRAY) {
                final var cv = graph.effectiveCvQualifiers(element).orElse(null);
                if (cv == null || baseElement != unqualified(graph, element, cv)) return false;
            } else if (baseElement != element) return false;
            type = element;
        }
        return false;
    }

    private static ComputedType unqualified(final Graph graph, final ComputedType type, final CvQualifiers effective) {
        final var edges = graph.edges(type).stream().filter(edge -> edge.relation() == Relation.TYPE_UNQUALIFIED).toList();
        if (effective == CvQualifiers.NONE) return edges.isEmpty() ? type : null;
        if (edges.size() != 1 || !(edges.getFirst().node() instanceof ComputedType base)
            || base == type || base.kind() != type.kind() || base.qualifiers() != CvQualifiers.NONE
            || !base.arrayBound().equals(type.arrayBound())
            || graph.effectiveCvQualifiers(base).orElse(null) != CvQualifiers.NONE
            || graph.edges(base).stream().anyMatch(edge -> edge.relation() == Relation.TYPE_UNQUALIFIED)) return null;
        return base;
    }

    private static ComputedType target(final Graph graph, final ComputedType source, final Relation relation) {
        final var edges = graph.edges(source).stream().filter(edge -> edge.relation() == relation).toList();
        return edges.size() == 1 && edges.getFirst().node() instanceof ComputedType type ? type : null;
    }
}
