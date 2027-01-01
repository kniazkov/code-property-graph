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
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Identifier;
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

    private static ClassOccurrenceReplay replay(final Graph graph) {
        return ClassOccurrenceReplay.hasClaims(graph) ? new UnresolvedNameShadows(graph).occurrences()
            : new ClassOccurrenceReplay(graph, null);
    }

    /** A malformed imported class claim must not expose an earlier outer callable. */
    public static boolean blocksImportedClaim(final Graph graph, final Scope scope, final String name, final Node use) {
        return graph.blocksDeferredInlineName(scope,name,use)
            || ClassOccurrenceReplay.hasClaims(graph) && replay(graph).visible(scope, name, use, null) == null;
    }


    /** True only for an independently replayed actual written class declaration token. */
    public static boolean verifiedIntroducedOccurrence(final Graph graph, final Identifier node) {
        return ClassOccurrenceReplay.hasClaims(graph) && replay(graph).accepted(node);
    }

    /** A compatible visible prefix: first declaration, latest name occurrence and optional complete body. */
    record Prefix(Node anchor, Node latest, CppClass definition) { }

    /** Returns the lexical occurrence, not the canonical type anchor. */
    static Optional<Node> target(final Graph graph, final Scope owner, final List<Node> visible, final Node use) {
        return target(graph, owner, visible, use, replay(graph));
    }

    static Optional<Node> target(final Graph graph, final Scope owner, final List<Node> visible, final Node use,
                                 final ClassOccurrenceReplay replay) {
        if (visible.isEmpty() || visible.stream().anyMatch(node -> !(node instanceof CppClass) && !replay.accepted(node))) {
            return Optional.empty();
        }
        final String name = visible.getFirst().property(Properties.NAME).orElseThrow();
        final var explicit = visible(graph, owner, name, use, null);
        if (explicit == null) return Optional.empty();
        final var introduced = replay.visible(owner, name, use, null);
        if (introduced == null) return Optional.empty();
        final var actual = new ArrayList<Node>(explicit);
        actual.addAll(introduced);
        if (actual.size() != visible.size() || !actual.containsAll(visible)) return Optional.empty();
        return mixedPrefix(graph, owner, explicit, introduced, replay, use, null).map(Prefix::latest);
    }

    /**
     * Derives the injected name in the actual class body, without another
     * DECLARES edge or a duplicate syntax occurrence. The narrow class
     * grammar has the opening brace immediately after the class name.
     */
    public static Optional<CppClass> injectedClassName(final Graph graph, final Scope scope, final Node use) {
        return injectedClassName(graph, scope, use, replay(graph));
    }

    static Optional<CppClass> injectedClassName(final Graph graph, final Scope scope, final Node use,
                                                final ClassOccurrenceReplay replay) {
        final var syntax = graph.incoming(scope, Relation.HAS_SCOPE);
        if (syntax.size() != 1 || !(syntax.iterator().next() instanceof CppClass clazz)
            || !(PendingInlineClassNames.isInline(graph,clazz) ? InlineClassWitness.committed(graph,clazz)!=null
                : syntaxInjectedName(graph.parent(clazz).orElse(null),clazz)) || !valid(graph, clazz)
            || !graph.treeNodes().contains(use) || use.property(Properties.TOKEN_ORDINAL).isEmpty()
            || !graph.property(use, Properties.TOKEN_ORDINAL).equals(use.property(Properties.TOKEN_ORDINAL))
            || use.property(Properties.TOKEN_ORDINAL).orElseThrow() <= clazz.property(Properties.DECLARATION_ORDER).orElseThrow()
            || !graph.property(clazz, Properties.TOKEN_ORDINAL).equals(clazz.property(Properties.TOKEN_ORDINAL))
            || !graph.property(clazz, Properties.DECLARATION_ORDER).equals(clazz.property(Properties.DECLARATION_ORDER))) return Optional.empty();
        final Scope enclosing = owner(graph, clazz);
        if (enclosing == null || !bodyScope(graph, clazz, enclosing) || single(graph, clazz, Relation.HAS_SCOPE) != scope
            || !scopeReaches(graph, use, scope)
            || graph.parent(clazz).orElse(null) instanceof Block && !exactLocalPath(graph, use, scope)) return Optional.empty();
        Node member = use;
        while (graph.parent(member).orElse(null) != clazz) {
            member = graph.parent(member).orElse(null);
            if (member == null) return Optional.empty();
        }
        if (!clazz.members().contains(member)) return Optional.empty();
        final var visible = visible(graph, enclosing, clazz.name(), use, null);
        if (visible == null || ordered(graph, visible).isEmpty()) return Optional.empty();
        final var introduced = replay.visible(enclosing, clazz.name(), use, null);
        if (introduced == null) return Optional.empty();
        return mixedPrefix(graph, enclosing, visible, introduced, replay, use, null).filter(proof -> proof.latest() == clazz && proof.definition() == clazz)
            .map(Prefix::definition);
    }

    /**
     * Syntax-category evidence before scopes/typing exist. This is deliberately
     * separate from the committed semantic proof above.
     */
    static boolean syntaxInjectedName(final Node owner, final CppClass clazz) {
        final var sequence = sequence(owner);
        if (sequence == null || !clazz.isDefinition()) return false;
        final int actual = sequence.indexOf(clazz);
        if (actual < 0 || sequence.subList(0, actual).stream().anyMatch(node ->
            node instanceof Declaration group && (group.namedClassSpecifier().filter(inline -> inline.name().equals(clazz.name())).isPresent()
                || group.isTypedef() && group.declarators().stream().anyMatch(alias -> alias.name().equals(clazz.name())))
                || node instanceof CppClass earlier && earlier.members().stream().anyMatch(member -> member instanceof Declaration marked
                    && marked.memberElaboratedTypedefKey().isPresent() && marked.typeIdentifier().filter(name->name.name().equals(clazz.name())).isPresent()))) return false;
        int previous = -1;
        for (final Node node : sequence.subList(0, actual + 1)) {
            if (!(node instanceof CppClass occurrence) || !occurrence.name().equals(clazz.name())) continue;
            final int ordinal = occurrence.property(Properties.TOKEN_ORDINAL).orElse(-1);
            if (ordinal <= previous || occurrence.property(Properties.DECLARATION_ORDER).orElse(-1) != ordinal + 1
                || !compatible(clazz, occurrence) || !noRecovery(occurrence)
                || occurrence != clazz && occurrence.isDefinition()) return false;
            previous = ordinal;
        }
        return true;
    }

    /** The first compatible declaration visible from this actual occurrence (including itself). */
    static Node anchor(final Graph graph, final Node occurrence) {
        if (occurrence instanceof CppClass inline && PendingInlineClassNames.isInline(graph,inline)
            && InlineClassWitness.committed(graph,inline)==null) return null;
        final var replay = replay(graph);
        if (occurrence instanceof Identifier name) return replay.accepted(name) ? name : null;
        if (!(occurrence instanceof CppClass clazz)) return null;
        final Scope owner = owner(graph, clazz);
        if (owner == null) {
            // Historical standalone type passes can retain an isolated syntax identity,
            // but cannot use an unproved owner to merge multiple names.
            return !(graph.parent(occurrence).orElse(null) instanceof Block)
                && graph.incoming(occurrence, Relation.DECLARES).isEmpty()
                && graph.property(occurrence, Properties.TOKEN_ORDINAL).isEmpty()
                && graph.treeNodes().stream().filter(CppClass.class::isInstance).map(CppClass.class::cast)
                    .filter(node -> node.name().equals(clazz.name())).count() == 1 ? occurrence : null;
        }
        final var visible = visible(graph, owner, clazz.name(), clazz, clazz);
        final var introduced = replay.visible(owner, clazz.name(), clazz, null);
        return visible == null || introduced == null ? null
            : mixedPrefix(graph, owner, visible, introduced, replay, clazz, clazz).map(Prefix::anchor).orElse(null);
    }

    /**
     * Proves a single complete definition at the actual use of an existing class type.
     * An early TYPE_DECLARATION is canonical identity, not evidence that a later body is visible.
     */
    public static Optional<CppClass> visibleDefinition(final Graph graph, final ComputedType type,
                                                        final Node use) {
        if (type.kind() != ComputedType.Kind.CLASS || !graph.treeNodes().contains(use)) return Optional.empty();
        final var anchors = graph.edges(type).stream().filter(edge -> edge.relation() == Relation.TYPE_DECLARATION).toList();
        if (anchors.size() != 1) return Optional.empty();
        final Node anchor = anchors.getFirst().node();
        if (anchor instanceof Identifier) return introducedDefinition(graph, type, anchor, use);
        if (!(anchor instanceof CppClass clazz)) return Optional.empty();
        final Scope owner = owner(graph, clazz);
        if (owner == null || !canonicalExplicit(graph, clazz, owner)) return Optional.empty();
        final var visible = scopeSyntax(graph, owner) instanceof Block && !inlineAffected(graph,scopeSyntax(graph,owner),clazz.name())
            ? completionPrefix(graph, clazz, use) : visible(graph, owner, clazz.name(), use, null);
        if (visible == null || visible.isEmpty()) return Optional.empty();
        final ComputedType base = AddressCompatibility.unqualified(graph, type);
        if (base == null || single(graph, base, Relation.TYPE_DECLARATION) != anchor
            || single(graph, anchor, Relation.HAS_TYPE) != base) return Optional.empty();
        return prefix(graph, owner, visible).filter(p -> p.anchor() == anchor)
            .map(Prefix::definition).filter(definition -> single(graph, definition, Relation.HAS_TYPE) == base
                && bodyScope(graph, definition, owner) && (!PendingInlineClassNames.isInline(graph,definition)
                    || InlineClassWitness.completedAt(graph,definition,use)));
    }

    /** Completeness at a use is distinct from the identity of its named type. */
    enum Completeness { COMPLETE, INCOMPLETE, UNKNOWN }

    /**
     * A strictly proved outside-class prefix. In particular, a missing body
     * in an unproved or damaged prefix must not become a negative proof.
     * This path is usable before the current typing pass commits its edges.
     */
    static Completeness completeness(final Graph graph, final Node anchor, final Node use) {
        if (anchor instanceof Identifier) {
            final var proof = introducedCompletion(graph, anchor, use);
            return proof == null ? Completeness.UNKNOWN : proof.definition() == null ? Completeness.INCOMPLETE : Completeness.COMPLETE;
        }
        if (!(anchor instanceof CppClass clazz) || !canonicalExplicit(graph, clazz, owner(graph, clazz))) return Completeness.UNKNOWN;
        final Scope owner=owner(graph,clazz);
        if (owner!=null && inlineAffected(graph,scopeSyntax(graph,owner),clazz.name())) {
            final var prefix=inlineCompletion(graph,clazz,use);
            if (prefix==null) return Completeness.UNKNOWN;
            if (prefix.definition()==null) return Completeness.INCOMPLETE;
            final CppClass definition=prefix.definition();
            if(!PendingInlineClassNames.isInline(graph,definition) || InlineClassWitness.completedAt(graph,definition,use))
                return Completeness.COMPLETE;
            return directChild(graph,use,definition)!=null ? Completeness.INCOMPLETE : Completeness.UNKNOWN;
        }
        final var visible = completionPrefix(graph, clazz, use);
        if (visible.isEmpty()) return Completeness.UNKNOWN;
        return visible.stream().anyMatch(CppClass::isDefinition) ? Completeness.COMPLETE : Completeness.INCOMPLETE;
    }

    /**
     * The completeness rule of a written function definition, including only the
     * immediate containing class's member-specification exception. This is not
     * a general class-scope completeness query.
     */
    static Completeness functionCompleteness(final Graph graph, final Node occurrence,
                                              final Function function) {
        if (occurrence instanceof Identifier) return introducedFunctionCompleteness(graph, occurrence, function);
        if (!(occurrence instanceof CppClass anchor) || !canonicalExplicit(graph, anchor, owner(graph, anchor))
            || !graph.treeNodes().contains(function)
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
        if (type.kind() != ComputedType.Kind.CLASS) return Completeness.UNKNOWN;
        final Node occurrence = single(graph, type, Relation.TYPE_DECLARATION);
        if (occurrence instanceof Identifier) {
            final var proof = introducedCompletion(graph, occurrence, use);
            final ComputedType base = AddressCompatibility.unqualified(graph, type);
            if (proof == null || base == null || single(graph, base, Relation.TYPE_DECLARATION) != occurrence
                || single(graph, occurrence, Relation.HAS_TYPE) != base
                || !committedIntroducedPrefix(graph, occurrence, base, use)) return Completeness.UNKNOWN;
            return proof.definition() == null ? Completeness.INCOMPLETE : Completeness.COMPLETE;
        }
        if (!(occurrence instanceof CppClass anchor) || !canonicalExplicit(graph, anchor, owner(graph, anchor))) return Completeness.UNKNOWN;
        final ComputedType base = AddressCompatibility.unqualified(graph, type);
        if (base == null || single(graph, base, Relation.TYPE_DECLARATION) != anchor
            || single(graph, anchor, Relation.HAS_TYPE) != base) return Completeness.UNKNOWN;
        final var visible = completionPrefix(graph, anchor, use);
        if (visible.isEmpty() || visible.stream().anyMatch(clazz -> single(graph, clazz, Relation.HAS_TYPE) != base)) {
            return Completeness.UNKNOWN;
        }
        return visible.stream().anyMatch(CppClass::isDefinition) ? Completeness.COMPLETE : Completeness.INCOMPLETE;
    }

    static boolean canonicalExplicit(final Graph graph, final CppClass clazz, final Scope owner) {
        return (!PendingInlineClassNames.isInline(graph,clazz) || InlineClassWitness.committed(graph,clazz)!=null)
            && !graph.blocksDeferredInlineName(owner,clazz.name(),clazz)
            && (owner == null || !ClassOccurrenceReplay.hasClaims(graph)
            || !replay(graph).affects(owner, clazz.name()) || anchor(graph, clazz) == clazz);
    }

    private static Completeness introducedFunctionCompleteness(final Graph graph, final Node anchor, final Function function) {
        final var replay = replay(graph);
        final var occurrence = replay.occurrence(anchor);
        if (occurrence == null || !graph.treeNodes().contains(function)
            || function.bodyOptional().isEmpty() || function.declarator().isEmpty()
            || function.suffix().isEmpty() || graph.declarationKind(function).orElse(null) != DeclarationKind.DEFINITION
            || function.property(Properties.TOKEN_ORDINAL).isEmpty()
            || !graph.property(function, Properties.TOKEN_ORDINAL).equals(function.property(Properties.TOKEN_ORDINAL))
            || !exactLocalPath(graph, function, occurrence.owner())) return Completeness.UNKNOWN;
        final Node syntax = graph.parent(function).orElse(null);
        final TranslationUnit unit = unit(graph, occurrence.owner());
        if (syntax == unit && unit != null && unit.declarations().contains(function)
            && graph.incoming(function, Relation.DECLARES).equals(Set.of(occurrence.owner()))) {
            final var header = anchor instanceof Identifier token ? ElaboratedHeaderWitness.actual(graph, token) : null;
            if (header != null && header.function() == function) {
                // Replay proved absence at the first actual token. No class
                // definition can intervene in this supported direct header.
                return replay.knownHeaderEnd((Identifier) anchor, function) ? Completeness.INCOMPLETE : Completeness.UNKNOWN;
            }
            return completeness(graph, anchor, function);
        }
        if (!(syntax instanceof CppClass member) || unit == null || !member.members().contains(function)
            || graph.parent(member).orElse(null) != unit || owner(graph, member) != occurrence.owner()
            || !member.isDefinition() || !valid(graph, member) || !bodyScope(graph, member, occurrence.owner())
            || ordered(graph, List.of(member)).isEmpty()
            || !graph.incoming(function, Relation.DECLARES).equals(Set.of(single(graph, member, Relation.HAS_SCOPE))))
            return Completeness.UNKNOWN;
        final var explicit = visible(graph, occurrence.owner(), occurrence.name(), function, null);
        final var introduced = replay.visible(occurrence.owner(), occurrence.name(), function, null);
        final int position = unit.declarations().indexOf(member);
        if (position < 0 || explicit == null || introduced == null || explicit.stream().anyMatch(clazz ->
            unit.declarations().indexOf(clazz) > position || !valid(graph, clazz))) return Completeness.UNKNOWN;
        final var proof = mixedPrefix(graph, occurrence.owner(), explicit, introduced, replay, function, null).filter(p -> p.anchor() == anchor).orElse(null);
        return proof == null ? Completeness.UNKNOWN : proof.definition() == null ? Completeness.INCOMPLETE : Completeness.COMPLETE;
    }

    private static Prefix introducedCompletion(final Graph graph, final Node anchor, final Node use) {
        final var replay = replay(graph);
        final var entry = replay.occurrence(anchor);
        if (entry == null || !exactLocalPath(graph, use, entry.owner())
            || use.property(Properties.TOKEN_ORDINAL).isEmpty()
            || !graph.property(use, Properties.TOKEN_ORDINAL).equals(use.property(Properties.TOKEN_ORDINAL))) return null;
        final var owner = scopeSyntax(graph, entry.owner());
        final Node active = directChild(graph, use, owner);
        if (active == null || active instanceof CppClass) return null;
        for (Node node = use; node != active; node = graph.parent(node).orElse(null)) {
            if (node == null || node instanceof CppClass) return null;
        }
        final var explicit = visible(graph, entry.owner(), entry.name(), use, null);
        final var introduced = replay.visible(entry.owner(), entry.name(), use, null);
        if (explicit == null || introduced == null) return null;
        final var sequence = sequence(owner);
        final int position = sequence.indexOf(active);
        if (position < 0 || explicit.stream().anyMatch(clazz -> {
            final int i=sequence.indexOf(InlineClassWitness.item(graph,clazz));
            return i<0 || i>position || i==position && !InlineClassWitness.completedAt(graph,clazz,use);
        })) return null;
        return mixedPrefix(graph, entry.owner(), explicit, introduced, replay, use, null).filter(p -> p.anchor() == anchor).orElse(null);
    }

    private static Optional<CppClass> introducedDefinition(final Graph graph, final ComputedType type,
                                                           final Node anchor, final Node use) {
        final var proof = introducedCompletion(graph, anchor, use);
        final ComputedType base = AddressCompatibility.unqualified(graph, type);
        if (proof == null || proof.definition() == null || base == null
            || PendingInlineClassNames.isInline(graph,proof.definition()) && !InlineClassWitness.completedAt(graph,proof.definition(),use)
            || single(graph, base, Relation.TYPE_DECLARATION) != anchor
            || single(graph, anchor, Relation.HAS_TYPE) != base
            || !committedIntroducedPrefix(graph, anchor, base, use)) return Optional.empty();
        return Optional.of(proof.definition());
    }

    private static boolean committedIntroducedPrefix(final Graph graph, final Node anchor, final ComputedType base, final Node use) {
        final ClassOccurrence entry = replay(graph).occurrence(anchor);
        if (entry == null) return false;
        final var explicit = visible(graph, entry.owner(), entry.name(), use, null);
        return explicit != null && explicit.stream().allMatch(clazz -> single(graph, clazz, Relation.HAS_TYPE) == base);
    }

    private static Prefix inlineCompletion(final Graph graph, final CppClass anchor, final Node use) {
        final Scope owner=owner(graph,anchor);
        final var visible=visible(graph,owner,anchor.name(),use,null);
        return visible==null?null:prefix(graph,owner,visible).filter(p->p.anchor()==anchor).orElse(null);
    }

    private static List<CppClass> completionPrefix(final Graph graph, final CppClass anchor, final Node use) {
        if (anchor == null || !graph.treeNodes().contains(use) || use.property(Properties.TOKEN_ORDINAL).isEmpty()
            || !graph.property(use, Properties.TOKEN_ORDINAL).equals(use.property(Properties.TOKEN_ORDINAL))) return List.of();
        final Scope owner = owner(graph, anchor);
        if (owner != null && scopeSyntax(graph, owner) instanceof Block block) {
            final Node enclosing = directChild(graph, use, block);
            if (enclosing == null || enclosing instanceof CppClass || !exactLocalPath(graph, use, owner)) return List.of();
            // The current class member specification is a separate proof;
            // completion outside it requires an actual earlier local body.
            for (Node node = use; node != enclosing; node = graph.parent(node).orElse(null)) {
                if (node == null || node instanceof CppClass) return List.of();
            }
            final var actual = localVisible(graph, owner, block, anchor.name(), use, null);
            if (actual == null || actual.isEmpty() || actual.stream().anyMatch(clazz -> !valid(graph, clazz)
                || clazz.isDefinition() && !bodyScope(graph, clazz, owner))) return List.of();
            return prefix(graph, owner, actual).filter(p -> p.anchor() == anchor).isPresent() ? actual : List.of();
        }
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

    static Node single(final Graph graph, final Node node, final Relation relation) {
        final var edges = graph.edges(node).stream().filter(edge -> edge.relation() == relation).toList();
        return edges.size() == 1 ? edges.getFirst().node() : null;
    }

    /** The actual direct owner syntax, not a scope selected by matching a spelling. */
    static Node scopeSyntax(final Graph graph, final Scope scope) {
        final var syntax = graph.incoming(scope, Relation.HAS_SCOPE);
        if (syntax.size() != 1) return null;
        final Node node = syntax.iterator().next();
        return single(graph, node, Relation.HAS_SCOPE) == scope ? node : null;
    }

    static List<? extends Node> sequence(final Node owner) {
        return switch (owner) {
            case TranslationUnit unit when unit.declarationSequenceKnown() -> unit.declarations();
            case Block block -> block.statements();
            case null, default -> null;
        };
    }

    private static List<CppClass> classes(final Node owner) {
        final var sequence = sequence(owner);
        return sequence == null ? List.of() : sequence.stream().filter(CppClass.class::isInstance)
            .map(CppClass.class::cast).toList();
    }

    /** Explicit-class-only inventory. The B3 introduction sequence above is unchanged. */
    private static List<CppClass> explicitClasses(final Graph graph, final Node owner) {
        final var result=new ArrayList<CppClass>();
        for (final Node item:InlineClassWitness.explicitItems(owner)) {
            if (item instanceof CppClass clazz && !(owner instanceof CppClass)) result.add(clazz);
            else if (item instanceof Declaration group) group.namedClassSpecifier()
                .filter(clazz->InlineClassWitness.committed(graph,clazz)!=null).ifPresent(result::add);
        }
        return result;
    }

    private static boolean inlineAffected(final Graph graph,final Node owner,final String name) {
        return InlineClassWitness.explicitItems(owner).stream().anyMatch(item->item instanceof Declaration group
            && group.namedClassSpecifier().filter(clazz->clazz.name().equals(name)
                && InlineClassWitness.committed(graph,clazz)!=null).isPresent());
    }

    private static List<CppClass> inlineVisible(final Graph graph, final Scope owner, final Node syntax,
                                                final String name, final Node use, final CppClass include) {
        if (!exactLocalPath(graph,use,owner) || use.property(Properties.TOKEN_ORDINAL).isEmpty()
            || !graph.property(use,Properties.TOKEN_ORDINAL).equals(use.property(Properties.TOKEN_ORDINAL))) return null;
        final var items=InlineClassWitness.explicitItems(syntax);
        final int position=items.indexOf(directChild(graph,use,syntax));
        if(position<0 || items.subList(0,position).stream().anyMatch(SyntaxError.class::isInstance)) return null;
        final var all=explicitClasses(graph,syntax).stream().filter(clazz->clazz.name().equals(name)).toList();
        if(all.isEmpty() || ordered(graph,all).isEmpty()) return null;
        for(final var edge:graph.edges(owner)) if(edge.relation()==Relation.DECLARES && edge.node() instanceof CppClass clazz
            && clazz.name().equals(name) && !all.contains(clazz)) return null;
        final var result=new ArrayList<CppClass>();
        for(final CppClass clazz:all) {
            final int actual=items.indexOf(InlineClassWitness.item(graph,clazz));
            final var at=clazz==include?DeclarationVisibility.VISIBLE:DeclarationVisibility.at(graph,clazz,use,false);
            if(actual<0 || owner(graph,clazz)!=owner || at==DeclarationVisibility.UNKNOWN
                || actual<position && at!=DeclarationVisibility.VISIBLE || actual>position && at!=DeclarationVisibility.LATER
                || !graph.property(clazz,Properties.TOKEN_ORDINAL).equals(clazz.property(Properties.TOKEN_ORDINAL))
                || !graph.property(clazz,Properties.DECLARATION_ORDER).equals(clazz.property(Properties.DECLARATION_ORDER))) return null;
            if(at==DeclarationVisibility.VISIBLE) {
                if(!valid(graph,clazz) || clazz.isDefinition() && !bodyScope(graph,clazz,owner)) return null;
                result.add(clazz);
            }
        }
        return result;
    }

    static Node directChild(final Graph graph, final Node use, final Node parent) {
        Node child = use;
        for (Node enclosing = graph.parent(child).orElse(null); enclosing != null;
             enclosing = graph.parent(child).orElse(null)) {
            if (enclosing == parent) return child;
            child = enclosing;
        }
        return null;
    }

    /** Local identities require the entire real lexical path, not an imported shortcut. */
    static boolean exactLocalPath(final Graph graph, final Node use, final Scope required) {
        if (!graph.treeNodes().contains(use)) return false;
        Scope inner = null;
        boolean reached = false;
        for (Node node = use; node != null; node = graph.parent(node).orElse(null)) {
            if (node instanceof SyntaxError || node instanceof AlternativeNode) return false;
            final var scopes = graph.edges(node).stream().filter(edge -> edge.relation() == Relation.HAS_SCOPE).toList();
            final boolean expected = ScopePass.opensScope(graph, node);
            if (scopes.size() != (expected ? 1 : 0)) return false;
            if (expected) {
                if (!(scopes.getFirst().node() instanceof Scope actual) || scopeSyntax(graph, actual) != node
                    || inner != null && single(graph, inner, Relation.PARENT_SCOPE) != actual) return false;
                reached |= actual == required;
                inner = actual;
            }
            if (node instanceof TranslationUnit unit) {
                return reached && unit.declarationSequenceKnown() && inner != null
                    && graph.edges(inner).stream().noneMatch(edge -> edge.relation() == Relation.PARENT_SCOPE);
            }
        }
        return false;
    }

    private static TranslationUnit unit(final Graph graph, final Scope owner) {
        final var syntax = graph.incoming(owner, Relation.HAS_SCOPE);
        return syntax.size() == 1 && syntax.iterator().next() instanceof TranslationUnit unit
            && single(graph, unit, Relation.HAS_SCOPE) == owner ? unit : null;
    }

    static Scope owner(final Graph graph, final CppClass clazz) {
        if (PendingInlineClassNames.isInline(graph,clazz)) {
            final var site=InlineClassWitness.committed(graph,clazz);
            return site==null?null:site.scope();
        }
        final var syntax = graph.parent(clazz).orElse(null);
        final Set<Node> scopes = graph.incoming(clazz, Relation.DECLARES);
        if (scopes.size() != 1 || !(scopes.iterator().next() instanceof Scope scope)) return null;
        if (syntax instanceof Block block) {
            return block.statements().contains(clazz) && scopeSyntax(graph, scope) == block
                && exactLocalPath(graph, block, scope) ? scope : null;
        }
        return syntax instanceof TranslationUnit && unit(graph, scope) == syntax ? scope : null;
    }

    private static boolean bodyScope(final Graph graph, final CppClass clazz, final Scope owner) {
        return single(graph, clazz, Relation.HAS_SCOPE) instanceof Scope scope
            && graph.incoming(scope, Relation.HAS_SCOPE).equals(Set.of(clazz))
            && single(graph, scope, Relation.PARENT_SCOPE) == owner;
    }

    private static List<CppClass> visible(final Graph graph, final Scope owner, final String name,
                                          final Node use, final CppClass include) {
        if (graph.blocksDeferredInlineName(owner,name,use)) return null;
        final Node syntax=scopeSyntax(graph,owner);
        if (inlineAffected(graph,syntax,name)) return inlineVisible(graph,owner,syntax,name,use,include);
        if (syntax instanceof Block block) return localVisible(graph, owner, block, name, use, include);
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

    /** A local prefix uses the real block list plus modern logical boundaries. */
    private static List<CppClass> localVisible(final Graph graph, final Scope scope, final Block block,
                                               final String name, final Node use, final CppClass include) {
        if (graph.blocksDeferredInlineName(scope,name,use) || !exactLocalPath(graph, use, scope) || use.property(Properties.TOKEN_ORDINAL).isEmpty()
            || !graph.property(use, Properties.TOKEN_ORDINAL).equals(use.property(Properties.TOKEN_ORDINAL))) return null;
        final Node active = directChild(graph, use, block);
        final int position = block.statements().indexOf(active);
        if (position < 0 || block.statements().subList(0, position).stream().anyMatch(SyntaxError.class::isInstance)) return null;
        final var all = classes(block);
        if (!all.isEmpty() && ordered(graph, all).isEmpty()) return null;
        final var result = new ArrayList<CppClass>();
        for (final var edge : graph.edges(scope)) {
            if (edge.relation() == Relation.DECLARES && edge.node() instanceof CppClass clazz
                && clazz.name().equals(name) && !all.contains(clazz)) return null;
        }
        for (final CppClass clazz : all) {
            if (!clazz.name().equals(name)) continue;
            if (owner(graph, clazz) != scope) return null;
            final int actual = block.statements().indexOf(clazz);
            final var visible = clazz == include ? DeclarationVisibility.VISIBLE
                : DeclarationVisibility.at(graph, clazz, use, false);
            if (visible == DeclarationVisibility.UNKNOWN || actual < position && visible != DeclarationVisibility.VISIBLE
                || actual > position && visible != DeclarationVisibility.LATER) return null;
            if (visible == DeclarationVisibility.VISIBLE) {
                if (!valid(graph, clazz) || clazz.isDefinition() && !bodyScope(graph, clazz, scope)) return null;
                result.add(clazz);
            }
        }
        return result;
    }

    private static Optional<Prefix> prefix(final Graph graph, final Scope owner, final List<CppClass> visible) {
        if (visible.isEmpty() || visible.stream().anyMatch(clazz -> owner(graph, clazz) != owner)) return Optional.empty();
        if (visible.size() == 1) {
            if (scopeSyntax(graph, owner) instanceof Block && (ordered(graph, visible).isEmpty()
                || !valid(graph, visible.getFirst()))) return Optional.empty();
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

    private static Optional<Prefix> mixedPrefix(final Graph graph, final Scope owner, final List<CppClass> explicit,
                                                final List<Node> introduced, final ClassOccurrenceReplay replay,
                                                final Node use, final CppClass include) {
        if (introduced.isEmpty()) return prefix(graph, owner, explicit);
        if (introduced.size() != 1 || !explicit.isEmpty() && ordered(graph, explicit).isEmpty()) return Optional.empty();
        final Node first = introduced.getFirst();
        final ClassOccurrence entry = replay.occurrence(first);
        if (entry == null || entry.owner() != owner
            || !strictMixedOrder(graph, owner, entry.name(), use, include)) return Optional.empty();
        final int ordinal = first.property(Properties.TOKEN_ORDINAL).orElseThrow();
        final var syntax = sequence(scopeSyntax(graph, owner));
        final int position = syntax.indexOf(ClassOccurrenceReplay.item(graph, (Identifier) first));
        CppClass definition = null;
        for (final CppClass clazz : explicit) {
            if (owner(graph, clazz) != owner || !valid(graph, clazz) || syntax.indexOf(InlineClassWitness.item(graph,clazz)) <= position
                || clazz.property(Properties.TOKEN_ORDINAL).orElse(-1) <= ordinal
                || (clazz.key() == CppClass.Key.UNION) != "union".equals(entry.key())) return Optional.empty();
            if (clazz.isDefinition()) {
                if (definition != null || !bodyScope(graph, clazz, owner)) return Optional.empty();
                definition = clazz;
            }
        }
        final Node latest = explicit.isEmpty() ? first : explicit.getLast();
        return Optional.of(new Prefix(first, latest, definition));
    }

    static boolean strictMixedOrder(final Graph graph, final Scope owner, final String name, final Node use,
                                            final CppClass include) {
        final Node syntax = scopeSyntax(graph, owner);
        final var sequence = sequence(syntax);
        final Node active = directChild(graph, use, syntax);
        if (sequence == null || active == null) return false;
        final int position = sequence.indexOf(active);
        if (position < 0 || sequence.subList(0, position).stream().anyMatch(SyntaxError.class::isInstance)) return false;
        final var all = (inlineAffected(graph,syntax,name)?explicitClasses(graph,syntax):classes(syntax)).stream()
            .filter(clazz -> clazz.name().equals(name)).toList();
        if (!all.isEmpty() && ordered(graph, all).isEmpty()) return false;
        for (final CppClass clazz : all) {
            final int actual = sequence.indexOf(InlineClassWitness.item(graph,clazz));
            final var at = clazz == include ? DeclarationVisibility.VISIBLE : DeclarationVisibility.at(graph, clazz, use, false);
            if (owner(graph, clazz) != owner || at == DeclarationVisibility.VISIBLE && !valid(graph, clazz)
                || !graph.property(clazz, Properties.TOKEN_ORDINAL).equals(clazz.property(Properties.TOKEN_ORDINAL))
                || !graph.property(clazz, Properties.DECLARATION_ORDER).equals(clazz.property(Properties.DECLARATION_ORDER))
                || at == DeclarationVisibility.UNKNOWN || actual < position && at != DeclarationVisibility.VISIBLE
                || actual > position && at != DeclarationVisibility.LATER) return false;
        }
        return true;
    }

    /**
     * Category-only validation of an already verified visible declaration
     * bucket. No speculative token can become a semantic reference target.
     */
    static boolean categoryClassPrefix(final Graph graph, final Scope owner, final List<Node> occurrences,
                                       final ClassOccurrenceReplay replay) {
        final var explicit = occurrences.stream().filter(CppClass.class::isInstance).map(CppClass.class::cast).toList();
        final var introduced = occurrences.stream().filter(replay::accepted).toList();
        if (occurrences.isEmpty() || introduced.size() > 1 || explicit.size()+introduced.size()!=occurrences.size()) return false;
        if (!explicit.isEmpty() && ordered(graph,explicit).isEmpty()) return false;
        final boolean union;
        final int firstOrdinal;
        if (!introduced.isEmpty()) {
            final ClassOccurrence first = replay.occurrence(introduced.getFirst());
            if (first == null || first.owner()!=owner) return false;
            union = "union".equals(first.key());
            firstOrdinal = first.boundary()-1;
        } else {
            union = explicit.getFirst().key()==CppClass.Key.UNION;
            firstOrdinal = -1;
        }
        boolean definition=false;
        for (final CppClass clazz : explicit) {
            if (owner(graph,clazz)!=owner || !valid(graph,clazz)
                || clazz.property(Properties.TOKEN_ORDINAL).orElse(-1)<=firstOrdinal
                || (clazz.key()==CppClass.Key.UNION)!=union) return false;
            if (clazz.isDefinition()) {
                if (definition || !bodyScope(graph,clazz,owner)) return false;
                definition=true;
            }
        }
        return true;
    }

    /** Only the established actual injected-name rule, evaluated at the actual enclosing block. */
    static boolean injectedCategory(final Graph graph, final CppClass clazz, final Scope scope, final Node actualBlock,
                                    final Identifier witness, final ClassOccurrenceReplay replay) {
        if (!clazz.name().equals(witness.name()) || !syntaxInjectedName(graph.parent(clazz).orElse(null),clazz)
            || !valid(graph,clazz) || !exactLocalPath(graph,actualBlock,scope)
            || witness.property(Properties.TOKEN_ORDINAL).orElse(-1)<=clazz.property(Properties.DECLARATION_ORDER).orElse(Integer.MAX_VALUE))
            return false;
        final Scope enclosing=owner(graph,clazz);
        if (enclosing==null || !bodyScope(graph,clazz,enclosing) || single(graph,clazz,Relation.HAS_SCOPE)!=scope) return false;
        final Node member=directChild(graph,actualBlock,clazz);
        if (!(member instanceof Function) || !clazz.members().contains(member)) return false;
        // Do not infer any broader member category, including a later
        // same-name member that can alter ordinary class-scope visibility.
        for (final Node item : clazz.members()) {
            if (item instanceof Declaration group && group.declarators().stream().anyMatch(decl->decl.name().equals(clazz.name()))
                || item instanceof Function function && function.name().equals(clazz.name())) return false;
        }
        final var explicit=visible(graph,enclosing,clazz.name(),clazz,clazz);
        final var introduced=replay.visible(enclosing,clazz.name(),clazz,null);
        return explicit!=null && introduced!=null
            && mixedPrefix(graph,enclosing,explicit,introduced,replay,clazz,clazz).filter(
                prefix->prefix.latest()==clazz && prefix.definition()==clazz).isPresent();
    }

    /** Sort only exact modern positions; historical mixed/unknown order is not a merge proof. */
    static List<CppClass> ordered(final Graph graph, final List<CppClass> declarations) {
        if (declarations.isEmpty()) return List.of();
        final boolean inline=declarations.stream().anyMatch(clazz->PendingInlineClassNames.isInline(graph,clazz));
        final Node owner = inline && PendingInlineClassNames.isInline(graph,declarations.getFirst())
            ? InlineClassWitness.syntaxOwner(graph,declarations.getFirst()) : graph.parent(declarations.getFirst()).orElse(null);
        if (inline ? InlineClassWitness.explicitItems(owner).isEmpty() || declarations.stream().anyMatch(clazz->
                PendingInlineClassNames.isInline(graph,clazz)?InlineClassWitness.syntaxOwner(graph,clazz)!=owner
                    || InlineClassWitness.committed(graph,clazz)==null:graph.parent(clazz).orElse(null)!=owner)
            : sequence(owner) == null || declarations.stream().anyMatch(clazz -> graph.parent(clazz).orElse(null) != owner)) return List.of();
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
        return (inline?explicitClasses(graph,owner):classes(owner)).stream().filter(declarations::contains).toList().equals(result) ? result : List.of();
    }

    static boolean compatible(final CppClass first, final CppClass next) {
        return (first.key() == CppClass.Key.UNION) == (next.key() == CppClass.Key.UNION);
    }

    static boolean valid(final Graph graph, final CppClass clazz) {
        if (PendingInlineClassNames.isInline(graph,clazz)) return InlineClassWitness.committed(graph,clazz)!=null;
        return graph.declarationKind(clazz).orElse(null) == (clazz.isDefinition()
            ? DeclarationKind.TYPE_DEFINITION : DeclarationKind.TYPE_DECLARATION) && noRecovery(clazz);
    }

    private static boolean complete(final Graph graph, final CppClass clazz) {
        if (!clazz.isDefinition()) return false;
        if (PendingInlineClassNames.isInline(graph,clazz)) return InlineClassWitness.committed(graph,clazz)!=null;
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
