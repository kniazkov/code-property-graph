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
import com.kniazkov.cpg.tree.Scope;
import com.kniazkov.cpg.tree.cpp.AccessLabel;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Optional;

/** Resolves the supported direct call forms against already-known expression types. */
final class ExactCallResolver {

    private final Graph graph;
    private final UnresolvedNameShadows shadows;

    ExactCallResolver(final Graph graph) {
        this.graph = graph;
        this.shadows = new UnresolvedNameShadows(graph);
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
            return exact(graph, visibleFunctions(named), arguments)
                .filter(function -> accessible(function, call));
        }
        if (call instanceof MemberCall member) {
            final var type = typed.apply(member.receiver());
            if (type == null) {
                return Optional.empty();
            }
            final var receiver = member.access() == MemberAccessKind.ARROW && type.kind() == Kind.POINTER
                ? singleTarget(graph, type, Relation.TYPE_ELEMENT) : member.access() == MemberAccessKind.DOT ? type : null;
            if (!(receiver instanceof ComputedType owner) || owner.kind() != Kind.CLASS || owner.qualifiers() != CvQualifiers.NONE
                || !(singleTarget(graph, owner, Relation.TYPE_DECLARATION) instanceof CppClass clazz)) {
                return Optional.empty();
            }
            final var candidates = clazz.members().stream().filter(Function.class::isInstance)
                .map(Function.class::cast).filter(function -> function.name().equals(member.name())).toList();
            return exact(graph, candidates, arguments).filter(function -> accessible(function, call));
        }
        return Optional.empty();
    }

    private List<Function> visibleFunctions(final NamedCall call) {
        final var seen = Collections.newSetFromMap(new IdentityHashMap<Scope, Boolean>());
        for (Scope scope = graph.scope(call).orElse(null); scope != null && seen.add(scope);
             scope = singleTarget(graph, scope, Relation.PARENT_SCOPE) instanceof Scope parent ? parent : null) {
            // An unresolved declaration alternative can hide an outer callable,
            // but cannot itself prove a call target.
            if (shadows.blocks(scope, call.name(), call)) return List.of();
            final var candidates = new ArrayList<Function>();
            final boolean classScope = graph.incoming(scope, Relation.HAS_SCOPE).stream()
                .anyMatch(CppClass.class::isInstance);
            for (final var edge : graph.edges(scope)) {
                if (edge.relation() != Relation.DECLARES
                    || edge.node().property(Properties.NAME).filter(call.name()::equals).isEmpty()) {
                    continue;
                }
                if (!classScope) {
                    // An undisclosed declaration point is not proof that an outer function is visible.
                    final var visibility = DeclarationVisibility.at(graph, edge.node(), call, false);
                    if (visibility == DeclarationVisibility.UNKNOWN) return List.of();
                    if (visibility == DeclarationVisibility.LATER) continue;
                }
                if (!(edge.node() instanceof Function function)) {
                    return List.of(); // A non-callable name still hides outer overloads.
                }
                if (ParameterScopeRules.redeclaresParameter(graph, function)) return List.of();
                candidates.add(function);
            }
            if (!candidates.isEmpty()) {
                return candidates;
            }
        }
        return List.of();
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
