/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "8.2/2", title = "Function-Style Cast versus Type-Id", missing = {
    "Remaining function-style casts and contextual type-id ambiguity beyond a bare parenthesized identifier and redundant grouping (task #464)"
})
class CppFunctionStyleCastTypeIdStatementTest {
    @Test
    void t1ExplicitSizeofTypeIdAndNoExpressionFallback() throws Exception {
        new CppSizeofTest().exactFixtureDistinguishesTypeAndUnevaluatedExpressionWithTargetDependentValues();
        new CppExplicitTypeIdTest().shadowedMissingAndConflictingTypeEvidenceNeverFallsBackToValue();
    }
    @Test
    void actualCorpusRetainsPointerTypeInsideSizeof() throws Exception {
        final var configuration = com.kniazkov.cpg.parser.ParserConfiguration.builder(com.kniazkov.cpg.parser.Language.CPP03)
            .sourceProvider(com.kniazkov.cpg.parser.SourceProvider.inMemory(java.util.Map.of("headers/cassert", "void assert(int);\n")))
            .translationUnit(new com.kniazkov.cpg.parser.TranslationUnitOptions(java.nio.file.Path.of(""),
                java.util.List.of(java.nio.file.Path.of("headers")), java.util.List.of())).build();
        try (var parser = new com.kniazkov.cpg.parser.Parser(configuration)) {
            final String source = java.nio.file.Files.readString(java.nio.file.Path.of("specifications/cpp/03/tests/8.2-2/t_8_2_2_001.cpp"));
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new com.kniazkov.cpg.tree.StringSource("corpus.cpp", source)));
            final var size = graph.treeNodes().stream().filter(com.kniazkov.cpg.tree.cpp.Sizeof.class::isInstance)
                .map(com.kniazkov.cpg.tree.cpp.Sizeof.class::cast).findFirst().orElseThrow();
            org.junit.jupiter.api.Assertions.assertTrue(size.expression().isEmpty());
            org.junit.jupiter.api.Assertions.assertEquals("int*", CppMacroArgumentCountStatementTest.text(source, size.typeId().orElseThrow()));
            org.junit.jupiter.api.Assertions.assertEquals(com.kniazkov.cpg.tree.ComputedType.Kind.POINTER,
                CppCvQualifierTest.type(graph, size.typeId().orElseThrow()).kind());
            org.junit.jupiter.api.Assertions.assertTrue(com.kniazkov.cpg.analysis.DiagnosticCollector.collect(graph).isEmpty());
        }
    }
    @Test
    void t3DifferentSizeofEndpointsKeepContextAndConsumedSyntax() throws Exception {
        final var evidence = new CppContextualSizeofTest();
        evidence.divergentUnknownAndSyntaxOnlyKeepBothExactIndependentParses();
        evidence.divergentProvedCategoriesPreserveNestedSuffixAndFollowingExpressions();
        evidence.divergentMacroAndHeaderKeepActualFirstSuffixLocation();
    }
    @Test
    void t2NamedTypeIdSelectionRespectsVisibleCategory() throws Exception {
        final var evidence = new CppContextualSizeofTest();
        evidence.sameSpanAlternativesAreIndependentAndOnlyActualCategoryBinds();
        evidence.unknownAndProvedInvalidTypeNeverInventValueFallbackOrExecution();
        evidence.differingPostfixExtentIsNotTruncatedAndRawRecoveryHasNoInventedOrdinal();
    }
    @Test
    void commonRecursiveCallableHeader() throws Exception {
        new CppCommonFunctionDeclaratorTest().contextualAlternativesDoNotBindAnUnprovedLocalFunctionOrLeakParameter();
    }
}
