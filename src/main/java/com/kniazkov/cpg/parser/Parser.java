/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser;

import com.kniazkov.cpg.analysis.AnalysisPipeline;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.parser.cpp.CppParser;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.StringSource;
import java.io.IOException;
import java.util.Objects;
import java.util.concurrent.ExecutionException;

/**
 * Parses and analyzes source using one immutable configuration and a shared worker budget.
 * Calls may run concurrently; an externally supplied source provider must be thread-safe.
 */
public final class Parser implements AutoCloseable {

    private final ParserExecution execution;
    private final AnalysisPipeline analysis;

    /** Creates a parser with default settings for the given language and revision. */
    public Parser(final Language language) {
        this(ParserConfiguration.builder(language).build());
    }

    /** Creates a parser with the given settings. */
    public Parser(final ParserConfiguration configuration) {
        this(configuration, AnalysisPipeline.forLanguage(configuration.language()));
    }

    Parser(final ParserConfiguration configuration, final AnalysisPipeline analysis) {
        this.analysis = Objects.requireNonNull(analysis, "analysis");
        this.execution = new ParserExecution(configuration);
    }

    /** Parses unnamed in-memory source text. */
    public Graph parse(final String text) {
        return parse(SourceInputs.fromText(text));
    }

    /** Parses the given immutable source snapshot, preserving its name and physical ranges. */
    public Graph parse(final StringSource source) {
        Objects.requireNonNull(source, "source");
        return execution.run(context -> parse(context, source));
    }

    /**
     * Resolves a path with the configured source provider and parses the returned source.
     * The path uses that provider's syntax, not necessarily a filesystem path.
     *
     * @throws IOException if the source is missing or cannot be read
     */
    public Graph parsePath(final String path) throws IOException {
        return execution.run(context -> {
            final StringSource source = SourceInputs.fromPath(path, context.configuration().sourceProvider())
                .orElseThrow(() -> new IOException("Source not found: " + path));
            return parse(context, source);
        });
    }

    private Graph parse(final ParseContext context, final StringSource source) {
        try {
            // Syntax and passes share the same worker budget. Only the caller waits for both.
            final Node root = context.workers().submit(() -> switch (context.configuration().language()) {
                case CPP03 -> CppParser.parse(context.tokens(source));
            }).get();
            final Graph syntax = Graph.builder().setRoot(root).create();
            return analysis.run(syntax, context.configuration(), context.workers());
        } catch (final ExecutionException exception) {
            final Throwable cause = exception.getCause();
            if (cause instanceof RuntimeException failure) {
                throw failure;
            }
            if (cause instanceof Error failure) {
                throw failure;
            }
            throw new IllegalStateException("Syntax worker failed", cause);
        } catch (final InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Parsing interrupted", exception);
        }
    }

    /** Stops admitting work, drains accepted parse calls, and releases the worker pool. */
    @Override
    public void close() {
        execution.close();
    }
}
