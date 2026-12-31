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
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Function;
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

    /**
     * Derives the injected name in the actual class body, without another
     * DECLARES edge or a duplicate syntax occurrence. The narrow class
     * grammar has the opening brace immediately after the class name.
     */
    public static Optional<CppClass> injectedClassName(final Graph graph, final Scope scope, final Node use) {
        final var syntax = graph.incoming(scope, Relation.HAS_SCOPE);
        if (syntax.size() != 1 || !(syntax.iterator().next() instanceof CppClass clazz)
            || !(graph.parent(clazz).orElse(null) instanceof TranslationUnit unit)
            || !syntaxInjectedName(unit, clazz) || !valid(graph, clazz)
            || !graph.treeNodes().contains(use) || use.property(Properties.TOKEN_ORDINAL).isEmpty()
            || !graph.property(use, Properties.TOKEN_ORDINAL).equals(use.property(Properties.TOKEN_ORDINAL))
            || use.property(Properties.TOKEN_ORDINAL).orElseThrow() <= clazz.property(Properties.DECLARATION_ORDER).orElseThrow()
            || !graph.property(clazz, Properties.TOKEN_ORDINAL).equals(clazz.property(Properties.TOKEN_ORDINAL))
            || !graph.property(clazz, Properties.DECLARATION_ORDER).equals(clazz.property(Properties.DECLARATION_ORDER))) return Optional.empty();
        final Scope enclosing = owner(graph, clazz);
        if (enclosing == null || !bodyScope(graph, clazz, enclosing) || single(graph, clazz, Relation.HAS_SCOPE) != scope
            || !scopeReaches(graph, use, scope)) return Optional.empty();
        Node member = use;
        while (graph.parent(member).orElse(null) != clazz) {
            member = graph.parent(member).orElse(null);
            if (member == null) return Optional.empty();
        }
        if (!clazz.members().contains(member)) return Optional.empty();
        final var visible = visible(graph, enclosing, clazz.name(), use, null);
        if (visible == null || ordered(graph, visible).isEmpty()) return Optional.empty();
        return prefix(graph, enclosing, visible).filter(proof -> proof.latest() == clazz && proof.definition() == clazz)
            .map(Prefix::definition);
    }

    /**
     * Syntax-category evidence before scopes/typing exist. This is deliberately
     * separate from the committed semantic proof above.
     */
    static boolean syntaxInjectedName(final TranslationUnit unit, final CppClass clazz) {
        if (!unit.declarationSequenceKnown() || !clazz.isDefinition() || !unit.classes().contains(clazz)) return false;
        final int actual = unit.declarations().indexOf(clazz);
        if (actual < 0 || unit.declarations().subList(0, actual).stream().anyMatch(node ->
            node instanceof Declaration group && group.isTypedef()
                && group.declarators().stream().anyMatch(alias -> alias.name().equals(clazz.name())))) return false;
        final int position = unit.classes().indexOf(clazz);
        int previous = -1;
        for (final CppClass occurrence : unit.classes().subList(0, position + 1)) {
            if (!occurrence.name().equals(clazz.name())) continue;
            final int ordinal = occurrence.property(Properties.TOKEN_ORDINAL).orElse(-1);
            if (ordinal <= previous || occurrence.property(Properties.DECLARATION_ORDER).orElse(-1) != ordinal + 1
                || !compatible(clazz, occurrence) || !noRecovery(occurrence)
                || occurrence != clazz && occurrence.isDefinition()) return false;
            previous = ordinal;
        }
        return true;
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

    /** Completeness at a use is distinct from the identity of its named type. */
    enum Completeness { COMPLETE, INCOMPLETE, UNKNOWN }

    /**
     * A strictly proved outside-class prefix. In particular, a missing body
     * in an unproved or damaged prefix must not become a negative proof.
     * This path is usable before the current typing pass commits its edges.
     */
    static Completeness completeness(final Graph graph, final CppClass anchor, final Node use) {
        final var visible = completionPrefix(graph, anchor, use);
        if (visible.isEmpty()) return Completeness.UNKNOWN;
        return visible.stream().anyMatch(CppClass::isDefinition) ? Completeness.COMPLETE : Completeness.INCOMPLETE;
    }

    /**
     * The completeness rule of a written function definition, including only the
     * immediate containing class's member-specification exception. This is not
     * a general class-scope completeness query.
     */
    static Completeness functionCompleteness(final Graph graph, final CppClass anchor,
                                              final Function function) {
        if (anchor == null || !graph.treeNodes().contains(function)
            || function.bodyOptional().isEmpty() || function.declarator().isEmpty()
            || function.suffix().isEmpty()
            || graph.declarationKind(function).orElse(null) != DeclarationKind.DEFINITION
            || function.property(Properties.TOKEN_ORDINAL).isEmpty()
            || !graph.property(function, Properties.TOKEN_ORDINAL).equals(function.property(Properties.TOKEN_ORDINAL))) {
            return Completeness.UNKNOWN;
        }
        final Node syntax = graph.parent(function).orElse(null);
        final Scope owner = owner(graph, anchor);
        final TranslationUnit unit = owner == null ? null : unit(graph, owner);
        if (unit == null || !unit.declarationSequenceKnown() || !scopeReaches(graph, function, owner)) {
            return Completeness.UNKNOWN;
        }
        if (syntax == unit && unit.declarations().contains(function)
            && graph.incoming(function, Relation.DECLARES).equals(Set.of(owner))) {
            return completeness(graph, anchor, function);
        }
        if (!(syntax instanceof CppClass member) || !member.members().contains(function)
            || graph.parent(member).orElse(null) != unit || owner(graph, member) != owner
            || !member.isDefinition() || !valid(graph, member) || !bodyScope(graph, member, owner)
            || ordered(graph, List.of(member)).isEmpty()
            || !graph.property(member, Properties.TOKEN_ORDINAL).equals(member.property(Properties.TOKEN_ORDINAL))
            || !graph.property(member, Properties.DECLARATION_ORDER).equals(member.property(Properties.DECLARATION_ORDER))
            || !graph.incoming(function, Relation.DECLARES).equals(Set.of(single(graph, member, Relation.HAS_SCOPE)))) {
            return Completeness.UNKNOWN;
        }
        final int position = unit.declarations().indexOf(member);
        final var all = unit.classes().stream().filter(clazz -> clazz.name().equals(anchor.name())).toList();
        if (position < 0 || ordered(graph, all).isEmpty() || all.stream().anyMatch(clazz ->
            !graph.property(clazz, Properties.TOKEN_ORDINAL).equals(clazz.property(Properties.TOKEN_ORDINAL))
                || !graph.property(clazz, Properties.DECLARATION_ORDER).equals(clazz.property(Properties.DECLARATION_ORDER)))) {
            return Completeness.UNKNOWN;
        }
        // Only the exact containing class is complete within its own member
        // definition; later classes and unrelated forward declarations are not.
        final var prior = all.stream().filter(clazz -> unit.declarations().indexOf(clazz) < position
            || clazz == member).toList();
        final var actual = visible(graph, owner, anchor.name(), function, null);
        if (actual == null || !actual.equals(prior) || actual.isEmpty()
            || actual.stream().anyMatch(clazz -> !valid(graph, clazz)
                || clazz.isDefinition() && !bodyScope(graph, clazz, owner))) return Completeness.UNKNOWN;
        final var proof = prefix(graph, owner, actual).filter(p -> p.anchor() == anchor).orElse(null);
        return proof == null ? Completeness.UNKNOWN
            : proof.definition() == null ? Completeness.INCOMPLETE : Completeness.COMPLETE;
    }

    /** The equivalent proof for a committed (possibly imported) type graph. */
    static Completeness completeness(final Graph graph, final ComputedType type, final Node use) {
        if (type.kind() != ComputedType.Kind.CLASS
            || !(single(graph, type, Relation.TYPE_DECLARATION) instanceof CppClass anchor)) return Completeness.UNKNOWN;
        final ComputedType base = AddressCompatibility.unqualified(graph, type);
        if (base == null || single(graph, base, Relation.TYPE_DECLARATION) != anchor
            || single(graph, anchor, Relation.HAS_TYPE) != base) return Completeness.UNKNOWN;
        final var visible = completionPrefix(graph, anchor, use);
        if (visible.isEmpty() || visible.stream().anyMatch(clazz -> single(graph, clazz, Relation.HAS_TYPE) != base)) {
            return Completeness.UNKNOWN;
        }
        return visible.stream().anyMatch(CppClass::isDefinition) ? Completeness.COMPLETE : Completeness.INCOMPLETE;
    }

    private static List<CppClass> completionPrefix(final Graph graph, final CppClass anchor, final Node use) {
        if (anchor == null || !graph.treeNodes().contains(use) || use.property(Properties.TOKEN_ORDINAL).isEmpty()
            || !graph.property(use, Properties.TOKEN_ORDINAL).equals(use.property(Properties.TOKEN_ORDINAL))) return List.of();
        final Scope owner = owner(graph, anchor);
        final TranslationUnit unit = owner == null ? null : unit(graph, owner);
        if (unit == null || !unit.declarationSequenceKnown() || !scopeReaches(graph, use, owner)) return List.of();
        Node enclosing = use;
        for (Node parent = graph.parent(enclosing).orElse(null); parent != unit;
             parent = graph.parent(enclosing).orElse(null)) {
            // The current class's member-specification exception is a
            // separate rule, not a consequence of its name being declared.
            if (parent == null || parent instanceof CppClass || parent instanceof TranslationUnit) return List.of();
            enclosing = parent;
        }
        final int position = unit.declarations().indexOf(enclosing);
        if (position < 0 || enclosing instanceof CppClass) return List.of();
        final var all = unit.classes().stream().filter(clazz -> clazz.name().equals(anchor.name())).toList();
        if (ordered(graph, all).isEmpty() || all.stream().anyMatch(clazz ->
            !graph.property(clazz, Properties.TOKEN_ORDINAL).equals(clazz.property(Properties.TOKEN_ORDINAL))
                || !graph.property(clazz, Properties.DECLARATION_ORDER).equals(clazz.property(Properties.DECLARATION_ORDER)))) {
            return List.of();
        }
        final var actual = visible(graph, owner, anchor.name(), use, null);
        // A class name is declared before its body ends. Only an earlier
        // enclosing TU occurrence proves its whole definition has ended.
        final var prior = all.stream().filter(clazz -> unit.declarations().indexOf(clazz) < position).toList();
        if (actual == null || !actual.equals(prior) || actual.isEmpty()
            || actual.stream().anyMatch(clazz -> !valid(graph, clazz)
                || clazz.isDefinition() && !bodyScope(graph, clazz, owner))) return List.of();
        return prefix(graph, owner, actual).filter(p -> p.anchor() == anchor).isPresent() ? actual : List.of();
    }

    private static boolean scopeReaches(final Graph graph, final Node use, final Scope owner) {
        // Imported facts can attach multiple scopes or invent an enclosing
        // scope owned by an unrelated syntax occurrence. Do not use the
        // ordinary scope convenience method, which assumes a prepared graph.
        final Set<Node> ancestors = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        Scope nearest = null;
        for (Node node = use; node != null; node = graph.parent(node).orElse(null)) {
            if (!ancestors.add(node)) return false;
            final var scopes = graph.edges(node).stream().filter(edge -> edge.relation() == Relation.HAS_SCOPE).toList();
            if (scopes.size() > 1) return false;
            if (nearest == null && !scopes.isEmpty()) {
                if (!(scopes.getFirst().node() instanceof Scope actual)) return false;
                nearest = actual;
            }
        }
        final Set<Scope> seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (Scope scope = nearest; scope != null && seen.add(scope); ) {
            final Set<Node> syntax = graph.incoming(scope, Relation.HAS_SCOPE);
            if (syntax.size() != 1 || !ancestors.contains(syntax.iterator().next())) return false;
            if (scope == owner) return true;
            final Node enclosing = single(graph, scope, Relation.PARENT_SCOPE);
            scope = enclosing instanceof Scope parent ? parent : null;
        }
        return false;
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

    static boolean valid(final Graph graph, final CppClass clazz) {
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
