/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.cpp.MacroOrigin.MacroDefinition;
import com.kniazkov.cpg.tree.cpp.MacroOrigin.MacroExpansion;
import com.kniazkov.cpg.tree.cpp.MacroOrigin.MacroToken;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;

/** Publishes preprocessing provenance against the committed syntax, without changing that syntax. */
public final class MacroProvenance {
    private MacroProvenance() {
    }

    /** Adds the recorded definitions, rescan hierarchy and token origins for one translation unit. */
    public static void attach(final Graph.Builder builder, final Node unit, final CppPreprocessor.Result input) {
        final var definitions = new IdentityHashMap<CppPreprocessor.MacroDefinition, MacroDefinition>();
        final var written = new IdentityHashMap<CppPreprocessor.MacroToken, MacroToken>();
        for (final var definition : input.definitions()) {
            final var node = new MacroDefinition(definition.range(), definition.name(),
                definition.functionLike() ? "functionLike" : "objectLike");
            definitions.put(definition, node);
            builder.addEdge(unit, node, Relation.HAS_MACRO_DEFINITION);
            builder.addEdge(node, new MacroToken(definition.nameRange(), definition.name(), 0), Relation.HAS_MACRO_NAME);
            for (int index = 0; index < definition.parameters().size(); index++) {
                final var parameter = definition.parameters().get(index);
                builder.addEdge(node, new MacroToken(parameter.range(), parameter.spelling(), index),
                    Relation.HAS_MACRO_PARAMETER);
            }
            for (int index = 0; index < definition.tokens().size(); index++) {
                final var token = definition.tokens().get(index);
                final var vertex = new MacroToken(token.range(), token.spelling(), index);
                written.put(token, vertex);
                builder.addEdge(node, vertex, Relation.HAS_MACRO_TOKEN);
            }
        }
        final var roots = new ArrayList<MacroExpansion>();
        for (final var expansion : input.expansions()) {
            final var rescan = new ArrayList<MacroExpansion>();
            for (final var trace : expansion.traces()) {
                final var node = new MacroExpansion(trace.invocation(), trace.definition().name());
                rescan.add(node);
                // Resolve against the exact definition captured during scanning, not the table at EOF.
                builder.addEdge(node, definitions.get(trace.definition()), Relation.HAS_MACRO_DEFINITION);
                if (trace.parent() < 0) {
                    roots.add(node);
                    builder.addEdge(unit, node, Relation.HAS_MACRO_EXPANSION);
                } else {
                    builder.addEdge(rescan.get(trace.parent()), node, Relation.NESTED_MACRO_EXPANSION);
                }
            }
            for (int index = 0; index < expansion.emissions().size(); index++) {
                final var emission = expansion.emissions().get(index);
                final var token = new MacroToken(expansion.invocation(), emission.written().spelling(), index);
                builder.addEdge(rescan.getFirst(), token, Relation.HAS_MACRO_TOKEN);
                if (emission.trace() != 0) {
                    builder.addEdge(rescan.get(emission.trace()), token, Relation.HAS_MACRO_TOKEN);
                }
                builder.addEdge(token, written.get(emission.written()), Relation.MACRO_TOKEN_ORIGIN);
            }
        }
        if (!roots.isEmpty()) {
            linkSyntax(builder, unit, input.expansions(), roots);
        }
    }

    private static void linkSyntax(final Graph.Builder builder, final Node unit,
                                   final List<CppPreprocessor.Expansion> expansions,
                                   final List<MacroExpansion> roots) {
        final var pending = new ArrayDeque<Node>();
        final var seen = Collections.newSetFromMap(new IdentityHashMap<Node, Boolean>());
        pending.push(unit);
        while (!pending.isEmpty()) {
            final Node node = pending.pop();
            if (!seen.add(node)) {
                continue;
            }
            if (node != unit) {
                node.fragment().ifPresent(range -> {
                    // Composite syntax includes operator tokens; containment retains their expansion too.
                    for (int index = firstAt(expansions, range.begin().offset()); index < expansions.size(); index++) {
                        final var expansion = expansions.get(index);
                        if (expansion.invocation().begin().offset() >= range.end().offset()) {
                            break;
                        }
                        if (!expansion.tokens().isEmpty() && expansion.invocation().source() == range.source()
                            && expansion.invocation().end().offset() <= range.end().offset()) {
                            builder.addEdge(node, roots.get(index), Relation.HAS_MACRO_EXPANSION);
                        }
                    }
                });
            }
            node.type().children().forEach(role -> pending.addAll(node.children(role.tag())));
        }
    }

    private static int firstAt(final List<CppPreprocessor.Expansion> expansions, final int offset) {
        int low = 0;
        int high = expansions.size();
        while (low < high) {
            final int mid = low + (high - low) / 2;
            if (expansions.get(mid).invocation().begin().offset() < offset) {
                low = mid + 1;
            } else {
                high = mid;
            }
        }
        return low;
    }
}
