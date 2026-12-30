/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.DefaultArgumentHistory;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.AlternativeNode;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Constructor;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.SyntaxError;
import com.kniazkov.cpg.tree.cpp.CppClass;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Project;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.util.List;
import java.util.ArrayDeque;

/** Publishes the independently requested result at proved direct unit and explicit block declaration points. */
public final class DefaultArgumentPass implements Pass {
    private final boolean reportErrors;

    public DefaultArgumentPass(final boolean reportErrors) {
        this.reportErrors = reportErrors;
    }

    @Override public void run(final Graph input, final Writer writer) {
        final List<? extends Node> units = input.root() instanceof Project project
            ? project.translationUnits() : List.of(input.root());
        for (final var node : units) {
            if (!(node instanceof TranslationUnit unit)) continue;
            final var history = DefaultArgumentHistory.prepare(input, unit);
            for (final var function : unit.functions()) {
                if (input.parent(function).orElse(null) != unit) continue;
                publish(input, writer, history, function);
                function.bodyOptional().ifPresent(body -> blocks(input, writer, body));
            }
        }
    }

    private void blocks(final Graph input, final Writer writer, final Block body) {
        final var pending = new ArrayDeque<Node>();
        pending.push(body);
        while (!pending.isEmpty()) {
            final var node = pending.pop();
            // No implicit/synthetic scope or uncommitted alternative can
            // introduce a direct-block availability result.
            if (node instanceof AlternativeNode || node instanceof SyntaxError
                || node instanceof CppClass || node instanceof Constructor || node instanceof Function) continue;
            if (node instanceof Block block) {
                if (!DefaultArgumentHistory.supportedBlock(input, block)) continue;
                final var history = DefaultArgumentHistory.prepare(input, block);
                for (final var statement : block.statements()) {
                    if (statement instanceof Function function && function.bodyOptional().isEmpty()
                        && input.parent(function).orElse(null) == block) publish(input, writer, history, function);
                }
            }
            for (final var role : node.type().children()) {
                if (!Identifiers.DEFAULT_ARGUMENT.equals(role.tag())) {
                    node.children(role.tag()).forEach(pending::push);
                }
            }
        }
    }

    private void publish(final Graph input, final Writer writer, final DefaultArgumentHistory.Index history,
                         final Function function) {
        // Prepared/imported facts, even contradictory ones, are not
        // an invitation to append a second or silently repaired result.
        if (input.hasDefaultArgumentFacts(function)) return;
        final var result = history.inspect(function);
        writer.addProperty(function, Properties.DEFAULT_ARGUMENT_STATUS, result.status().name());
        writer.addProperty(function, Properties.DEFAULT_ARGUMENT_COUNT, result.slots().size());
        for (final var slot : result.slots()) writer.addEdge(function, slot.parameter(), Relation.AVAILABLE_DEFAULT);
        if (reportErrors) {
            for (final var problem : result.problems()) report(input, writer, problem);
        }
    }

    private static void report(final Graph input, final Writer writer, final DefaultArgumentHistory.Problem problem) {
        final var parameter = problem.parameter();
        final boolean duplicate = problem.kind() == DefaultArgumentHistory.ProblemKind.DUPLICATE;
        final Node written = duplicate ? parameter.defaultArgument().orElseThrow() : parameter;
        DiagnosticCollector.publish(input, writer, parameter, new Diagnostic(written.fragment().orElse(null),
            Diagnostic.Phase.SEMANTIC, Diagnostic.Severity.ERROR, duplicate
                ? DiagnosticCodes.DUPLICATE_DEFAULT_ARGUMENT : DiagnosticCodes.MISSING_DEFAULT_ARGUMENT,
            List.of(Integer.toString(problem.position() + 1))));
    }
}
