/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.graph;

import com.kniazkov.cpg.analysis.ClassNameIndex;

import com.kniazkov.cpg.tree.AlternativeNode;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Constructor;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.CvQualifiers;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.For;
import com.kniazkov.cpg.tree.If;
import com.kniazkov.cpg.tree.Identifier;
import com.kniazkov.cpg.tree.Switch;
import com.kniazkov.cpg.tree.While;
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
        final var result = switch (graph.parent(function).orElse(null)) {
            case TranslationUnit unit -> prepare(graph, unit).inspect(function);
            case Block block -> prepare(graph, block).inspect(function);
            case null, default -> UNKNOWN;
        };
        return result.status() == DefaultArguments.Status.COMPLETE ? Optional.of(result.slots()) : Optional.empty();
    }

    /** Indexes the lexical sequence once for all functions in this unit; no graph facts are changed. */
    public static Index prepare(final Graph graph, final TranslationUnit unit) {
        return new Index(graph, unit, unit.declarationSequenceKnown(), unit.declarations());
    }

    /** Local defaults are a separate lexical history, never inherited from a parent scope. */
    public static Index prepare(final Graph graph, final Block block) {
        return new Index(graph, block, supportedBlock(graph, block), block.statements());
    }

    /**
     * Only actual explicit blocks under a direct ordinary function body are
     * supported. Validate the entire lexical scope chain rather than assuming
     * an imported HAS_SCOPE edge or a synthetic substatement scope is enough.
     */
    public static boolean supportedBlock(final Graph graph, final Block block) {
        final var scopes = new ArrayList<Scope>();
        Node child = null;
        boolean body = false;
        for (Node node = block; node != null; child = node, node = graph.parent(node).orElse(null)) {
            if (node instanceof AlternativeNode || node instanceof SyntaxError
                || node instanceof CppClass || node instanceof Constructor) return false;
            if (node instanceof Function function) {
                if (body || function.bodyOptional().orElse(null) != child
                    || !(graph.parent(function).orElse(null) instanceof TranslationUnit unit)
                    || !unit.declarationSequenceKnown() || function.isMethodConst()) return false;
                // A later syntax error in this body can invalidate the
                // enclosing definition kind, but not the earlier lexical
                // declaration points. Prove actual ownership, not that role.
                final var unitScope = unique(graph, unit, Relation.HAS_SCOPE, Scope.class);
                if (unitScope == null || !graph.incoming(function, Relation.DECLARES).equals(Set.of(unitScope))) return false;
                body = true;
            }
            if (ambiguousHeader(node)) return false;
            final boolean opens = node instanceof Block || node instanceof Function || node instanceof TranslationUnit
                || node instanceof For || node instanceof If branch && branch.conditionDeclaration().isPresent()
                || node instanceof While loop && loop.conditionDeclaration().isPresent()
                || node instanceof Switch branch && branch.conditionDeclaration().isPresent();
            final var actual = graph.edges(node).stream().filter(e -> e.relation() == Relation.HAS_SCOPE).toList();
            if (opens) {
                if (actual.size() != 1 || !(actual.getFirst().node() instanceof Scope scope)
                    || !graph.incoming(scope, Relation.HAS_SCOPE).equals(Set.of(node))) return false;
                scopes.add(scope);
            } else if (!actual.isEmpty()) {
                return false;
            }
            if (node instanceof TranslationUnit) {
                if (!body) return false;
                for (int index = 0; index < scopes.size(); index++) {
                    final var links = graph.edges(scopes.get(index)).stream().filter(e -> e.relation() == Relation.PARENT_SCOPE).toList();
                    if (index + 1 == scopes.size() ? !links.isEmpty()
                        : links.size() != 1 || links.getFirst().node() != scopes.get(index + 1)) return false;
                }
                return true;
            }
        }
        return false;
    }

    private static boolean ambiguousHeader(final Node node) {
        return switch (node) {
            case If branch -> branch.conditionAmbiguity().isPresent();
            case While loop -> loop.conditionAmbiguity().isPresent();
            case For loop -> loop.conditionAmbiguity().isPresent()
                || loop.initializer().filter(AlternativeNode.class::isInstance).isPresent();
            case Switch branch -> branch.conditionAmbiguity().isPresent();
            default -> false;
        };
    }

    public static final class Index {
        private final Graph graph;
        private final Node region;
        private final Scope scope;
        private final Map<Node, Integer> positions = new IdentityHashMap<>();
        private final Map<String, List<Node>> names = new LinkedHashMap<>();
        private final Map<String, List<Node>> declarations = new LinkedHashMap<>();
        private int firstUnknown = Integer.MAX_VALUE;

        private Index(final Graph graph, final Node region, final boolean known, final List<? extends Node> sequence) {
            this.graph = graph;
            this.region = region;
            final var candidate = unique(graph, region, Relation.HAS_SCOPE, Scope.class);
            scope = candidate != null && known
                && graph.incoming(candidate, Relation.HAS_SCOPE).equals(Set.of(region)) ? candidate : null;
            if (scope == null) return;
            int position = 0;
            for (final var occurrence : sequence) {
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
                || graph.parent(function).orElse(null) != region) return UNKNOWN;
            if (ClassNameIndex.blocksImportedClaim(graph, scope, function.name(), function)) return UNKNOWN;
            final var current = proveOccurrence(function);
            if (current == null) return UNKNOWN;
            final var slots = new Parameter[current.signature().parameters().size()];
            final Set<Node> seen = Collections.newSetFromMap(new IdentityHashMap<>());
            int previous = -1;
            for (final Node occurrence : names.getOrDefault(function.name(), List.of())) {
                if (!(occurrence instanceof Function other)) return UNKNOWN;
                final var item = proveOccurrence(other);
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
                        return other == function && completeIndex(function.name(), current.ordinal(), position, seen)
                            ? new Result(DefaultArguments.Status.UNPROVEN, List.of(), problems) : UNKNOWN;
                    }
                }
                if (occurrence == function) {
                    if (!completeIndex(function.name(), current.ordinal(), position, seen)) return UNKNOWN;
                    final var result = new ArrayList<DefaultArguments.Slot>();
                    for (int index = 0; index < slots.length; index++) {
                        if (slots[index] != null) result.add(new DefaultArguments.Slot(index, slots[index]));
                    }
                    return new Result(DefaultArguments.Status.COMPLETE, result, List.of());
                }
            }
            return UNKNOWN;
        }

        private Header proveOccurrence(final Function function) {
            if (region instanceof Block block && (function.bodyOptional().isPresent()
                || conflictsWithHeader(graph, block, function.name()))) return null;
            return prove(graph, function, scope);
        }

        private boolean completeIndex(final String name, final int ordinal, final int position, final Set<Node> seen) {
            for (final var node : declarations.getOrDefault(name, List.of())) {
                if (node instanceof Identifier identifier && !ClassNameIndex.verifiedIntroducedOccurrence(graph, identifier)) continue;
                final var point = node.property(Properties.TOKEN_ORDINAL).orElse(null);
                // The structural prefix is authoritative. Do not accept an
                // imported earlier/unknown name that was absent from that prefix.
                if (point == null || point <= ordinal && !seen.contains(node)) return false;
                final var parent = graph.parent(node).orElse(null);
                // A later local declaration is not in this sequence; a later
                // direct object may exist but cannot invalidate an earlier prefix.
                if (parent != region && (!(parent instanceof Declaration)
                    || graph.parent(parent).orElse(null) != region)) {
                    if (!(region instanceof Block) || point <= ordinal) return false;
                    // A labeled or otherwise unsupported later statement
                    // cannot poison a preceding direct declaration if its
                    // actual position in this block is proved.
                    Node direct = node;
                    while (direct != null && graph.parent(direct).orElse(null) != region) {
                        direct = graph.parent(direct).orElse(null);
                    }
                    if (direct == null || positions.getOrDefault(direct, -1) <= position) return false;
                }
            }
            return true;
        }
    }

    private static boolean conflictsWithHeader(final Graph graph, final Block block, final String name) {
        // An outermost function body cannot redeclare a parameter. An explicit
        // nested block may shadow it and starts a different default history.
        return switch (graph.parent(block).orElse(null)) {
            case Function owner -> owner.bodyOptional().orElse(null) == block && owner.parameters().stream()
                .anyMatch(parameter -> parameter instanceof AlternativeNode || parameter.isUnprovedParenthesizedName()
                    || parameter.name().filter(name::equals).isPresent());
            case If branch -> declares(branch.conditionDeclaration(), name);
            case While loop -> declares(loop.conditionDeclaration(), name);
            case Switch branch -> declares(branch.conditionDeclaration(), name);
            case For loop -> declares(loop.conditionDeclaration(), name)
                || declares(loop.initializer().filter(Declaration.class::isInstance).map(Declaration.class::cast), name);
            case null, default -> false;
        };
    }

    private static boolean declares(final Optional<Declaration> declaration, final String name) {
        return declaration.stream().flatMap(group -> group.declarators().stream()).anyMatch(d -> d.name().equals(name));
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
