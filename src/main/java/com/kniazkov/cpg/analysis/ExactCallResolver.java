/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Call;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.ComputedType.Kind;
import com.kniazkov.cpg.tree.CvQualifiers;
import com.kniazkov.cpg.tree.Expression;
import com.kniazkov.cpg.tree.ErrorExpression;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.MemberAccessKind;
import com.kniazkov.cpg.tree.MemberCall;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.cpp.AccessLabel;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.util.List;
import java.util.Optional;

/** Resolves the supported direct call forms against already-known expression types. */
final class ExactCallResolver {

    private final Graph graph;
    private CalledNameLookup legacyLookup;
    private final EntityCallCandidates entities;
    private final boolean requireLookup;

    ExactCallResolver(final Graph graph, final boolean requireLookup) {
        this.graph = graph;
        this.entities = new EntityCallCandidates(graph);
        this.requireLookup = requireLookup || graph.treeNodes().stream()
            .anyMatch(node -> node instanceof NamedCall call && graph.hasCallLookupFacts(call));
    }

    Optional<Function> resolve(final Call call,
                               final java.util.function.Function<Expression, ComputedType> typed) {
        for (Node current = graph.parent(call).orElse(null); current != null; current = graph.parent(current).orElse(null)) {
            if (current instanceof ErrorExpression error && error.code().startsWith("preprocessing.")) {
                return Optional.empty(); // Discarded written arguments permit name lookup, never call execution.
            }
        }
        final var arguments = call.arguments().stream().map(typed).toList();
        if (arguments.stream().anyMatch(type -> type == null || type.qualifiers() != CvQualifiers.NONE)) {
            return Optional.empty();
        }
        if (call instanceof NamedCall named) {
            final var visible = visibleFunctions(named);
            // Deduplication is the selection stage, not a rewrite of ordinary
            // lookup. Historical low-level invocations without its product
            // retain the old occurrence-level behavior.
            final var candidates = graph.hasCallLookupFacts(named)
                ? entities.representatives(visible) : visible;
            return exact(graph, candidates, arguments).filter(function -> accessible(function, call));
        }
        if (call instanceof MemberCall member) {
            final var type = typed.apply(member.receiver());
            if (type == null) {
                return Optional.empty();
            }
            final var receiver = member.access() == MemberAccessKind.ARROW && type.kind() == Kind.POINTER
                ? singleTarget(graph, type, Relation.TYPE_ELEMENT) : member.access() == MemberAccessKind.DOT ? type : null;
            if (!(receiver instanceof ComputedType owner) || owner.kind() != Kind.CLASS || owner.qualifiers() != CvQualifiers.NONE) {
                return Optional.empty();
            }
            final CppClass clazz = ClassNameIndex.visibleDefinition(graph, owner, member).orElse(null);
            if (clazz == null) return Optional.empty();
            final var candidates = clazz.members().stream().filter(Function.class::isInstance)
                .map(Function.class::cast).filter(function -> function.name().equals(member.name())).toList();
            return exact(graph, candidates, arguments).filter(function -> accessible(function, call));
        }
        return Optional.empty();
    }

    Optional<Function> resolveDefault(final NamedCall call,
                                      final java.util.function.Function<Expression, ComputedType> typed) {
        // Default calls require actual persisted declaration-point lookup.
        // Reconfirm the visible bucket: a malformed imported fact must not
        // bypass a closer name or an unresolved lexical shadow.
        final var proof = graph.callLookup(call).orElse(null);
        if (proof == null || graph.edges(call).stream().anyMatch(edge -> edge.relation() == Relation.REFERS_TO)) {
            return Optional.empty();
        }
        if (legacyLookup == null) legacyLookup = new CalledNameLookup(graph);
        if (!proof.equals(legacyLookup.find(call))) return Optional.empty();
        final var candidates = entities.representatives(proof.candidates());
        // Other visible overloads may compete through conversions or default
        // arguments. Restrict this new proof to one known representative.
        if (candidates.size() != 1 || graph.functionType(candidates.getFirst()).isEmpty()) return Optional.empty();
        return exact(graph, candidates, call.arguments().stream().map(typed).toList())
            .filter(function -> accessible(function, call));
    }

    private List<Function> visibleFunctions(final NamedCall call) {
        if (requireLookup || graph.hasCallLookupFacts(call)) {
            // A persisted incomplete or contradictory result is not a reason
            // to bypass the lookup product with a new speculative candidate set.
            return graph.callLookup(call).map(com.kniazkov.cpg.graph.CallLookupResult::candidates).orElse(List.of());
        }
        // Compatibility for explicitly invoked low-level passes on older
        // prepared snapshots. The public pipeline always supplies the product.
        if (legacyLookup == null) legacyLookup = new CalledNameLookup(graph);
        return legacyLookup.find(call).candidates();
    }

    private boolean accessible(final Function target, final Call use) {
        if (!(graph.parent(target).orElse(null) instanceof CppClass clazz)) {
            return true;
        }
        var visibility = clazz.defaultVisibility();
        for (final Node member : clazz.members()) {
            if (member == target) {
                return visibility == AccessLabel.Visibility.PUBLIC || within(use, clazz);
            }
            if (member instanceof AccessLabel label) {
                visibility = label.visibility();
            }
        }
        return false;
    }

    private boolean within(final Node use, final CppClass clazz) {
        for (Node ancestor = use; ancestor != null; ancestor = graph.parent(ancestor).orElse(null)) {
            if (ancestor == clazz) {
                return true;
            }
        }
        return false;
    }

    static Optional<Function> exact(final Graph graph, final List<Function> candidates,
                                    final List<ComputedType> arguments) {
        if (arguments.stream().anyMatch(type -> type == null || type.qualifiers() != CvQualifiers.NONE)) {
            return Optional.empty();
        }
        Function result = null;
        for (final Function candidate : candidates) {
            // A function alias has no written parameter clause. Use its
            // complete canonical slots, never the empty syntax projection.
            // If proof is missing, even its arity is unknown, so it may compete.
            final boolean alias = candidate.aliasDeclarator().isPresent();
            final var signature = alias ? graph.functionType(candidate).flatMap(graph::functionSignature).orElse(null) : null;
            if (alias) {
                if (signature == null) return Optional.empty();
                if (signature.parameters().size() != arguments.size()) continue;
            } else {
                // A viable variadic competitor needs overload and ellipsis conversion rules.
                // Until those rules exist, neither it nor a fixed alternative is a proven target.
                if (CallableClauseProof.possibleVoidAlias(graph, candidate.parameters()) && arguments.size() <= 1) {
                    // A sole alias to void may denote no parameters, not one void-valued argument.
                    return Optional.empty();
                }
                if (candidate.isVariadic() && candidate.parameters().size() <= arguments.size()) {
                    return Optional.empty();
                }
                if (candidate.isVariadic() || candidate.parameters().size() != arguments.size()) {
                    continue;
                }
            }
            if (graph.property(candidate, Properties.INVALID_FUNCTION_TYPE).orElse(false)) {
                // A proved-invalid declaration is not a callable target.
                // Do not reinterpret it as an eliminated overload and select
                // a different candidate on this incomplete overload model.
                return Optional.empty();
            }
            boolean mismatch = false;
            boolean unknown = false;
            // Compare a proved signature, not top-level cv on the parameter
            // object. Historical or incomplete graphs keep the prior exact
            // conservative fallback; no new argument conversions are guessed.
            final var normalized = alias ? signature : graph.functionType(candidate).flatMap(graph::functionSignature)
                .filter(computed -> computed.parameters().size() == candidate.parameters().size()).orElse(null);
            for (int index = 0; index < arguments.size(); index++) {
                final Node param = normalized == null ? singleTarget(graph, candidate.parameters().get(index), Relation.HAS_TYPE)
                    : normalized.parameters().get(index);
                if (!(param instanceof ComputedType type) || type.qualifiers() != CvQualifiers.NONE
                    || type.kind() == ComputedType.Kind.REFERENCE) {
                    // A canonical reference component is not proof of binding.
                    // Top-level by-value qualification and reference binding
                    // must not be treated as exact argument identity.
                    unknown = true;
                } else if (type != arguments.get(index)) {
                    mismatch = true;
                }
            }
            if (!mismatch) {
                // A possibly exact candidate is sufficient to prevent a speculative choice.
                if (unknown || result != null) {
                    return Optional.empty();
                }
                result = candidate;
            }
        }
        return Optional.ofNullable(result);
    }

    static Node singleTarget(final Graph graph, final Node source, final Relation relation) {
        final var edges = graph.edges(source).stream().filter(edge -> edge.relation() == relation).toList();
        return edges.size() == 1 ? edges.getFirst().node() : null;
    }
}
