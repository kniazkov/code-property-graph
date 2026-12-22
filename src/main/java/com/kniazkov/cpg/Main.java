/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg;

import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.PresumedLocations;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.parser.SourceProvider;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.visualization.DotWriter;
import com.kniazkov.cpg.visualization.Graphviz;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.AccessDeniedException;
import java.nio.file.FileSystemException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Optional;

/** Command-line entry point for parsing a single source file. */
public final class Main {
    private Main() { }

    public static void main(final String[] args) {
        System.exit(run(args, System.err));
    }

    static int run(final String[] args, final PrintStream errors) {
        return run(args, errors, Main::readSource);
    }

    private static Optional<StringSource> readSource(final String name) throws IOException {
        final Path path = Path.of(name);
        try {
            final var attributes = Files.readAttributes(path, BasicFileAttributes.class);
            if (attributes.isDirectory()) {
                return Optional.empty();
            }
            final String content = Files.readString(path);
            // The provider decides identity only for a successfully read resource.
            return Optional.of(new StringSource(name, content, sourceIdentity(path, attributes.fileKey())));
        } catch (final NoSuchFileException absent) {
            return Optional.empty();
        } catch (final AccessDeniedException denied) {
            throw denied;
        } catch (final FileSystemException failure) {
            // Not-a-directory may arrive as a generic FileSystemException. Treat it
            // as a miss only if an actual non-directory ancestor can be verified.
            for (Path parent = path.getParent(); parent != null; parent = parent.getParent()) {
                try {
                    if (!Files.readAttributes(parent, BasicFileAttributes.class).isDirectory()) {
                        return Optional.empty();
                    }
                } catch (final AccessDeniedException denied) {
                    throw failure;
                } catch (final FileSystemException unresolved) {
                    continue;
                }
                break;
            }
            throw failure;
        }
    }

    static String sourceIdentity(final Path path, final Object fileKey) throws IOException {
        return fileKey == null ? "path:" + path.toRealPath() : "file:" + fileKey;
    }

    static int run(final String[] args, final PrintStream errors, final SourceProvider sources) {
        try {
            final CommandLine command = CommandLine.parse(args);
            final Graph graph;
            var configuration = ParserConfiguration.builder(command.language()).sourceProvider(sources)
                .translationUnit(command.translationUnit()).build();
            try (var parser = new Parser(configuration)) {
                graph = parser.parsePath(command.input().toString());
            }
            return export(command, graph, errors);
        } catch (IllegalArgumentException | IOException failure) {
            errors.println("cpg: " + failure.getMessage());
            return 2;
        }
    }

    private static String coordinate(final String name, final com.kniazkov.cpg.tree.Position position) {
        final var printable = new StringBuilder();
        // A presumed name may contain decoded controls, but still occupies one diagnostic line.
        name.codePoints().forEach(code -> {
            if (Character.isISOControl(code)) {
                printable.append(String.format("\\u%04x", code));
            } else {
                printable.appendCodePoint(code);
            }
        });
        return printable + ":" + position.line() + ":" + position.column();
    }

    static int export(final CommandLine command, final Graph graph, final PrintStream errors) {
        boolean failed = false;
        for (final Diagnostic report : DiagnosticCollector.collect(graph)) {
            final String location = report.fragment().map(range -> {
                final var presumed = PresumedLocations.location(graph, report, range.begin());
                final String physicalText = coordinate(range.source().name(), range.begin());
                if (presumed.sourceName().equals(range.source().name()) && presumed.position().equals(range.begin())) {
                    return physicalText + ": ";
                }
                return coordinate(presumed.sourceName(), presumed.position()) + " (physical " + physicalText + "): ";
            }).orElse("");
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
                Graphviz.writeSvg(DotWriter.render(graph, command.view()), command.svg());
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
