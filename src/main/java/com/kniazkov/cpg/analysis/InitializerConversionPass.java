/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.AlternativeNode;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.ComputedType.Kind;
import com.kniazkov.cpg.tree.CvQualifiers;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Expression;
import com.kniazkov.cpg.tree.ImplicitConversion;
import com.kniazkov.cpg.tree.Node;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** Records int-to-double initializer conversions from existing type facts. */
public final class InitializerConversionPass implements Pass {

    @Override
    public void run(final Graph graph, final Writer writer) {
        final var pending = new ArrayDeque<Node>();
        pending.push(graph.root());
        while (!pending.isEmpty()) {
            final Node node = pending.pop();
            if (node instanceof Declarator declarator) {
                declarator.initializer().ifPresent(source -> record(graph, writer, declarator, source));
            }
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

    private static void record(final Graph graph, final Writer writer, final Declarator site,
                               final Expression source) {
        final ComputedType target = knownType(graph, site);
        final ComputedType original = knownType(graph, source);
        if (target == null || original == null || target.kind() != Kind.DOUBLE || original.kind() != Kind.INT
            || target.qualifiers() != CvQualifiers.NONE || original.qualifiers() != CvQualifiers.NONE) {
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

    private static ComputedType knownType(final Graph graph, final Node node) {
        final var edges = graph.edges(node).stream().filter(edge -> edge.relation() == Relation.HAS_TYPE).toList();
        return edges.size() == 1 && edges.getFirst().node() instanceof ComputedType type ? type : null;
    }
}
