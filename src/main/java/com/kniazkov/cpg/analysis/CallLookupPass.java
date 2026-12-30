/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.AlternativeNode;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Parameter;
import com.kniazkov.cpg.tree.SyntaxError;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** Publishes ordinary unqualified called-name lookup, before any expression typing. */
public final class CallLookupPass implements Pass {
    private record Visit(Node node, Parameter defaultOwner) { }

    @Override
    public void run(final Graph input, final Writer writer) {
        final var lookup = new CalledNameLookup(input);
        final var pending = new ArrayDeque<Visit>();
        pending.push(new Visit(input.root(), null));
        while (!pending.isEmpty()) {
            final Visit visit = pending.pop();
            final Node node = visit.node();
            final Parameter defaultOwner = visit.defaultOwner();
            if (defaultOwner != null && node instanceof SyntaxError) continue;
            if (node instanceof NamedCall call && !input.hasCallLookupFacts(call)
                && (defaultOwner == null || DefaultNameContext.supportedCall(input, call, defaultOwner))) {
                final var result = lookup.find(call);
                writer.addProperty(call, Properties.CALL_LOOKUP_STATUS, result.status().name());
                writer.addProperty(call, Properties.CALL_CANDIDATE_COUNT, result.candidates().size());
                result.scope().ifPresent(scope -> writer.addEdge(call, scope, Relation.CALL_LOOKUP_SCOPE));
                for (final var occurrence : result.candidates()) writer.addEdge(call, occurrence, Relation.CALL_CANDIDATE);
            }
            // Inactive alternative branches are not committed source uses.
            final List<? extends Node> rejected = node instanceof AlternativeNode choice
                ? choice.alternatives() : List.of();
            for (final var role : new ArrayList<>(node.type().children()).reversed()) {
                final boolean defaultRole = Identifiers.DEFAULT_ARGUMENT.equals(role.tag());
                if (defaultRole && (!(node instanceof Parameter parameter)
                    || !DefaultNameContext.supported(input, parameter))) continue;
                for (final Node child : node.children(role.tag()).reversed()) {
                    if (rejected.stream().noneMatch(candidate -> candidate == child)) {
                        pending.push(new Visit(child, defaultRole ? (Parameter) node : defaultOwner));
                    }
                }
            }
        }
    }
}
