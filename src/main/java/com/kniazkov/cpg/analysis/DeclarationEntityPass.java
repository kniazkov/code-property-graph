/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.DeclarationKind;
import com.kniazkov.cpg.graph.FunctionSignature;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.DeclarationEntity;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Project;
import com.kniazkov.cpg.tree.Scope;
import com.kniazkov.cpg.tree.StorageClass;
import com.kniazkov.cpg.tree.SyntaxError;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Indexes only proved compatible declarations in a supported lexical region. */
public final class DeclarationEntityPass implements Pass {

    private final boolean reportErrors;

    public DeclarationEntityPass(final boolean reportErrors) {
        this.reportErrors = reportErrors;
    }

    @Override public void run(final Graph input, final Writer writer) {
        // Project order, unlike the identity parent index's order, is a
        // stable structural sequence. Each unit's lexical entities remain
        // separate even when the canonical scalar type pool is shared.
        final List<? extends Node> units = input.root() instanceof Project project
            ? project.translationUnits() : List.of(input.root());
        // An ordinary graph has no claimed identifier declarations. Avoid
        // constructing a whole-graph shadow/replay index for each unit.
        final var replay = ClassOccurrenceReplay.hasClaims(input) ? new UnresolvedNameShadows(input).occurrences() : null;
        for (final Node node : units) {
            if (node instanceof TranslationUnit unit && unit.declarationSequenceKnown()) {
                input.scope(unit).ifPresent(scope -> indexUnit(input, writer, unit, scope, replay));
            }
        }
    }

    private void indexUnit(final Graph graph, final Writer writer, final TranslationUnit unit, final Scope scope,
                           final ClassOccurrenceReplay replay) {
        // The written declaration sequence is in preprocessed order. It is
        // independent of physical offsets and of the order of hash indexes.
        final Map<String, List<Node>> byName = new LinkedHashMap<>();
        for (final Node occurrence : unit.declarations()) {
            switch (occurrence) {
                case Function function -> add(byName, function.name(), function);
                case Declaration declaration -> declaration.declarators().forEach(item -> add(byName, item.name(), item));
                case CppClass clazz -> add(byName, clazz.name(), clazz);
                // A previously recovered bare alias header can still name
                // a potential conflicting occurrence. It proves no entity.
                case SyntaxError error -> error.rejectedHeader().ifPresent(header -> add(byName, header.name().name(), error));
                default -> { }
            }
        }
        for (final var entry : byName.entrySet()) {
            if (replay != null && replay.affects(scope, entry.getKey())) continue;
            if (entry.getValue().stream().allMatch(Declarator.class::isInstance)) {
                indexObjects(graph, writer, scope, entry.getKey(), entry.getValue());
            } else {
                indexFunctions(graph, writer, scope, entry.getKey(), entry.getValue());
            }
        }
    }

    private static void add(final Map<String, List<Node>> names, final String name, final Node occurrence) {
        names.computeIfAbsent(name, unused -> new ArrayList<>()).add(occurrence);
    }

    private record ObjectOccurrence(Declarator syntax, ComputedType type) { }

    private void indexObjects(final Graph graph, final Writer writer, final Scope scope,
                              final String name, final List<Node> occurrences) {
        // This stage adds identity for repeated ordinary objects only. A
        // single declaration does not require a separate identity vertex yet.
        if (occurrences.size() < 2) return;
        final var declarators = occurrences.stream().map(Declarator.class::cast).toList();
        final var completion = graph.ordinaryArrayCompletion(declarators).orElse(null);
        if (completion != null) {
            for (final var conflict : completion.conflicts()) {
                reportObject(graph, writer, conflict, DiagnosticCodes.CONFLICTING_OBJECT_TYPE, name);
            }
            if (completion.type() != null) {
                publishObject(graph, writer, scope, name, declarators, completion.type());
            }
            return;
        }
        final Set<Integer> ordinals = new HashSet<>();
        final List<ObjectOccurrence> group = new ArrayList<>();
        for (final Node node : occurrences) {
            final var declarator = (Declarator) node;
            final var declaring = graph.incoming(declarator, Relation.DECLARES);
            final var ordinal = declarator.property(Properties.TOKEN_ORDINAL).orElse(null);
            final var type = graph.ordinaryObjectDeclarationType(declarator).orElse(null);
            if (declaring.size() != 1 || !declaring.contains(scope) || ordinal == null
                || !ordinals.add(ordinal) || type == null) return;
            group.add(new ObjectOccurrence(declarator, type));
        }
        // A conflicting type invalidates the whole object bucket. Objects
        // cannot overload by type. Canonical identity is the positive proof;
        // duplicate imported equivalent types alone are not a type conflict.
        final var first = group.getFirst();
        boolean conflict = false;
        for (final var item : group) {
            if (item.type() == first.type()) continue;
            conflict = true;
            if (graph.differentOrdinaryObjectTypes(first.type(), item.type())) {
                reportObject(graph, writer, item.syntax(), DiagnosticCodes.CONFLICTING_OBJECT_TYPE, name);
            }
        }
        if (conflict) return;
        publishObject(graph, writer, scope, name, declarators, first.type());
    }

    private void publishObject(final Graph graph, final Writer writer, final Scope scope, final String name,
                               final List<Declarator> declarations, final ComputedType type) {
        if (declarations.stream().anyMatch(item -> graph.edges(item).stream()
            .anyMatch(edge -> edge.relation() == Relation.HAS_ENTITY))) return;
        final var entity = new DeclarationEntity(name, DeclarationEntity.Kind.OBJECT);
        for (final var item : declarations) writer.addEdge(item, entity, Relation.HAS_ENTITY);
        writer.addEdge(entity, scope, Relation.ENTITY_SCOPE);
        writer.addEdge(entity, type, Relation.ENTITY_TYPE);
        final var definitions = declarations.stream()
            .filter(item -> graph.declarationKind(item).orElse(null) == DeclarationKind.DEFINITION).toList();
        if (definitions.size() == 1) {
            writer.addEdge(entity, definitions.getFirst(), Relation.ENTITY_DEFINITION);
        } else if (definitions.size() > 1) {
            // The supported same-region declarations denote one object,
            // but each later definition violates the one-definition rule.
            for (final var duplicate : definitions.subList(1, definitions.size())) {
                reportObject(graph, writer, duplicate, DiagnosticCodes.DUPLICATE_OBJECT_DEFINITION, name);
            }
        }
    }

    private void reportObject(final Graph graph, final Writer writer, final Declarator syntax,
                              final String code, final String name) {
        if (reportErrors) {
            DiagnosticCollector.publish(graph, writer, syntax, new Diagnostic(syntax.fragment().orElse(null),
                Diagnostic.Phase.SEMANTIC, Diagnostic.Severity.ERROR, code, List.of(name)));
        }
    }

    private record FunctionOccurrence(Function syntax, ComputedType type, FunctionSignature signature, DeclarationKind role) { }

    private void indexFunctions(final Graph graph, final Writer writer, final Scope scope,
                                final String name, final List<Node> occurrences) {
        final Map<List<ComputedType>, List<FunctionOccurrence>> overloads = new LinkedHashMap<>();
        final Set<Integer> ordinals = new HashSet<>();
        for (final Node node : occurrences) {
            if (!(node instanceof Function function)) return; // Object/class/typedef cases are separate.
            final var shape = provedFunction(graph, scope, function, ordinals);
            if (shape == null) return;
            // An absent or unsupported signature might refer to the same
            // entity, and even conceal another definition. Do not publish
            // conclusions for a partial name bucket. Return type is NOT
            // an overload discriminator; check it after grouping slots.
            overloads.computeIfAbsent(shape.signature().parameters(), unused -> new ArrayList<>()).add(shape);
        }
        for (final var overload : overloads.values()) {
            publishFunction(graph, writer, scope, name, overload);
        }
    }

    private static FunctionOccurrence provedFunction(final Graph graph, final Scope scope, final Function function,
                                                       final Set<Integer> ordinals) {
        final var declaring = graph.incoming(function, Relation.DECLARES);
        if (declaring.size() != 1 || !declaring.contains(scope)
            || function.isVariadic() || function.isMethodConst()) return null;
        final var storage = function.storageClass().orElse(null);
        // Direct unit-scope default/extern are the supported common
        // spelling here. Linkage, static and scope reconciliation follow.
        if (storage != null && storage != StorageClass.EXTERN) return null;
        final var ordinal = function.property(Properties.TOKEN_ORDINAL).orElse(null);
        if (ordinal == null || !ordinals.add(ordinal)) return null;
        final var role = graph.declarationKind(function).orElse(null);
        if (role != (function.bodyOptional().isPresent() ? DeclarationKind.DEFINITION : DeclarationKind.DECLARATION_ONLY)) {
            // Damaged syntax is not a proved declaration or definition.
            return null;
        }
        final var type = graph.functionType(function).orElse(null);
        final var signature = type == null ? null : graph.functionSignature(type).orElse(null);
        return signature == null ? null : new FunctionOccurrence(function, type, signature, role);
    }

    private void publishFunction(final Graph graph, final Writer writer, final Scope scope,
                                 final String name, final List<FunctionOccurrence> group) {
        final var first = group.getFirst();
        boolean conflict = false;
        for (final var item : group) {
            if (item.signature().result() != first.signature().result()) {
                conflict = true;
                if (reportErrors) {
                    DiagnosticCollector.publish(graph, writer, item.syntax(), new Diagnostic(
                        item.syntax().fragment().orElse(null), Diagnostic.Phase.SEMANTIC, Diagnostic.Severity.ERROR,
                        DiagnosticCodes.CONFLICTING_FUNCTION_RESULT, List.of(name)));
                }
            } else if (item.type() != first.type()) {
                // Imported duplicate, noncanonical type nodes are not
                // sufficient proof of identical semantic identity.
                conflict = true;
            }
        }
        if (conflict) return;
        // The pass normally consumes a fresh syntax/type snapshot. On a
        // prepared graph, never append another identity beside a previous
        // membership (including a malformed imported one).
        if (group.stream().anyMatch(item -> graph.edges(item.syntax()).stream()
            .anyMatch(edge -> edge.relation() == Relation.HAS_ENTITY))) return;
        final var entity = new DeclarationEntity(name, DeclarationEntity.Kind.FUNCTION);
        for (final var item : group) writer.addEdge(item.syntax(), entity, Relation.HAS_ENTITY);
        writer.addEdge(entity, scope, Relation.ENTITY_SCOPE);
        writer.addEdge(entity, first.type(), Relation.ENTITY_TYPE);
        final var definitions = group.stream().filter(item -> item.role() == DeclarationKind.DEFINITION).toList();
        if (definitions.size() == 1) {
            writer.addEdge(entity, definitions.getFirst().syntax(), Relation.ENTITY_DEFINITION);
        }
        // Multiple compatible definitions may denote the same entity, but
        // no unique definition is established. The ODR check is separate.
    }
}
