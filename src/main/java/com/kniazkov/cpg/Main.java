/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg;

import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.visualization.DotWriter;
import com.kniazkov.cpg.visualization.Graphviz;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;

/** Command-line entry point for parsing a single source file. */
public final class Main {
    private Main() { }

    public static void main(final String[] args) {
        System.exit(run(args, System.err));
    }

    static int run(final String[] args, final PrintStream errors) {
        try {
            final CommandLine command = CommandLine.parse(args);
            final Graph graph;
            try (var parser = new Parser(command.language())) {
                graph = parser.parse(new StringSource(command.input().toString(), Files.readString(command.input())));
            }
            return export(command, graph, errors);
        } catch (IllegalArgumentException | IOException failure) {
            errors.println("cpg: " + failure.getMessage());
            return 2;
        }
    }

    static int export(final CommandLine command, final Graph graph, final PrintStream errors) {
        boolean failed = false;
        for (final Diagnostic report : DiagnosticCollector.collect(graph)) {
            final String location = report.fragment().map(range -> range.source().name() + ":"
                + range.begin().line() + ":" + range.begin().column() + ": ").orElse("");
            errors.println(location + report.severity() + " " + report.code()
                + (report.parameters().isEmpty() ? "" : " " + String.join(", ", report.parameters())));
            failed |= report.severity() == Diagnostic.Severity.ERROR;
        }
        boolean exportFailed = false;
        if (command.json() != null) {
            try {
                Files.writeString(command.json(), GraphSerializer.serialize(graph));
            } catch (IOException failure) {
                errors.println("cpg: " + failure.getMessage());
                exportFailed = true;
            }
        }
        if (command.svg() != null) {
            try {
                Graphviz.writeSvg(DotWriter.render(graph, command.relations()), command.svg());
            } catch (IOException failure) {
                errors.println("cpg: " + failure.getMessage());
                exportFailed = true;
            }
        }
        if (exportFailed) {
            return 2;
        }
        return failed ? 1 : 0;
    }
}
