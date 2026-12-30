/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.graph;

import com.kniazkov.cpg.tree.AlternativeNode;
import com.kniazkov.cpg.tree.Call;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.CvQualifiers;
import com.kniazkov.cpg.tree.DefaultApplication;
import com.kniazkov.cpg.tree.DeclarationEntity;
import com.kniazkov.cpg.tree.Expression;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.ImplicitConversion;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Parameter;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.SyntaxError;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** Validates persisted effective slots without selecting or publishing a call. */
final class EffectiveArgumentProjection {

    private EffectiveArgumentProjection() { }

    static Optional<EffectiveArguments> read(final Graph graph, final Call call) {
        Objects.requireNonNull(call);
        if (!graph.treeNodes().contains(call) || !committed(graph, call)) return Optional.empty();
        final var statusText = graph.property(call, Properties.EFFECTIVE_ARGUMENT_STATUS).orElse(null);
        final var count = graph.property(call, Properties.EFFECTIVE_ARGUMENT_COUNT).orElse(null);
        if (statusText == null || count == null || count < 0) return Optional.empty();
        final EffectiveArguments.Status status;
        try {
            status = EffectiveArguments.Status.valueOf(statusText);
        } catch (final IllegalArgumentException invalid) {
            return Optional.empty();
        }
        final var targets = targets(graph, call, Relation.EFFECTIVE_TARGET);
        final var applications = targets(graph, call, Relation.HAS_DEFAULT_APPLICATION);
        if (status == EffectiveArguments.Status.UNPROVEN) {
            return count == 0 && targets.isEmpty() && applications.isEmpty()
                ? Optional.of(new EffectiveArguments(status, Optional.empty(), List.of())) : Optional.empty();
        }
        if (!(call instanceof NamedCall named) || inWrittenDefault(graph, call)
            || targets.size() != 1 || !(targets.getFirst() instanceof Function target)) return Optional.empty();
        final var plan = prepare(graph, named, expression -> knownType(graph, expression));
        if (plan.status() != EffectiveArguments.Status.COMPLETE || plan.target().orElse(null) != target) return Optional.empty();
        final var executed = targets(graph, call, Relation.CALLS);
        if (!executed.isEmpty() && !executed.equals(List.of(target))) return Optional.empty();
        final int written = call.arguments().size();
        if (count != plan.slots().size() || applications.size() != count - written) return Optional.empty();
        final Map<Integer, DefaultApplication> byPosition = new HashMap<>();
        for (final Node node : applications) {
            if (!(node instanceof DefaultApplication application) || graph.treeNodes().contains(application)
                || !graph.incoming(application, Relation.HAS_DEFAULT_APPLICATION).equals(Set.of(call))
                || application.position() < written || application.position() >= count
                || byPosition.put(application.position(), application) != null) return Optional.empty();
        }
        final var slots = new ArrayList<EffectiveArguments.Slot>();
        for (final var slot : plan.slots()) {
            if (slot instanceof EffectiveArgumentPlan.Written value) {
                slots.add(new EffectiveArguments.Written(value.position(), value.source(), value.type()));
            } else if (slot instanceof EffectiveArgumentPlan.Defaulted value) {
                final var application = byPosition.get(value.position());
                if (application == null
                    || !targets(graph, application, Relation.APPLICATION_PARAMETER).equals(List.of(value.parameter()))
                    || !targets(graph, application, Relation.APPLICATION_EXPRESSION).equals(List.of(value.source()))
                    || knownType(graph, application) != value.type() || !sameRange(application, value.source())
                    || !targets(graph, application, Relation.APPLICATION_CONVERSION).equals(value.conversion().stream().toList())) {
                    return Optional.empty();
                }
                slots.add(new EffectiveArguments.Defaulted(value.position(), value.source(), value.type(), application,
                    value.parameter(), value.conversion()));
            }
        }
        return Optional.of(new EffectiveArguments(status, Optional.of(target), slots));
    }

    /**
     * Pure graph-side proof also used by the persisted projection. A typing
     * visitor can supply its in-flight written types; defaults themselves must
     * already have committed declaration-context type and conversion facts.
     */
    static EffectiveArgumentPlan prepare(final Graph graph, final NamedCall call,
        final java.util.function.Function<Expression, ComputedType> typed) {
        Objects.requireNonNull(typed);
        final var lookup = graph.callLookup(call).orElse(null);
        final boolean affected = lookup != null && lookup.candidates().stream().anyMatch(EffectiveArgumentProjection::writesDefault);
        final var unknown = EffectiveArgumentPlan.unproven(affected);
        if (!graph.treeNodes().contains(call) || !committed(graph, call) || inWrittenDefault(graph, call)
            || !targets(graph, call, Relation.REFERS_TO).isEmpty()) return unknown;
        final Visible visible = visible(graph, call);
        if (visible == null) return unknown;
        final var executed = targets(graph, call, Relation.CALLS);
        if (!executed.isEmpty() && !executed.equals(List.of(visible.target()))) return unknown;
        final var argumentTypes = visible.signature().parameters();
        final int written = call.arguments().size();
        if (written > argumentTypes.size()) return unknown;
        final var available = DefaultArgumentHistory.provedSlots(graph, visible.latest()).orElse(null);
        if (available == null) return unknown;
        if (graph.hasDefaultArgumentFacts(visible.latest())) {
            final var recorded = graph.defaultArguments(visible.latest()).orElse(null);
            if (recorded == null || recorded.status() != DefaultArguments.Status.COMPLETE
                || !recorded.slots().equals(available)) return unknown;
        }
        final var slots = new ArrayList<EffectiveArgumentPlan.Slot>();
        for (int index = 0; index < argumentTypes.size(); index++) {
            final ComputedType type = argumentTypes.get(index);
            if (type.qualifiers() != CvQualifiers.NONE || type.kind() == ComputedType.Kind.REFERENCE
                || type.kind() == ComputedType.Kind.FUNCTION || type.kind() == ComputedType.Kind.ARRAY
                || type.kind() == ComputedType.Kind.VOID) return unknown;
            if (index < written) {
                final Expression source = call.arguments().get(index);
                if (graph.parent(source).orElse(null) != call || typed.apply(source) != type
                    || !cleanSyntax(graph, source)
                    || !targets(graph, source, Relation.HAS_TYPE).isEmpty() && knownType(graph, source) != type) return unknown;
                slots.add(new EffectiveArgumentPlan.Written(index, source, type));
            } else {
                Parameter parameter = null;
                for (final var slot : available) {
                    if (slot.position() == index) parameter = slot.parameter();
                }
                final var value = defaulted(graph, index, parameter, type);
                if (value == null) return unknown;
                slots.add(value);
            }
        }
        return new EffectiveArgumentPlan(affected, EffectiveArguments.Status.COMPLETE,
            Optional.of(visible.target()), Optional.of(visible.latest()), slots);
    }

    private static boolean writesDefault(final Function function) {
        return function.parameters().stream().anyMatch(parameter -> parameter.defaultArgument().isPresent());
    }

    /**
     * Use the actual ordered visible prefix, not a global entity's later
     * definition or a declaration which did not yet contribute defaults.
     * This first projection intentionally accepts only one canonical group.
     */
    private static Visible visible(final Graph graph, final NamedCall call) {
        final var lookup = graph.callLookup(call).orElse(null);
        if (lookup == null || lookup.status() != CallLookupResult.Status.FOUND) return null;
        final var list = lookup.candidates();
        final var first = list.getFirst();
        final var type = graph.functionType(first).orElse(null);
        final var signature = type == null ? null : graph.functionSignature(type).orElse(null);
        if (signature == null) return null;
        final var entity = graph.declarationEntity(first).orElse(null);
        if (entity == null && (list.size() != 1 || !targets(graph, first, Relation.HAS_ENTITY).isEmpty())) return null;
        if (entity != null && (entity.kind() != DeclarationEntity.Kind.FUNCTION || !definitionsAgree(graph, entity))) return null;
        Function definition = null;
        for (final Function candidate : list) {
            if (graph.functionType(candidate).orElse(null) != type
                || entity != null && graph.declarationEntity(candidate).orElse(null) != entity) return null;
            if (candidate.bodyOptional().isPresent()) {
                if (definition != null) return null;
                definition = candidate;
            }
        }
        return new Visible(definition == null ? first : definition, list.getLast(), signature);
    }

    private record Visible(Function target, Function latest, FunctionSignature signature) { }

    private static boolean definitionsAgree(final Graph graph, final DeclarationEntity entity) {
        final var definitions = graph.entityOccurrences(entity).stream()
            .filter(node -> graph.declarationKind(node).orElse(null) == DeclarationKind.DEFINITION).toList();
        final var recorded = targets(graph, entity, Relation.ENTITY_DEFINITION);
        return definitions.size() == 1 ? recorded.size() == 1
            && graph.entityDefinition(entity).orElse(null) == definitions.getFirst() : recorded.isEmpty();
    }

    private static EffectiveArgumentPlan.Defaulted defaulted(final Graph graph, final int position,
                                                               final Parameter parameter, final ComputedType type) {
        if (parameter == null) return null;
        final var source = parameter.defaultArgument().orElse(null);
        if (source == null || graph.parent(source).orElse(null) != parameter || !cleanDefault(graph, source)) return null;
        final var original = knownType(graph, source);
        if (original == null) return null;
        final var recorded = targets(graph, parameter, Relation.HAS_CONVERSION);
        ImplicitConversion conversion = null;
        if (original == type) {
            if (!recorded.isEmpty()) return null;
        } else {
            if (recorded.size() != 1 || !(recorded.getFirst() instanceof ImplicitConversion actual)
                || graph.treeNodes().contains(actual)
                || !graph.incoming(actual, Relation.HAS_CONVERSION).equals(Set.of(parameter))
                || !targets(graph, actual, Relation.CONVERSION_SOURCE).equals(List.of(source))
                || knownType(graph, actual) != type || !sameRange(actual, source)) return null;
            conversion = actual;
        }
        return new EffectiveArgumentPlan.Defaulted(position, source, type, parameter, Optional.ofNullable(conversion));
    }

    private static boolean sameRange(final Node a, final Node b) {
        final Fragment first = a.fragment().orElse(null);
        final Fragment second = b.fragment().orElse(null);
        return first == null ? second == null : second != null
            && Objects.equals(first.source().name(), second.source().name())
            && first.begin().equals(second.begin()) && first.end().equals(second.end());
    }

    private static boolean cleanSyntax(final Graph graph, final Expression root) {
        final var pending = new ArrayDeque<Node>();
        pending.push(root);
        while (!pending.isEmpty()) {
            final Node node = pending.pop();
            if (node instanceof SyntaxError || node instanceof AlternativeNode
                || graph.property(node, Properties.INVALID_DEFAULT_NAME).orElse(false)) return false;
            for (final var role : node.type().children()) node.children(role.tag()).forEach(pending::push);
        }
        return true;
    }

    private static boolean cleanDefault(final Graph graph, final Expression root) {
        final var pending = new ArrayDeque<Node>();
        pending.push(root);
        while (!pending.isEmpty()) {
            final Node node = pending.pop();
            if (node instanceof SyntaxError || node instanceof AlternativeNode
                || graph.property(node, Properties.INVALID_DEFAULT_NAME).orElse(false)) return false;
            if (node instanceof Variable variable) {
                final var declaration = targets(graph, variable, Relation.REFERS_TO);
                if (declaration.size() != 1 || !graph.treeNodes().contains(declaration.getFirst())) return false;
            }
            if (node instanceof Call call) {
                if (!(call instanceof NamedCall named)) return false;
                final var visible = visible(graph, named);
                if (visible == null || !targets(graph, call, Relation.DEFAULT_CALL_TARGET).equals(List.of(visible.target()))
                    || !targets(graph, call, Relation.CALLS).isEmpty()
                    || knownType(graph, call) != visible.signature().result()
                    || call.arguments().size() != visible.signature().parameters().size()) return false;
                for (int i = 0; i < call.arguments().size(); i++) {
                    if (knownType(graph, call.arguments().get(i)) != visible.signature().parameters().get(i)) return false;
                }
            }
            for (final var role : node.type().children()) node.children(role.tag()).forEach(pending::push);
        }
        return true;
    }

    private static boolean committed(final Graph graph, final Node node) {
        for (Node child = node, parent = graph.parent(child).orElse(null); parent != null;
             child = parent, parent = graph.parent(child).orElse(null)) {
            if (child instanceof SyntaxError || parent instanceof SyntaxError
                || parent instanceof AlternativeNode choice && choice.alternatives().contains(child)) return false;
            if (parent instanceof TranslationUnit) return true;
        }
        return false;
    }

    private static boolean inWrittenDefault(final Graph graph, final Node node) {
        for (Node child = node, parent = graph.parent(child).orElse(null); parent != null;
             child = parent, parent = graph.parent(child).orElse(null)) {
            if (parent instanceof Parameter parameter && parameter.defaultArgument().orElse(null) == child) return true;
        }
        return false;
    }

    private static ComputedType knownType(final Graph graph, final Node node) {
        final var values = targets(graph, node, Relation.HAS_TYPE);
        return values.size() == 1 && values.getFirst() instanceof ComputedType type ? type : null;
    }

    private static List<Node> targets(final Graph graph, final Node node, final Relation relation) {
        return graph.edges(node).stream().filter(edge -> edge.relation() == relation).map(Edge::node).toList();
    }
}
