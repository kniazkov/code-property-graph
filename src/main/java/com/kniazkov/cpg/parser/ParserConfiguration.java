/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser;

import com.kniazkov.cpg.analysis.AnalysisResult;
import java.time.Clock;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Immutable settings for a parser instance. A configured source provider is shared across
 * calls and must honor the thread-safety contract of {@link SourceProvider}.
 */
public final class ParserConfiguration {

    private static final SourceProvider NO_EXTERNAL_SOURCES = SourceProvider.inMemory(Map.of());

    private final Language language;
    private final TranslationUnitOptions translationUnit;
    private final SourceProvider sourceProvider;
    private final Clock translationClock;
    private final int maxWorkers;
    private final DiagnosticLevel diagnosticLevel;
    private final AnalysisMode analysisMode;
    private final Set<AnalysisResult> selected;

    private ParserConfiguration(final Builder builder) {
        this.language = builder.language;
        this.translationUnit = builder.translationUnit;
        this.sourceProvider = builder.sourceProvider;
        this.translationClock = builder.translationClock;
        this.maxWorkers = builder.maxWorkers;
        this.diagnosticLevel = builder.diagnosticLevel;
        this.analysisMode = builder.analysisMode;
        this.selected = builder.selected;
    }

    /** Starts with the default settings for the required language and revision. */
    public static Builder builder(final Language language) {
        return new Builder(language);
    }

    /** Returns the language fixed when the builder was created. */
    public Language language() {
        return language;
    }

    /** Returns the default immutable settings for a translation unit. */
    public TranslationUnitOptions translationUnit() {
        return translationUnit;
    }

    /** Returns the provider for resolving source paths. */
    public SourceProvider sourceProvider() {
        return sourceProvider;
    }

    /** Returns the clock used once per unit when no fixed translation instant is supplied. */
    public Clock translationClock() {
        return translationClock;
    }

    /** Returns the worker limit shared by calls on the same parser instance. */
    public int maxWorkers() {
        return maxWorkers;
    }

    /** Returns the diagnostic reporting threshold. */
    public DiagnosticLevel diagnosticLevel() {
        return diagnosticLevel;
    }

    /** Returns the selected analysis mode. */
    public AnalysisMode analysisMode() {
        return analysisMode;
    }

    /**
     * Resolves the requested categories against the results available for this language.
     *
     * @param available result categories the parser can produce
     * @return an immutable set of requests for planning, in declaration order
     * @throws IllegalArgumentException if an explicitly requested category is not available
     */
    public Set<AnalysisResult> analysisResults(final Set<AnalysisResult> available) {
        final Set<AnalysisResult> supported = freeze(available);
        // Resolve FULL against the actual catalog, not every category known to the API.
        // An empty SYNTAX_ONLY selection must stay empty even as new passes are added.
        return switch (analysisMode) {
            case FULL -> supported;
            case SYNTAX_ONLY -> Collections.emptySet();
            case SELECTED -> {
                if (!supported.containsAll(selected)) {
                    final Set<AnalysisResult> unsupported = EnumSet.copyOf(selected);
                    unsupported.removeAll(supported);
                    throw new IllegalArgumentException("Unavailable analysis results for " + language
                        + ": " + unsupported);
                }
                yield selected;
            }
        };
    }

    private static Set<AnalysisResult> freeze(final Set<AnalysisResult> results) {
        final EnumSet<AnalysisResult> copy = EnumSet.noneOf(AnalysisResult.class);
        copy.addAll(results);
        return copy.isEmpty() ? Collections.emptySet() : Collections.unmodifiableSet(copy);
    }

    /** Selects how the parser chooses its analysis requests. */
    public enum AnalysisMode {
        FULL, SELECTED, SYNTAX_ONLY
    }

    /**
     * Mutable builder. Each build preserves the settings at that moment.
     * The last call to an analysis mode setter wins.
     */
    public static final class Builder {

        private final Language language;
        private TranslationUnitOptions translationUnit = TranslationUnitOptions.DEFAULT;
        private SourceProvider sourceProvider = NO_EXTERNAL_SOURCES;
        private Clock translationClock = Clock.systemUTC();
        private int maxWorkers = Runtime.getRuntime().availableProcessors();
        private DiagnosticLevel diagnosticLevel = DiagnosticLevel.INFO;
        private AnalysisMode analysisMode = AnalysisMode.FULL;
        private Set<AnalysisResult> selected = Collections.emptySet();

        private Builder(final Language language) {
            this.language = Objects.requireNonNull(language, "language");
        }

        /** Sets default options for calls without a per-unit override. */
        public Builder translationUnit(final TranslationUnitOptions options) {
            this.translationUnit = Objects.requireNonNull(options, "translationUnit");
            return this;
        }

        /** Sets the shared provider. By default no external source paths are available. */
        public Builder sourceProvider(final SourceProvider provider) {
            this.sourceProvider = Objects.requireNonNull(provider, "sourceProvider");
            return this;
        }

        /** Overrides the default UTC clock; a clock shared across calls must be thread-safe. */
        public Builder translationClock(final Clock clock) {
            this.translationClock = Objects.requireNonNull(clock, "clock");
            return this;
        }

        /** Sets a positive worker limit. The default is the available processor count. */
        public Builder maxWorkers(final int limit) {
            if (limit <= 0) {
                throw new IllegalArgumentException("Worker limit must be positive");
            }
            this.maxWorkers = limit;
            return this;
        }

        /** Sets the reporting threshold. The default includes all diagnostic levels. */
        public Builder diagnosticLevel(final DiagnosticLevel level) {
            this.diagnosticLevel = Objects.requireNonNull(level, "diagnosticLevel");
            return this;
        }

        /** Requests a nonempty selection; use {@link #syntaxOnly()} for no analysis. */
        public Builder analysis(final AnalysisResult... results) {
            final EnumSet<AnalysisResult> request = EnumSet.noneOf(AnalysisResult.class);
            request.addAll(Arrays.asList(results));
            return analysis(request);
        }

        /** Takes a snapshot of a nonempty selection. */
        public Builder analysis(final Set<AnalysisResult> results) {
            final Set<AnalysisResult> request = freeze(results);
            if (request.isEmpty()) {
                throw new IllegalArgumentException("No analysis results requested; use syntaxOnly()");
            }
            this.selected = request;
            this.analysisMode = AnalysisMode.SELECTED;
            return this;
        }

        /** Requests every result available for this language. */
        public Builder fullAnalysis() {
            this.selected = Collections.emptySet();
            this.analysisMode = AnalysisMode.FULL;
            return this;
        }

        /** Disables semantic passes without changing source or diagnostic settings. */
        public Builder syntaxOnly() {
            this.selected = Collections.emptySet();
            this.analysisMode = AnalysisMode.SYNTAX_ONLY;
            return this;
        }

        /** Returns an immutable configuration. */
        public ParserConfiguration build() {
            return new ParserConfiguration(this);
        }
    }
}
