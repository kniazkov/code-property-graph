/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.DefaultArgumentHistory;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Project;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.util.List;

/** Publishes the independently requested result at direct translation-unit declaration points. */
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
                // Prepared/imported facts, even contradictory ones, are not
                // an invitation to append a second or silently repaired result.
                if (input.parent(function).orElse(null) != unit || input.hasDefaultArgumentFacts(function)) continue;
                final var result = history.inspect(function);
                writer.addProperty(function, Properties.DEFAULT_ARGUMENT_STATUS, result.status().name());
                writer.addProperty(function, Properties.DEFAULT_ARGUMENT_COUNT, result.slots().size());
                for (final var slot : result.slots()) writer.addEdge(function, slot.parameter(), Relation.AVAILABLE_DEFAULT);
                if (reportErrors) {
                    for (final var problem : result.problems()) report(input, writer, problem);
                }
            }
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
