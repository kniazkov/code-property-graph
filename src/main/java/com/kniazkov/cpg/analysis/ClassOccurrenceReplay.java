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
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Scope;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Replays imported declaration claims against strictly earlier, independently proved occurrences. */
final class ClassOccurrenceReplay {
    private final Graph graph;
    private final Map<Identifier, ClassOccurrence> accepted = new IdentityHashMap<>();
    private final Map<Scope, List<Identifier>> rejected = new IdentityHashMap<>();

    ClassOccurrenceReplay(final Graph graph, final UnresolvedNameShadows shadows) {
        this.graph = graph;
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
                if (metadata) accepted.put(name, new ClassOccurrence(name, owner,
                    TypeNameLookup.elaboratedKey(graph, name).orElseThrow(), name.name()));
                else reject(name); // An omitted earlier eligible introduction cannot justify a later claim.
            } else if (claimed || proof.state() == ElaboratedLookup.State.UNKNOWN) reject(name);
        }
    }

    private boolean earlierRelevant(final Identifier name, final Identifier claim) {
        if (!name.name().equals(claim.name())) return false;
        final Scope owner = actualOwner(graph, name);
        final Node syntax = ClassNameIndex.scopeSyntax(graph, owner);
        final var sequence = ClassNameIndex.sequence(syntax);
        final Node active = ClassNameIndex.directChild(graph, claim, syntax);
        if (active == null) return false;
        final int index = sequence.indexOf(graph.parent(name).orElseThrow());
        final int position = sequence.indexOf(active);
        return index >= 0 && position > index;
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
        return TypeNameLookup.elaboratedKey(graph, name).filter(key -> !"enum".equals(key)).isPresent()
            && graph.parent(name).filter(Declaration.class::isInstance).map(Declaration.class::cast)
                .filter(group -> !group.isTypedef()).isPresent()
            && actualOwner(graph, name) != null;
    }

    private static Scope actualOwner(final Graph graph, final Identifier name) {
        final Node group = graph.parent(name).orElse(null);
        final Node syntax = group == null ? null : graph.parent(group).orElse(null);
        if (!(syntax instanceof Block block && block.statements().contains(group)
            || syntax instanceof TranslationUnit unit && unit.declarationSequenceKnown() && unit.declarations().contains(group))) return null;
        final Node owner = ClassNameIndex.single(graph, syntax, Relation.HAS_SCOPE);
        return owner instanceof Scope scope && graph.incoming(scope, Relation.HAS_SCOPE).equals(Set.of(syntax)) ? scope : null;
    }

    private static boolean validMetadata(final Graph graph, final Identifier name, final Scope owner) {
        final int ordinal = name.property(Properties.TOKEN_ORDINAL).orElse(-1);
        return owner != null && ordinal >= 0 && ordinal < Integer.MAX_VALUE
            && graph.property(name, Properties.TOKEN_ORDINAL).equals(name.property(Properties.TOKEN_ORDINAL))
            && graph.property(name, Properties.DECLARATION_ORDER).orElse(-1) == ordinal + 1
            && graph.property(name, Properties.DECLARATION_KIND).filter(DeclarationKind.TYPE_DECLARATION.name()::equals).isPresent()
            && graph.incoming(name, Relation.DECLARES).equals(Set.of(owner))
            && graph.edges(name).stream().noneMatch(edge -> edge.relation() == Relation.REFERS_TO)
            && graph.parent(name).filter(Declaration.class::isInstance).map(Declaration.class::cast)
                .filter(group -> ElaboratedLookup.actualObjectUse(graph, group, name, owner) && noRecovery(group)).isPresent();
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
        rejected.computeIfAbsent(scope, unused -> new ArrayList<>()).add(name);
    }

    boolean affects(final Scope scope, final String name) {
        return accepted.values().stream().anyMatch(item -> item.owner() == scope && item.name().equals(name))
            || rejected.getOrDefault(scope, List.of()).stream().anyMatch(item -> item.name().equals(name));
    }

    boolean accepted(final Node node) {
        return node instanceof Identifier name && accepted.containsKey(name);
    }

    ClassOccurrence occurrence(final Node node) {
        return node instanceof Identifier name ? accepted.get(name) : null;
    }

    boolean blocks(final Scope scope, final String name, final Node use) {
        return rejected.getOrDefault(scope, List.of()).stream().anyMatch(candidate -> candidate != use
            && candidate.name().equals(name) && !strictlyLater(scope, candidate, use));
    }

    private boolean strictlyLater(final Scope scope, final Identifier candidate, final Node use) {
        final Node owner = ClassNameIndex.scopeSyntax(graph, scope);
        final var sequence = ClassNameIndex.sequence(owner);
        if (sequence == null || actualOwner(graph, candidate) != scope) return false;
        final Node active = ClassNameIndex.directChild(graph, use, owner);
        final Node group = graph.parent(candidate).orElse(null);
        if (active == null || group == null) return false;
        final int position = sequence.indexOf(active);
        final int index = sequence.indexOf(group);
        return position >= 0 && index > position
            && candidate.property(Properties.TOKEN_ORDINAL).orElse(-1) > use.property(Properties.TOKEN_ORDINAL).orElse(Integer.MAX_VALUE)
            && graph.property(candidate, Properties.DECLARATION_ORDER).map(boundary ->
                boundary == candidate.property(Properties.TOKEN_ORDINAL).orElse(-1) + 1).orElse(true);
    }

    /** Accepted records are visible only when their actual sibling prefix and token boundary agree. */
    List<Node> visible(final Scope scope, final String name, final Node use, final Node include) {
        if (blocks(scope, name, use)) return null;
        final var records = new ArrayList<Node>();
        for (final var occurrence : accepted.values()) {
            if (occurrence.owner() != scope || !occurrence.name().equals(name)) continue;
            final Node syntax = ClassNameIndex.scopeSyntax(graph, scope);
            final var sequence = ClassNameIndex.sequence(syntax);
            final Node candidate = occurrence.syntax();
            final Node active = ClassNameIndex.directChild(graph, use, syntax);
            if (active == null) return null;
            final int index = sequence.indexOf(graph.parent(candidate).orElseThrow());
            final int position = sequence.indexOf(active);
            if (index < 0 || position < 0 || !ClassNameIndex.exactLocalPath(graph, use, scope)) return null;
            final var at = candidate == include ? DeclarationVisibility.VISIBLE : DeclarationVisibility.at(graph, candidate, use, false);
            if (at == DeclarationVisibility.UNKNOWN || index < position && at != DeclarationVisibility.VISIBLE
                || index > position && at != DeclarationVisibility.LATER) return null;
            if (at == DeclarationVisibility.VISIBLE) records.add(candidate);
        }
        return records;
    }
}
