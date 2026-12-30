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
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Objects;
import java.util.Set;

/** Pure proof of default availability in actual declaration prefixes, shared by writing and reading. */
public final class DefaultArgumentHistory {
    private DefaultArgumentHistory() { }

    public enum ProblemKind { DUPLICATE, MISSING }

    /** A problem proved at the current written declaration, never at an earlier occurrence. */
    public record Problem(ProblemKind kind, int position, Parameter parameter) {
        public Problem {
            Objects.requireNonNull(kind);
            Objects.requireNonNull(parameter);
            if (position < 0) throw new IllegalArgumentException("A problem requires an actual parameter position");
        }
    }

    /** UNPROVEN never exposes slots. Problems, if any, belong only to the queried point. */
    public record Result(DefaultArguments.Status status, List<DefaultArguments.Slot> slots, List<Problem> problems) {
        public Result {
            Objects.requireNonNull(status);
            slots = List.copyOf(slots);
            problems = List.copyOf(problems);
            if (status == DefaultArguments.Status.COMPLETE ? !problems.isEmpty() : !slots.isEmpty()) {
                throw new IllegalArgumentException("Inconsistent default availability proof");
            }
        }
    }

    private static final Result UNKNOWN = new Result(DefaultArguments.Status.UNPROVEN, List.of(), List.of());

    static Optional<List<DefaultArguments.Slot>> provedSlots(final Graph graph, final Function function) {
        if (!(graph.parent(function).orElse(null) instanceof TranslationUnit unit)) return Optional.empty();
        final var result = prepare(graph, unit).inspect(function);
        return result.status() == DefaultArguments.Status.COMPLETE ? Optional.of(result.slots()) : Optional.empty();
    }

    /** Indexes the lexical sequence once for all functions in this unit; no graph facts are changed. */
    public static Index prepare(final Graph graph, final TranslationUnit unit) {
        return new Index(graph, unit);
    }

    public static final class Index {
        private final Graph graph;
        private final TranslationUnit unit;
        private final Scope scope;
        private final Map<Node, Integer> positions = new IdentityHashMap<>();
        private final Map<String, List<Node>> names = new LinkedHashMap<>();
        private final Map<String, List<Node>> declarations = new LinkedHashMap<>();
        private int firstUnknown = Integer.MAX_VALUE;

        private Index(final Graph graph, final TranslationUnit unit) {
            this.graph = graph;
            this.unit = unit;
            final var candidate = unique(graph, unit, Relation.HAS_SCOPE, Scope.class);
            scope = candidate != null && unit.declarationSequenceKnown()
                && graph.incoming(candidate, Relation.HAS_SCOPE).equals(Set.of(unit)) ? candidate : null;
            if (scope == null) return;
            int position = 0;
            for (final var occurrence : unit.declarations()) {
                positions.put(occurrence, position);
                switch (occurrence) {
                    case Function function -> add(names, function.name(), function);
                    case Declaration declaration -> {
                        // Grouped declarators are still distinct names at this actual source position.
                        declaration.declarators().forEach(d -> add(names, d.name(), declaration));
                    }
                    case CppClass clazz -> add(names, clazz.name(), clazz);
                    case SyntaxError error -> {
                        if (error.rejectedHeader().isPresent()) {
                            add(names, error.rejectedHeader().orElseThrow().name().name(), error);
                        } else {
                            firstUnknown = Math.min(firstUnknown, position);
                        }
                    }
                    case AlternativeNode ignored -> firstUnknown = Math.min(firstUnknown, position);
                    default -> { }
                }
                position++;
            }
            for (final var edge : graph.edges(scope)) {
                if (edge.relation() == Relation.DECLARES) {
                    edge.node().property(Properties.NAME).ifPresent(name -> add(declarations, name, edge.node()));
                }
            }
        }

        private static void add(final Map<String, List<Node>> index, final String name, final Node node) {
            index.computeIfAbsent(name, unused -> new ArrayList<>()).add(node);
        }

        /** Computes one point, using only earlier declarations in this same lexical sequence. */
        public Result inspect(final Function function) {
            final var position = positions.get(function);
            if (scope == null || position == null || position >= firstUnknown
                || graph.parent(function).orElse(null) != unit) return UNKNOWN;
            final var current = prove(graph, function, scope);
            if (current == null) return UNKNOWN;
            final var slots = new Parameter[current.signature().parameters().size()];
            final Set<Node> seen = Collections.newSetFromMap(new IdentityHashMap<>());
            int previous = -1;
            for (final Node occurrence : names.getOrDefault(function.name(), List.of())) {
                if (!(occurrence instanceof Function other)) return UNKNOWN;
                final var item = prove(graph, other, scope);
                if (item == null || item.ordinal() <= previous || item.ordinal() > current.ordinal()) return UNKNOWN;
                previous = item.ordinal();
                seen.add(other);
                // A proved different parameter vector is an overload. The
                // result is not an overload discriminator.
                if (item.signature().parameters().equals(current.signature().parameters())) {
                    if (item.type() != current.type() || !validHeader(graph, other)) return UNKNOWN;
                    final var problems = accumulate(other, slots);
                    if (!problems.isEmpty()) {
                        // Earlier errors do not become reports at later points;
                        // the availability of that tainted prefix is unknown.
                        return other == function && completeIndex(function.name(), current.ordinal(), seen)
                            ? new Result(DefaultArguments.Status.UNPROVEN, List.of(), problems) : UNKNOWN;
                    }
                }
                if (occurrence == function) {
                    if (!completeIndex(function.name(), current.ordinal(), seen)) return UNKNOWN;
                    final var result = new ArrayList<DefaultArguments.Slot>();
                    for (int index = 0; index < slots.length; index++) {
                        if (slots[index] != null) result.add(new DefaultArguments.Slot(index, slots[index]));
                    }
                    return new Result(DefaultArguments.Status.COMPLETE, result, List.of());
                }
            }
            return UNKNOWN;
        }

        private boolean completeIndex(final String name, final int ordinal, final Set<Node> seen) {
            for (final var node : declarations.getOrDefault(name, List.of())) {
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

    private static List<Problem> accumulate(final Function function, final Parameter[] slots) {
        final var problems = new ArrayList<Problem>();
        for (int index = 0; index < function.parameters().size(); index++) {
            final var parameter = function.parameters().get(index);
            if (parameter.defaultArgument().isEmpty()) continue;
            if (slots[index] != null) {
                // Even identical text is a second written definition.
                problems.add(new Problem(ProblemKind.DUPLICATE, index, parameter));
            } else {
                slots[index] = parameter;
            }
        }
        // The known defaults must be a contiguous suffix at every declaration
        // point. A later declaration cannot retroactively fix an earlier gap.
        boolean defaultSeen = false;
        for (int index = 0; index < slots.length; index++) {
            if (slots[index] != null) defaultSeen = true;
            else if (defaultSeen && index < function.parameters().size()) {
                problems.add(new Problem(ProblemKind.MISSING, index, function.parameters().get(index)));
            }
        }
        return problems;
    }

    private static <T extends Node> T unique(final Graph graph, final Node source, final Relation relation, final Class<T> kind) {
        final var targets = graph.edges(source).stream().filter(edge -> edge.relation() == relation).map(Edge::node).toList();
        return targets.size() == 1 && kind.isInstance(targets.getFirst()) ? kind.cast(targets.getFirst()) : null;
    }
}
