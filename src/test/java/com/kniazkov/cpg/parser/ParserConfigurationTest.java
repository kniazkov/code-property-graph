/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser;

import static com.kniazkov.cpg.analysis.AnalysisResult.CALLS;
import static com.kniazkov.cpg.analysis.AnalysisResult.CFG;
import static com.kniazkov.cpg.analysis.AnalysisResult.DFG;
import static com.kniazkov.cpg.analysis.AnalysisResult.HAS_TYPE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.analysis.AnalysisResult;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class ParserConfigurationTest {

    private static final Set<AnalysisResult> AVAILABLE = Set.of(CALLS, CFG, DFG, HAS_TYPE);

    @Test
    void defaultsRequireLanguageAndRequestAllAvailableResults() throws Exception {
        final var defaults = ParserConfiguration.builder(Language.CPP03).build();
        assertSame(Language.CPP03, defaults.language());
        assertEquals(Runtime.getRuntime().availableProcessors(), defaults.maxWorkers());
        assertSame(DiagnosticLevel.INFO, defaults.diagnosticLevel());
        assertSame(ParserConfiguration.AnalysisMode.FULL, defaults.analysisMode());
        assertEquals(AVAILABLE, defaults.analysisResults(AVAILABLE));
        assertEquals(Set.of(CALLS), defaults.analysisResults(Set.of(CALLS)));
        assertTrue(defaults.sourceProvider().read("missing.cpp").isEmpty());
        assertThrows(NullPointerException.class, () -> ParserConfiguration.builder(null));
        assertThrows(IllegalArgumentException.class, () ->
            ParserConfiguration.builder(Language.CPP03).maxWorkers(0));
        assertThrows(IllegalArgumentException.class, () ->
            ParserConfiguration.builder(Language.CPP03).maxWorkers(-3));
    }

    @Test
    void selectionAndSyntaxModeReplaceEachOther() {
        final var builder = ParserConfiguration.builder(Language.CPP03);
        final var selective = builder.syntaxOnly().analysis(CALLS, HAS_TYPE, CALLS).build();
        final var syntax = builder.analysis(CFG).syntaxOnly().build();
        final var full = builder.fullAnalysis().build();
        assertSame(ParserConfiguration.AnalysisMode.SELECTED, selective.analysisMode());
        assertEquals(Set.of(CALLS, HAS_TYPE), selective.analysisResults(AVAILABLE));
        assertSame(ParserConfiguration.AnalysisMode.SYNTAX_ONLY, syntax.analysisMode());
        assertTrue(syntax.analysisResults(AVAILABLE).isEmpty());
        assertEquals(AVAILABLE, full.analysisResults(AVAILABLE));
        assertThrows(IllegalArgumentException.class, () -> builder.analysis());
        assertThrows(IllegalArgumentException.class, () -> builder.analysis(Set.of()));
        final var error = assertThrows(IllegalArgumentException.class,
            () -> selective.analysisResults(Set.of(CALLS)));
        assertTrue(error.getMessage().contains("HAS_TYPE"));
    }

    @Test
    void immutableConfigurationsDoNotShareBuilderState() throws Exception {
        final var provider = SourceProvider.inMemory(Map.of("main.cpp", "int x;"));
        final var requested = EnumSet.of(CALLS, HAS_TYPE);
        final var builder = ParserConfiguration.builder(Language.CPP03)
            .sourceProvider(provider).maxWorkers(2).diagnosticLevel(DiagnosticLevel.WARNING)
            .analysis(requested);
        final var first = builder.build();
        requested.clear();
        final var second = builder.syntaxOnly().maxWorkers(1)
            .sourceProvider(SourceProvider.inMemory(Map.of())).diagnosticLevel(DiagnosticLevel.OFF).build();

        assertEquals(2, first.maxWorkers());
        assertSame(DiagnosticLevel.WARNING, first.diagnosticLevel());
        assertSame(provider, first.sourceProvider());
        assertEquals("int x;", first.sourceProvider().read("main.cpp").orElseThrow().text());
        assertEquals(1, second.maxWorkers());
        assertSame(DiagnosticLevel.OFF, second.diagnosticLevel());
        assertTrue(second.sourceProvider().read("main.cpp").isEmpty());
        assertThrows(UnsupportedOperationException.class, () -> first.analysisResults(AVAILABLE).clear());

        try (var workers = Executors.newFixedThreadPool(2)) {
            final var a = workers.submit(() -> first.analysisResults(AVAILABLE));
            final var b = workers.submit(() -> second.analysisResults(AVAILABLE));
            assertEquals(Set.of(CALLS, HAS_TYPE), a.get(5, TimeUnit.SECONDS));
            assertTrue(b.get(5, TimeUnit.SECONDS).isEmpty());
        }
    }
}
