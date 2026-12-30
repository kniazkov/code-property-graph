/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.AlternativeNode;
import com.kniazkov.cpg.tree.Assignment;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.ComputedType.Kind;
import com.kniazkov.cpg.tree.CvQualifiers;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Expression;
import com.kniazkov.cpg.tree.ImplicitConversion;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Parameter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** Records proven initializer and direct address conversions from existing type facts. */
public final class InitializerConversionPass implements Pass {
    enum PhaseSelection { ALL, PARAMETERS, ORDINARY }

    private final PhaseSelection selection;

    /** Preserves the standalone pass contract: all supported conversion sites. */
    public InitializerConversionPass() {
        this(PhaseSelection.ALL);
    }

    InitializerConversionPass(final PhaseSelection selection) {
        this.selection = selection;
    }

    @Override
    public void run(final Graph graph, final Writer writer) {
        final var defaults = new DefaultConversionProof(graph);
        final var pending = new ArrayDeque<Node>();
        pending.push(graph.root());
        while (!pending.isEmpty()) {
            final Node node = pending.pop();
            if (selection != PhaseSelection.PARAMETERS && node instanceof Declarator declarator) {
                declarator.initializer().ifPresent(source -> record(graph, writer, declarator, source));
            } else if (selection != PhaseSelection.ORDINARY && node instanceof Parameter parameter) {
                // A default conversion applies to the written declaration site,
                // never to a fabricated argument at a later invocation.
                parameter.defaultArgument().filter(source -> defaults.proved(parameter, source))
                    .ifPresent(source -> record(graph, writer, parameter, source));
            } else if (selection != PhaseSelection.PARAMETERS && node instanceof Assignment assignment
                && AddressCompatibility.address(assignment.right())
                && knownType(graph, assignment) != null) {
                // A valid modifiable target was established by expression typing.
                recordAddress(graph, writer, assignment, knownType(graph, assignment.left()), assignment.right());
            }
            // Only site kinds are partitioned here. An assignment inside a
            // written default still belongs to the ordinary conversion phase.
            final List<? extends Node> rejected = node instanceof AlternativeNode choice
                ? choice.alternatives() : List.of();
            for (final var role : new ArrayList<>(node.type().children()).reversed()) {
                for (final Node child : node.children(role.tag()).reversed()) {
                    if (rejected.stream().noneMatch(candidate -> candidate == child)) {
                        pending.push(child);
                    }
                }
            }
        }
    }

    private static void record(final Graph graph, final Writer writer, final Node site,
                               final Expression source) {
        final ComputedType target = knownType(graph, site);
        if (AddressCompatibility.address(source)) {
            recordAddress(graph, writer, site, target, source);
            return;
        }
        final ComputedType original = knownType(graph, source);
        if (!intToDouble(target, original)) {
            // Declaration qualifiers do not by themselves prove the value
            // conversions involved in initializing a qualified object.
            return;
        }
        // Keep occurrence ownership and the native type on the original expression.
        // The incoming site edge and outgoing source edge answer different questions.
        final var conversion = new ImplicitConversion(source.fragment().orElse(null));
        writer.addEdge(site, conversion, Relation.HAS_CONVERSION);
        writer.addEdge(conversion, source, Relation.CONVERSION_SOURCE);
        writer.addEdge(conversion, target, Relation.HAS_TYPE);
    }

    private static void recordAddress(final Graph graph, final Writer writer, final Node site,
                                      final ComputedType target, final Expression source) {
        final ComputedType original = knownType(graph, source);
        final var result = AddressCompatibility.compare(graph, target, original,
            type -> AddressCompatibility.related(graph, type, Relation.TYPE_ELEMENT),
            type -> AddressCompatibility.unqualified(graph, type));
        if (result != AddressCompatibility.Result.ADD_CV) {
            return; // Identity initialization is not an invented conversion; unknown/rejected forms have no conversion.
        }
        final ComputedType valueType = AddressCompatibility.unqualified(graph, target);
        if (valueType == null || graph.edges(site).stream().filter(edge -> edge.relation() == Relation.HAS_CONVERSION)
            .map(com.kniazkov.cpg.graph.Edge::node).anyMatch(existing -> existing instanceof ImplicitConversion
                && graph.edges(existing).stream().anyMatch(edge -> edge.relation() == Relation.CONVERSION_SOURCE && edge.node() == source)
                && graph.edges(existing).stream().anyMatch(edge -> edge.relation() == Relation.HAS_TYPE && edge.node() == valueType))) {
            return;
        }
        final var conversion = new ImplicitConversion(source.fragment().orElse(null));
        writer.addEdge(site, conversion, Relation.HAS_CONVERSION);
        writer.addEdge(conversion, source, Relation.CONVERSION_SOURCE);
        writer.addEdge(conversion, valueType, Relation.HAS_TYPE);
    }

    /** The same narrow scalar rule is used by ordinary and written-default initializers. */
    static boolean intToDouble(final ComputedType target, final ComputedType original) {
        return target != null && original != null && target.kind() == Kind.DOUBLE && original.kind() == Kind.INT
            && target.qualifiers() == CvQualifiers.NONE && original.qualifiers() == CvQualifiers.NONE;
    }

    static ComputedType knownType(final Graph graph, final Node node) {
        final var edges = graph.edges(node).stream().filter(edge -> edge.relation() == Relation.HAS_TYPE).toList();
        return edges.size() == 1 && edges.getFirst().node() instanceof ComputedType type ? type : null;
    }
}
