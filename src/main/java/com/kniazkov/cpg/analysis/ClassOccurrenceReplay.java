/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.DeclarationKind;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.AlternativeNode;
import com.kniazkov.cpg.tree.ErrorExpression;
import com.kniazkov.cpg.tree.SyntaxError;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Identifier;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Parameter;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Project;
import com.kniazkov.cpg.tree.Scope;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.AmbiguousStatement;
import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Replays imported declaration claims against strictly earlier, independently proved occurrences. */
final class ClassOccurrenceReplay {
    private final Graph graph;
    private final Map<Identifier, ClassOccurrence> accepted = new IdentityHashMap<>();
    private final Map<Scope, Map<String, ClassOccurrence>> byScope = new IdentityHashMap<>();
    private final Map<Scope, Map<String, List<Identifier>>> rejected = new IdentityHashMap<>();

    private ClassOccurrenceReplay(final Graph graph) {
        this.graph = graph;
    }

    ClassOccurrenceReplay(final Graph graph, final UnresolvedNameShadows shadows) {
        this(graph);
        final var claims = graph.identifierDeclarationClaims();
        if (claims.isEmpty()) return;
        final Set<String> names = new HashSet<>();
        claims.forEach(name -> names.add(name.name()));
        final var candidates = new ArrayList<Identifier>();
        for (final Node node : graph.treeNodes()) {
            if (node instanceof Identifier name && names.contains(name.name()) && eligible(graph, name)
                && (claims.contains(name) || claims.stream().anyMatch(claim -> earlierRelevant(name, claim)))) candidates.add(name);
        }
        for (final Identifier name : claims) {
            if (!candidates.contains(name) || !validMetadata(graph, name, actualOwner(graph, name))) reject(name);
        }
        // The ordinal determines replay order, but is never sufficient proof:
        // the A lookup also verifies the actual active syntax prefix.
        candidates.sort(Comparator.comparingInt(name -> name.property(Properties.TOKEN_ORDINAL).orElse(-1)));
        for (final Identifier name : candidates) {
            final Scope owner = actualOwner(graph, name);
            final boolean claimed = claims.contains(name);
            final boolean metadata = claimed && validMetadata(graph, name, owner);
            if (claimed && !metadata) {
                reject(name);
                continue;
            }
            final var proof = ElaboratedLookup.prove(graph, name, shadows, this);
            if (proof.state() == ElaboratedLookup.State.ABSENT) {
                if (metadata) accept(name, owner);
                else reject(name); // An omitted earlier eligible introduction cannot justify a later claim.
            } else if (claimed || proof.state() == ElaboratedLookup.State.UNKNOWN) reject(name);
        }
    }

    /**
     * Cheap structural gate for the public pipeline. It knows nothing about
     * visibility or the eventual declaration role.
     */
    static boolean hasPotential(final Graph graph) {
        return graph.treeNodes().stream().anyMatch(node -> node instanceof Identifier name && potential(graph, name));
    }

    /** Public declaration publication includes direct TU headers; private syntax
     * classifiers continue to use the object-only gate until their own proof step. */
    static boolean hasPublicPotential(final Graph graph) {
        return graph.treeNodes().stream().anyMatch(node -> node instanceof Identifier name
            && (potential(graph, name) || headerPotential(graph, name)));
    }

    private static boolean headerPotential(final Graph graph, final Identifier name) {
        if (ElaboratedHeaderWitness.key(graph, name).isEmpty()) return false;
        final Node item = item(graph, name);
        return item instanceof Function && graph.parent(item).orElse(null) instanceof TranslationUnit unit
            && unit.declarationSequenceKnown() && unit.declarations().contains(item);
    }

    private static boolean potential(final Graph graph, final Identifier name) {
        if (TypeNameLookup.elaboratedKey(graph, name).filter(key -> !"enum".equals(key)).isEmpty()
            || !(graph.parent(name).orElse(null) instanceof Declaration group) || group.isTypedef()) return false;
        final Node syntax = graph.parent(group).orElse(null);
        return syntax instanceof Block block && block.statements().contains(group)
            || syntax instanceof TranslationUnit unit && unit.declarationSequenceKnown() && unit.declarations().contains(group);
    }

    /** Produce only from ordinary committed declarations; no graph writes are read back here. */
    static ClassOccurrenceReplay produce(final Graph graph, final Writer writer) {
        return produce(graph, writer, false);
    }

    static ClassOccurrenceReplay produce(final Graph graph, final Writer writer, final boolean headers) {
        final var replay = new ClassOccurrenceReplay(graph);
        final var shadows = new UnresolvedNameShadows(graph);
        // An imported graph must use the independent replay contract, never
        // repair or add declarations to an already claimed prefix.
        if (hasClaims(graph)) return new ClassOccurrenceReplay(graph, shadows);
        final List<? extends Node> units = graph.root() instanceof Project project
            ? project.translationUnits() : List.of(graph.root());
        for (final Node unit : units) {
            final var candidates = new ArrayList<Identifier>();
            final var pending = new ArrayDeque<Node>();
            pending.push(unit);
            while (!pending.isEmpty()) {
                final Node node = pending.pop();
                if (node instanceof Identifier name && (potential(graph, name) || headers && headerPotential(graph, name))) candidates.add(name);
                final List<? extends Node> rejected = node instanceof AlternativeNode choice ? choice.alternatives() : List.of();
                for (final var role : new ArrayList<>(node.type().children()).reversed()) {
                    for (final Node child : node.children(role.tag()).reversed()) {
                        if (rejected.stream().noneMatch(candidate -> candidate == child)) pending.push(child);
                    }
                }
            }
            // Logical token ordinals order active occurrences within a TU.
            // A still verifies actual sibling order and every scope boundary;
            // sorting alone never establishes a declaration.
            candidates.sort(Comparator.comparingInt(name -> name.property(Properties.TOKEN_ORDINAL).orElse(-1)));
            for (final Identifier name : candidates) {
                final Scope owner = actualOwner(graph, name);
                if (!validCandidate(graph, name, owner)) {
                    replay.reject(name);
                    continue;
                }
                final var proof = ElaboratedLookup.prove(graph, name, shadows, replay);
                if (proof.state() == ElaboratedLookup.State.ABSENT) {
                    final ClassOccurrence introduced = replay.accept(name, owner);
                    if (introduced != null) {
                        writer.addEdge(owner, name, Relation.DECLARES);
                        writer.addProperty(name, Properties.DECLARATION_KIND, DeclarationKind.TYPE_DECLARATION.name());
                        writer.addProperty(name, Properties.DECLARATION_ORDER, introduced.boundary());
                    }
                } else if (proof.state() == ElaboratedLookup.State.UNKNOWN) {
                    replay.reject(name);
                }
            }
        }
        return replay;
    }

    private ClassOccurrence accept(final Identifier name, final Scope owner) {
        final var names = byScope.computeIfAbsent(owner, unused -> new HashMap<>());
        if (names.containsKey(name.name())) {
            reject(name);
            return null;
        }
        final var occurrence = new ClassOccurrence(name, owner, TypeNameLookup.elaboratedKey(graph, name).orElseThrow(),
            name.name(), name.property(Properties.TOKEN_ORDINAL).orElseThrow() + 1);
        accepted.put(name, occurrence);
        names.put(name.name(), occurrence);
        return occurrence;
    }

    ClassOccurrence introduced(final Scope scope, final String name) {
        return byScope.getOrDefault(scope, Map.of()).get(name);
    }

    private boolean earlierRelevant(final Identifier name, final Identifier claim) {
        if (!name.name().equals(claim.name())) return false;
        final Scope owner = actualOwner(graph, name);
        final Node syntax = ClassNameIndex.scopeSyntax(graph, owner);
        final var sequence = ClassNameIndex.sequence(syntax);
        final Node active = ClassNameIndex.directChild(graph, claim, syntax);
        if (active == null) return false;
        if (sequence == null) return false;
        final int index = sequence.indexOf(item(graph, name));
        final int position = sequence.indexOf(active);
        return index >= 0 && (position > index || position == index
            && sameHeaderOrder(name, claim) < 0);
    }

    static boolean hasClaims(final Graph graph) {
        return !graph.identifierDeclarationClaims().isEmpty();
    }

    static boolean claimed(final Graph graph, final Identifier name) {
        return graph.property(name, Properties.DECLARATION_KIND).isPresent()
            || graph.property(name, Properties.DECLARATION_ORDER).isPresent()
            || !graph.incoming(name, Relation.DECLARES).isEmpty();
    }

    private static boolean eligible(final Graph graph, final Identifier name) {
        return (potential(graph, name) || ElaboratedHeaderWitness.actual(graph, name) != null)
            && actualOwner(graph, name) != null;
    }

    /** Actual scope item; a header's class belongs to the TU, never its parameter scope. */
    static Node item(final Graph graph, final Identifier name) {
        final Node holder = graph.parent(name).orElse(null);
        if (holder instanceof Function function) return function;
        if (holder instanceof Parameter parameter && ParameterScopeRules.callableOwner(graph, parameter) instanceof Function function) return function;
        return holder;
    }

    private static Scope actualOwner(final Graph graph, final Identifier name) {
        final Node group = item(graph, name);
        final Node syntax = group == null ? null : graph.parent(group).orElse(null);
        if (!(syntax instanceof Block block && block.statements().contains(group)
            || syntax instanceof TranslationUnit unit && unit.declarationSequenceKnown() && unit.declarations().contains(group))) return null;
        final Node owner = ClassNameIndex.single(graph, syntax, Relation.HAS_SCOPE);
        return owner instanceof Scope scope && graph.incoming(scope, Relation.HAS_SCOPE).equals(Set.of(syntax)) ? scope : null;
    }

    private static boolean validMetadata(final Graph graph, final Identifier name, final Scope owner) {
        final int ordinal = name.property(Properties.TOKEN_ORDINAL).orElse(-1);
        return validCandidate(graph, name, owner)
            && graph.property(name, Properties.DECLARATION_ORDER).orElse(-1) == ordinal + 1
            && graph.property(name, Properties.DECLARATION_KIND).filter(DeclarationKind.TYPE_DECLARATION.name()::equals).isPresent()
            && graph.incoming(name, Relation.DECLARES).equals(Set.of(owner));
    }

    private static boolean validCandidate(final Graph graph, final Identifier name, final Scope owner) {
        final int ordinal = name.property(Properties.TOKEN_ORDINAL).orElse(-1);
        return owner != null && ordinal >= 0 && ordinal < Integer.MAX_VALUE
            && graph.property(name, Properties.TOKEN_ORDINAL).equals(name.property(Properties.TOKEN_ORDINAL))
            && graph.edges(name).stream().noneMatch(edge -> edge.relation() == Relation.REFERS_TO)
            && (ElaboratedHeaderWitness.key(graph, name).isPresent()
                ? ElaboratedHeaderWitness.actual(graph, name) != null
                : graph.parent(name).filter(Declaration.class::isInstance).map(Declaration.class::cast)
                    .filter(group -> ElaboratedLookup.actualObjectUse(graph, group, name, owner) && noRecovery(group)).isPresent());
    }

    private static boolean noRecovery(final Declaration group) {
        final var pending = new ArrayDeque<Node>();
        pending.push(group);
        while (!pending.isEmpty()) {
            final Node node = pending.pop();
            if (node instanceof SyntaxError || node instanceof ErrorExpression || node instanceof AlternativeNode) return false;
            for (final var role : node.type().children()) pending.addAll(node.children(role.tag()));
        }
        return true;
    }

    private void reject(final Identifier name) {
        final Scope owner = actualOwner(graph, name);
        if (owner != null) addRejected(owner, name);
        for (Node node = name; node != null; node = graph.parent(node).orElse(null)) {
            final var scopes = graph.edges(node).stream().filter(edge -> edge.relation() == Relation.HAS_SCOPE)
                .map(edge -> edge.node()).filter(Scope.class::isInstance).map(Scope.class::cast).toList();
            if (!scopes.isEmpty()) {
                scopes.forEach(scope -> addRejected(scope, name));
                break;
            }
        }
        for (final Node scope : graph.incoming(name, Relation.DECLARES)) {
            if (scope instanceof Scope actual) addRejected(actual, name);
        }
    }

    private void addRejected(final Scope scope, final Identifier name) {
        rejected.computeIfAbsent(scope, unused -> new HashMap<>())
            .computeIfAbsent(name.name(), unused -> new ArrayList<>()).add(name);
    }

    boolean affects(final Scope scope, final String name) {
        return introduced(scope, name) != null || rejected.getOrDefault(scope, Map.of()).containsKey(name);
    }

    boolean accepted(final Node node) {
        return node instanceof Identifier name && accepted.containsKey(name);
    }

    ClassOccurrence occurrence(final Node node) {
        return node instanceof Identifier name ? accepted.get(name) : null;
    }

    boolean blocks(final Scope scope, final String name, final Node use) {
        return rejected.getOrDefault(scope, Map.of()).getOrDefault(name, List.of()).stream().anyMatch(candidate ->
            candidate != use && !strictlyLater(scope, candidate, use));
    }

    private boolean strictlyLater(final Scope scope, final Identifier candidate, final Node use) {
        final Node owner = ClassNameIndex.scopeSyntax(graph, scope);
        final var sequence = ClassNameIndex.sequence(owner);
        if (sequence == null || actualOwner(graph, candidate) != scope) return false;
        final Node active = ClassNameIndex.directChild(graph, use, owner);
        final Node group = item(graph, candidate);
        if (active == null || group == null) return false;
        final int position = sequence.indexOf(active);
        final int index = sequence.indexOf(group);
        return position >= 0 && (index > position || index == position && sameHeaderOrder(candidate, use) > 0)
            && candidate.property(Properties.TOKEN_ORDINAL).orElse(-1) > use.property(Properties.TOKEN_ORDINAL).orElse(Integer.MAX_VALUE)
            && graph.property(candidate, Properties.DECLARATION_ORDER).map(boundary ->
                boundary == candidate.property(Properties.TOKEN_ORDINAL).orElse(-1) + 1).orElse(true);
    }

    /** Exact slot order, or an actual body use after all header slots. Zero is unproved. */
    private int sameHeaderOrder(final Identifier candidate, final Node use) {
        return sameHeaderOrder(candidate, use, use, use);
    }

    /** For category proof, the witness supplies time but only the actual
     * committed choice/block path can locate a use in the function body. */
    private int sameHeaderOrder(final Identifier candidate, final Node use, final Node structural, final Node actualPath) {
        final var start = ElaboratedHeaderWitness.actual(graph, candidate);
        if (start == null) return 0;
        if (use instanceof Identifier token) {
            final var end = ElaboratedHeaderWitness.position(graph, token);
            if (end != null && end.function() == start.function()) return Integer.compare(start.slot(), end.slot());
        }
        if (start.function().bodyOptional().isPresent()
            && ClassNameIndex.directChild(graph, structural, start.function()) == start.function().bodyOptional().orElseThrow()
            && ClassNameIndex.exactLocalPath(graph, actualPath, start.owner())
            && use.property(Properties.TOKEN_ORDINAL).filter(value -> value >= start.function().property(Properties.DECLARATION_ORDER).orElseThrow()).isPresent()
            && graph.property(use, Properties.TOKEN_ORDINAL).equals(use.property(Properties.TOKEN_ORDINAL))) return -1;
        return 0;
    }

    /** Same-header completeness is assessed at its actual end, not the callable name token. */
    boolean knownHeaderEnd(final Identifier anchor, final Function function) {
        final var start = ElaboratedHeaderWitness.actual(graph, anchor);
        if (start == null || start.function() != function || !accepted(anchor)) return false;
        final var sequence = start.unit().declarations();
        final int index = sequence.indexOf(function);
        final int end = function.property(Properties.DECLARATION_ORDER).orElseThrow();
        for (final Identifier conflict : rejected.getOrDefault(start.owner(), Map.of()).getOrDefault(anchor.name(), List.of())) {
            final int position = sequence.indexOf(item(graph, conflict));
            final var ordinal = conflict.property(Properties.TOKEN_ORDINAL);
            if (position <= index || ordinal.isEmpty() || ordinal.get() <= end
                || !graph.property(conflict, Properties.TOKEN_ORDINAL).equals(ordinal)
                || graph.property(conflict, Properties.DECLARATION_ORDER).filter(bound -> bound != ordinal.get() + 1).isPresent()) return false;
        }
        return true;
    }

    /** Accepted records are visible only when their actual sibling prefix and token boundary agree. */
    List<Node> visible(final Scope scope, final String name, final Node use, final Node include) {
        return visibleAt(scope, name, use, include, use, use);
    }

    /** A rejected-branch token supplies only the time of an actual choice, not a semantic use. */
    List<Node> visibleForCategory(final Scope scope, final String name, final Identifier witness,
                                  final AmbiguousStatement choice) {
        final Node owner = graph.parent(choice).orElse(null);
        if (!(owner instanceof Block block) || !block.statements().contains(choice)) return null;
        return visibleAt(scope, name, witness, null, choice, owner);
    }

    private List<Node> visibleAt(final Scope scope, final String name, final Node use, final Node include,
                                 final Node structural, final Node actualPath) {
        if (graph.blocksDeferredInlineName(scope,name,use) || blocks(scope, name, use)) return null;
        final var records = new ArrayList<Node>();
        final ClassOccurrence occurrence = introduced(scope, name);
        if (occurrence != null) {
            final Node syntax = ClassNameIndex.scopeSyntax(graph, scope);
            final var sequence = ClassNameIndex.sequence(syntax);
            final Node candidate = occurrence.syntax();
            final Node active = ClassNameIndex.directChild(graph, structural, syntax);
            if (active == null) return null;
            final int index = sequence.indexOf(item(graph, (Identifier) candidate));
            final int position = sequence.indexOf(active);
            if (index < 0 || position < 0 || !ClassNameIndex.exactLocalPath(graph, actualPath, scope)) return null;
            // In a construction-local overlay the verified boundary is not
            // yet a graph property. Imported records independently proved
            // that its persisted value equals this same boundary.
            final var positionOrdinal = graph.property(use, Properties.TOKEN_ORDINAL);
            final var at = candidate == include ? DeclarationVisibility.VISIBLE
                : positionOrdinal.isEmpty() ? DeclarationVisibility.UNKNOWN
                : occurrence.boundary() <= positionOrdinal.orElseThrow() ? DeclarationVisibility.VISIBLE : DeclarationVisibility.LATER;
            final int within = index == position && item(graph, (Identifier) candidate) instanceof Function
                ? sameHeaderOrder((Identifier) candidate, use, structural, actualPath) : 0;
            if (at == DeclarationVisibility.UNKNOWN || index < position && at != DeclarationVisibility.VISIBLE
                || index > position && at != DeclarationVisibility.LATER
                || index == position && item(graph, (Identifier) candidate) instanceof Function
                    && candidate != include && (within == 0 || within < 0 && at != DeclarationVisibility.VISIBLE
                        || within > 0 && at != DeclarationVisibility.LATER)) return null;
            if (at == DeclarationVisibility.VISIBLE) records.add(candidate);
        }
        return records;
    }
}
