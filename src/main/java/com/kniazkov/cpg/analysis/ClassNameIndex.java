/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.DeclarationKind;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.AlternativeNode;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Scope;
import com.kniazkov.cpg.tree.SyntaxError;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Position-sensitive named class identity, independent of the selected analysis products. */
public final class ClassNameIndex {

    private ClassNameIndex() { }

    /** A compatible visible prefix: first declaration, latest name occurrence and optional complete body. */
    record Prefix(CppClass anchor, CppClass latest, CppClass definition) { }

    /** Returns the lexical occurrence, not the canonical type anchor. */
    static Optional<Node> target(final Graph graph, final Scope owner, final List<Node> visible, final Node use) {
        if (visible.isEmpty() || visible.stream().anyMatch(node -> !(node instanceof CppClass))) {
            return Optional.empty();
        }
        final var actual = visible(graph, owner, ((CppClass) visible.getFirst()).name(), use, null);
        if (actual == null || actual.size() != visible.size() || !actual.containsAll(visible)) return Optional.empty();
        return prefix(graph, owner, actual).map(Prefix::latest).map(node -> (Node) node);
    }

    /** The first compatible declaration visible from this actual occurrence (including itself). */
    static CppClass anchor(final Graph graph, final CppClass occurrence) {
        final Scope owner = owner(graph, occurrence);
        if (owner == null) {
            // Historical standalone type passes can retain an isolated syntax identity,
            // but cannot use an unproved owner to merge multiple names.
            return graph.incoming(occurrence, Relation.DECLARES).isEmpty()
                && graph.property(occurrence, Properties.TOKEN_ORDINAL).isEmpty()
                && graph.treeNodes().stream().filter(CppClass.class::isInstance).map(CppClass.class::cast)
                    .filter(node -> node.name().equals(occurrence.name())).count() == 1 ? occurrence : null;
        }
        final var visible = visible(graph, owner, occurrence.name(), occurrence, occurrence);
        return visible == null ? null : prefix(graph, owner, visible).map(Prefix::anchor).orElse(null);
    }

    /**
     * Proves a single complete definition at the actual use of an existing class type.
     * An early TYPE_DECLARATION is canonical identity, not evidence that a later body is visible.
     */
    public static Optional<CppClass> visibleDefinition(final Graph graph, final ComputedType type,
                                                        final Node use) {
        if (type.kind() != ComputedType.Kind.CLASS || !graph.treeNodes().contains(use)) return Optional.empty();
        final var anchors = graph.edges(type).stream().filter(edge -> edge.relation() == Relation.TYPE_DECLARATION).toList();
        if (anchors.size() != 1 || !(anchors.getFirst().node() instanceof CppClass anchor)) return Optional.empty();
        final Scope owner = owner(graph, anchor);
        if (owner == null) return Optional.empty();
        final var visible = visible(graph, owner, anchor.name(), use, null);
        if (visible == null) return Optional.empty();
        final ComputedType base = AddressCompatibility.unqualified(graph, type);
        if (base == null || single(graph, base, Relation.TYPE_DECLARATION) != anchor
            || single(graph, anchor, Relation.HAS_TYPE) != base) return Optional.empty();
        return prefix(graph, owner, visible).filter(p -> p.anchor() == anchor)
            .map(Prefix::definition).filter(definition -> single(graph, definition, Relation.HAS_TYPE) == base
                && bodyScope(graph, definition, owner));
    }

    private static Node single(final Graph graph, final Node node, final Relation relation) {
        final var edges = graph.edges(node).stream().filter(edge -> edge.relation() == relation).toList();
        return edges.size() == 1 ? edges.getFirst().node() : null;
    }

    private static TranslationUnit unit(final Graph graph, final Scope owner) {
        final var syntax = graph.incoming(owner, Relation.HAS_SCOPE);
        return syntax.size() == 1 && syntax.iterator().next() instanceof TranslationUnit unit
            && single(graph, unit, Relation.HAS_SCOPE) == owner ? unit : null;
    }

    private static Scope owner(final Graph graph, final CppClass clazz) {
        final var syntax = graph.parent(clazz).orElse(null);
        final Set<Node> scopes = graph.incoming(clazz, Relation.DECLARES);
        if (!(syntax instanceof TranslationUnit) || scopes.size() != 1
            || !(scopes.iterator().next() instanceof Scope scope)) return null;
        return unit(graph, scope) == syntax ? scope : null;
    }

    private static boolean bodyScope(final Graph graph, final CppClass clazz, final Scope owner) {
        return single(graph, clazz, Relation.HAS_SCOPE) instanceof Scope scope
            && graph.incoming(scope, Relation.HAS_SCOPE).equals(Set.of(clazz))
            && single(graph, scope, Relation.PARENT_SCOPE) == owner;
    }

    private static List<CppClass> visible(final Graph graph, final Scope owner, final String name,
                                          final Node use, final CppClass include) {
        final TranslationUnit unit = unit(graph, owner);
        if (unit == null) return null;
        final var result = new ArrayList<CppClass>();
        // The syntax sequence is authoritative. A malformed imported scope
        // cannot silently omit an earlier class or attach a foreign class.
        for (final var edge : graph.edges(owner)) {
            if (edge.relation() == Relation.DECLARES && edge.node() instanceof CppClass clazz
                && clazz.name().equals(name) && !unit.classes().contains(clazz)) return null;
        }
        for (final CppClass clazz : unit.classes()) {
            if (!clazz.name().equals(name)) continue;
            final var position = clazz == include ? DeclarationVisibility.VISIBLE
                : DeclarationVisibility.at(graph, clazz, use, false);
            if (position == DeclarationVisibility.UNKNOWN) return null;
            if (position == DeclarationVisibility.VISIBLE) {
                if (owner(graph, clazz) != owner) return null;
                result.add(clazz);
            }
        }
        return result;
    }

    private static Optional<Prefix> prefix(final Graph graph, final Scope owner, final List<CppClass> visible) {
        if (visible.isEmpty() || visible.stream().anyMatch(clazz -> owner(graph, clazz) != owner)) return Optional.empty();
        if (visible.size() == 1) {
            // Keep the historic single syntax identity even when a damaged body
            // prevents proving completion; never use that body for member effects.
            final CppClass only = visible.getFirst();
            return Optional.of(new Prefix(only, only, complete(graph, only) ? only : null));
        }
        final var ordered = ordered(graph, visible);
        if (ordered.isEmpty()) return Optional.empty();
        final CppClass first = ordered.getFirst();
        CppClass definition = null;
        for (final CppClass clazz : ordered) {
            if (!valid(graph, clazz) || !compatible(first, clazz)) return Optional.empty();
            if (clazz.isDefinition()) {
                if (definition != null) return Optional.empty();
                definition = clazz;
            }
        }
        return Optional.of(new Prefix(first, ordered.getLast(), definition));
    }

    /** Sort only exact modern positions; historical mixed/unknown order is not a merge proof. */
    static List<CppClass> ordered(final Graph graph, final List<CppClass> declarations) {
        if (declarations.isEmpty()
            || !(graph.parent(declarations.getFirst()).orElse(null) instanceof TranslationUnit unit)
            || !unit.declarationSequenceKnown()
            || declarations.stream().anyMatch(clazz -> graph.parent(clazz).orElse(null) != unit)) return List.of();
        if (declarations.stream().anyMatch(node -> node.property(Properties.TOKEN_ORDINAL).isEmpty()
            || node.property(Properties.DECLARATION_ORDER).isEmpty()
            || node.property(Properties.DECLARATION_ORDER).orElseThrow()
                != node.property(Properties.TOKEN_ORDINAL).orElseThrow() + 1)) return List.of();
        final var result = declarations.stream().sorted(Comparator.comparingInt(
            node -> node.property(Properties.TOKEN_ORDINAL).orElseThrow())).toList();
        for (int i = 1; i < result.size(); i++) {
            if (result.get(i - 1).property(Properties.TOKEN_ORDINAL).equals(
                result.get(i).property(Properties.TOKEN_ORDINAL))) return List.of();
        }
        // The persisted token order and structural declaration order must agree.
        return unit.classes().stream().filter(declarations::contains).toList().equals(result) ? result : List.of();
    }

    static boolean compatible(final CppClass first, final CppClass next) {
        return (first.key() == CppClass.Key.UNION) == (next.key() == CppClass.Key.UNION);
    }

    private static boolean valid(final Graph graph, final CppClass clazz) {
        return graph.declarationKind(clazz).orElse(null) == (clazz.isDefinition()
            ? DeclarationKind.TYPE_DEFINITION : DeclarationKind.TYPE_DECLARATION) && noRecovery(clazz);
    }

    private static boolean complete(final Graph graph, final CppClass clazz) {
        if (!clazz.isDefinition()) return false;
        if (valid(graph, clazz)) return true;
        // Legacy imported single-definition graphs may have no declaration kind.
        // Modern absence means unproved; even older trees must have no recovery.
        if (graph.declarationKind(clazz).isPresent()
            || graph.property(clazz, Properties.TOKEN_ORDINAL).isPresent()) return false;
        return noRecovery(clazz);
    }

    private static boolean noRecovery(final CppClass clazz) {
        final var pending = new ArrayDeque<Node>();
        pending.push(clazz);
        while (!pending.isEmpty()) {
            final Node node = pending.pop();
            if (node instanceof SyntaxError) return false;
            final List<? extends Node> rejected = node instanceof AlternativeNode choice ? choice.alternatives() : List.of();
            for (final var role : node.type().children()) {
                for (final Node child : node.children(role.tag())) {
                    if (rejected.stream().noneMatch(candidate -> candidate == child)) pending.push(child);
                }
            }
        }
        return true;
    }
}
