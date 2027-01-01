/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.cpp.CppToken;
import com.kniazkov.cpg.tree.AlternativeNode;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Scope;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.SyntaxError;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Final declaration publication after ordinary declarations have been committed. */
final class IntroducedClassDeclarationPass implements Pass {
    private final boolean diagnose;
    private final boolean headers;

    IntroducedClassDeclarationPass(final boolean diagnose) {
        this(diagnose, false);
    }

    IntroducedClassDeclarationPass(final boolean diagnose, final boolean headers) {
        this.diagnose = diagnose;
        this.headers = headers;
    }

    @Override
    public void run(final Graph graph, final Writer writer) {
        // A prepared imported graph is read by B2, never repaired by B3.
        if (ClassOccurrenceReplay.hasClaims(graph)) return;
        final var replay = ClassOccurrenceReplay.produce(graph, writer, headers);
        if (!diagnose) return;
        // Class-group diagnostics alone were deferred. An explicit-only
        // group uses the old rule and exact written-name span unchanged.
        final Map<Scope, Map<String, List<CppClass>>> groups = new IdentityHashMap<>();
        final Set<Node> damaged = Collections.newSetFromMap(new IdentityHashMap<>());
        final var pending = new ArrayDeque<Node>();
        pending.push(graph.root());
        while (!pending.isEmpty()) {
            final Node node = pending.pop();
            if (node instanceof SyntaxError) {
                Node ancestor = node;
                while (ancestor != null && damaged.add(ancestor)) ancestor = graph.parent(ancestor).orElse(null);
            } else if (node instanceof CppClass clazz) {
                for (final Node owner : graph.incoming(clazz, Relation.DECLARES)) {
                    if (owner instanceof Scope scope) groups.computeIfAbsent(scope, unused -> new HashMap<>())
                        .computeIfAbsent(clazz.name(), unused -> new ArrayList<>()).add(clazz);
                }
            }
            final List<? extends Node> alternatives = node instanceof AlternativeNode choice ? choice.alternatives() : List.of();
            for (final var role : new ArrayList<>(node.type().children()).reversed()) {
                for (final Node child : node.children(role.tag()).reversed()) {
                    if (alternatives.stream().noneMatch(candidate -> candidate == child)) pending.push(child);
                }
            }
        }
        final Map<StringSource, List<CppToken>> tokens = new IdentityHashMap<>();
        groups.forEach((scope, names) -> names.forEach((name, group) -> {
            final ClassOccurrence introduced = replay.introduced(scope, name);
            if (introduced == null) DeclarationPass.diagnoseClassGroup(graph, writer, group, damaged, tokens);
            else diagnoseMixed(graph, writer, replay, introduced, group, damaged, tokens);
        }));
    }

    private static void diagnoseMixed(final Graph graph, final Writer writer, final ClassOccurrenceReplay replay,
                                       final ClassOccurrence first, final List<CppClass> group, final Set<Node> damaged,
                                       final Map<StringSource, List<CppToken>> tokens) {
        final var ordered = ClassNameIndex.ordered(graph, group);
        if (ordered.isEmpty()) return;
        boolean definition = false;
        for (final CppClass clazz : ordered) {
            if (damaged.contains(clazz) || !ClassNameIndex.strictMixedOrder(graph, first.owner(), first.name(), clazz, clazz)) return;
            final var actual = replay.visible(first.owner(), first.name(), clazz, null);
            if (actual == null || !actual.equals(List.of(first.syntax()))) return;
            final String code;
            if (("union".equals(first.key())) != (clazz.key() == CppClass.Key.UNION)) {
                code = DiagnosticCodes.CONFLICTING_CLASS_KEY;
            } else if (clazz.isDefinition() && definition) {
                code = DiagnosticCodes.DUPLICATE_CLASS_DEFINITION;
            } else {
                definition |= clazz.isDefinition();
                continue;
            }
            DiagnosticCollector.publish(graph, writer, clazz, new Diagnostic(DeclarationPass.classNameFragment(clazz, tokens),
                Diagnostic.Phase.SEMANTIC, Diagnostic.Severity.ERROR, code, List.of(clazz.name())));
            // A conflicting prefix is not proof of another later conflict.
            return;
        }
    }
}
