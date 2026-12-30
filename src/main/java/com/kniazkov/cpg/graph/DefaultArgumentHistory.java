/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.graph;

import com.kniazkov.cpg.tree.AlternativeNode;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.CvQualifiers;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Parameter;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Scope;
import com.kniazkov.cpg.tree.StorageClass;
import com.kniazkov.cpg.tree.SyntaxError;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Read-only proof of a supported declaration prefix for a persisted availability projection. */
final class DefaultArgumentHistory {
    private DefaultArgumentHistory() { }

    static Optional<List<DefaultArguments.Slot>> provedSlots(final Graph graph, final Function function) {
        if (!(graph.parent(function).orElse(null) instanceof TranslationUnit unit)
            || !unit.declarationSequenceKnown()) return Optional.empty();
        final var scope = unique(graph, unit, Relation.HAS_SCOPE, Scope.class);
        if (scope == null || !graph.incoming(scope, Relation.HAS_SCOPE).equals(Set.of(unit))) return Optional.empty();
        final var current = prove(graph, function, scope);
        if (current == null) return Optional.empty();
        final var slots = new Parameter[current.signature().parameters().size()];
        final Set<Node> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        int previous = -1;
        for (final Node occurrence : unit.declarations()) {
            if (unknownName(occurrence, function.name())) return Optional.empty();
            if (occurrence instanceof Function other && other.name().equals(function.name())) {
                final var item = prove(graph, other, scope);
                if (item == null || item.ordinal() <= previous || item.ordinal() > current.ordinal()) return Optional.empty();
                previous = item.ordinal();
                seen.add(other);
                // A proved different parameter vector is an overload. The
                // result is not an overload discriminator.
                if (item.signature().parameters().equals(current.signature().parameters())) {
                    if (item.type() != current.type() || !validHeader(graph, other) || !accumulate(other, slots)) return Optional.empty();
                }
            }
            if (occurrence == function) {
                if (!completeIndex(graph, unit, scope, function.name(), current.ordinal(), seen)) return Optional.empty();
                final var result = new ArrayList<DefaultArguments.Slot>();
                for (int index = 0; index < slots.length; index++) {
                    if (slots[index] != null) result.add(new DefaultArguments.Slot(index, slots[index]));
                }
                return Optional.of(List.copyOf(result));
            }
        }
        return Optional.empty();
    }

    private static boolean unknownName(final Node node, final String name) {
        return switch (node) {
            case Declaration declaration -> declaration.declarators().stream().anyMatch(d -> d.name().equals(name));
            case CppClass clazz -> clazz.name().equals(name);
            case SyntaxError error -> error.rejectedHeader().map(header -> header.name().name().equals(name)).orElse(true);
            case AlternativeNode ignored -> true;
            default -> false;
        };
    }

    private static boolean completeIndex(final Graph graph, final TranslationUnit unit, final Scope scope, final String name,
                                         final int ordinal, final Set<Node> seen) {
        for (final var edge : graph.edges(scope)) {
            final var node = edge.node();
            if (edge.relation() != Relation.DECLARES
                || node.property(Properties.NAME).filter(name::equals).isEmpty()) continue;
            final var point = node.property(Properties.TOKEN_ORDINAL).orElse(null);
            // The structural prefix is authoritative. Do not accept an
            // imported earlier/unknown name that was absent from that prefix.
            if (point == null || point <= ordinal && !seen.contains(node)) return false;
            final var parent = graph.parent(node).orElse(null);
            // A later local declaration is not in this sequence; a later
            // direct object may exist but cannot invalidate an earlier prefix.
            if (parent != unit && (!(parent instanceof Declaration)
                || graph.parent(parent).orElse(null) != unit)) return false;
        }
        return true;
    }

    private record Header(ComputedType type, FunctionSignature signature, int ordinal) { }

    private static Header prove(final Graph graph, final Function function, final Scope scope) {
        if (!graph.incoming(function, Relation.DECLARES).equals(Set.of(scope))
            || function.isMethodConst() || function.isVariadic()
            || function.storageClass().filter(storage -> storage != StorageClass.EXTERN).isPresent()
            || graph.declarationKind(function).orElse(null) != (function.bodyOptional().isPresent()
                ? DeclarationKind.DEFINITION : DeclarationKind.DECLARATION_ONLY)) return null;
        final var ordinal = function.property(Properties.TOKEN_ORDINAL).orElse(null);
        final var boundary = function.property(Properties.DECLARATION_ORDER).orElse(null);
        final var type = graph.functionType(function).orElse(null);
        final var signature = type == null ? null : graph.functionSignature(type).orElse(null);
        if (ordinal == null || boundary == null || boundary <= ordinal || signature == null) return null;
        if (function.aliasDeclarator().isPresent()) {
            // There is no written parameter clause in an alias-backed
            // declaration. Never borrow parameter nodes from its typedef.
            return function.parameters().isEmpty() ? new Header(type, signature, ordinal) : null;
        }
        if (function.parameters().size() != signature.parameters().size()) return null;
        final Node clause = function.suffix().<Node>map(suffix -> suffix).orElse(function);
        for (int index = 0; index < function.parameters().size(); index++) {
            final var parameter = function.parameters().get(index);
            final var actual = unique(graph, parameter, Relation.HAS_TYPE, ComputedType.class);
            if (graph.parent(parameter).orElse(null) != clause || actual == null
                || graph.parameterWrittenType(parameter).isEmpty()) return null;
            final var normalized = actual.qualifiers() == CvQualifiers.NONE ? actual
                : unique(graph, actual, Relation.TYPE_UNQUALIFIED, ComputedType.class);
            if (normalized == null || normalized.kind() != actual.kind()
                || normalized.qualifiers() != CvQualifiers.NONE
                || normalized != signature.parameters().get(index)) return null;
        }
        return new Header(type, signature, ordinal);
    }

    private static boolean validHeader(final Graph graph, final Function function) {
        final var pending = new ArrayDeque<Node>();
        // A returned-function suffix is part of the declarator but not the
        // declared function's own clause; its default cannot become available.
        if (function.declarator().isPresent()) pending.push(function.declarator().orElseThrow());
        else function.parameters().forEach(pending::push);
        while (!pending.isEmpty()) {
            final var node = pending.pop();
            if (node instanceof SyntaxError || node instanceof AlternativeNode) return false;
            if (node instanceof Parameter parameter) {
                if (parameter.isUnprovedParenthesizedName()) return false;
                if (parameter.defaultArgument().isPresent()
                    && (function.parameters().stream().noneMatch(p -> p == parameter)
                        || graph.parent(parameter.defaultArgument().orElseThrow()).orElse(null) != parameter)) return false;
            }
            for (final var role : node.type().children()) node.children(role.tag()).forEach(pending::push);
        }
        return true;
    }

    private static boolean accumulate(final Function function, final Parameter[] slots) {
        for (int index = 0; index < function.parameters().size(); index++) {
            final var parameter = function.parameters().get(index);
            if (parameter.defaultArgument().isEmpty()) continue;
            if (slots[index] != null) return false;
            slots[index] = parameter;
        }
        // The known defaults must be a contiguous suffix at every declaration
        // point. A later declaration cannot retroactively fix an earlier gap.
        boolean defaultSeen = false;
        for (final var slot : slots) {
            if (slot != null) defaultSeen = true;
            else if (defaultSeen) return false;
        }
        return true;
    }

    private static <T extends Node> T unique(final Graph graph, final Node source, final Relation relation, final Class<T> kind) {
        final var targets = graph.edges(source).stream().filter(edge -> edge.relation() == relation).map(Edge::node).toList();
        return targets.size() == 1 && kind.isInstance(targets.getFirst()) ? kind.cast(targets.getFirst()) : null;
    }
}
