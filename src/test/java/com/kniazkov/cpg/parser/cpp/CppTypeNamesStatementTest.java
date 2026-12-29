/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "8.1/1", title = "Type Names", missing = {
    "Remaining contextual named forms, function qualifiers, and pointer-to-member abstract declarators (tasks #607, #375, #412)"
})
class CppTypeNamesStatementTest {
    @Test
    void t1ExplicitCastRetainsItsTypeIdAndOriginalOperand() throws Exception {
        final var evidence = new CppExplicitTypeIdTest();
        evidence.fundamentalTargetAndActualCorpusAreSyntacticNotInferredConversions();
        evidence.exactFixtureRetainsActualNamedTargetAndSeparateOperand();
        evidence.aliasCvAndAbstractModifiersReuseCanonicalTypes();
    }

    @Test
    void t2SizeofPointerTypeIdDoesNotExecuteAnOperand() throws Exception {
        new CppSizeofTest().exactFixtureDistinguishesTypeAndUnevaluatedExpressionWithTargetDependentValues();
    }
    @Test
    void explicitNewTypeIdAndInitializerPreserveSyntaxOnly() throws Exception {
        final var evidence = new CppNewTypeIdTest();
        evidence.explicitNewTargetsPreserveTypeIdAndInitializerShapeAcrossProducts();
        evidence.potentialPlacementKeepsIndependentSyntaxOrProvedCategoryWithoutRuntimeFacts();
        evidence.unmodeledInitializationDoesNotPublishAllocationOrCallFlow();
        evidence.unknownMacroAndIncludedTypeIdKeepRealNameAndPhysicalRanges();
        evidence.damagedExplicitFormsAndUnsupportedBareNewRecoverFollowingStatements();
    }

    @Test
    void contextualNewSelectsActualCategoryAndPreservesDifferingEndpoints() throws Exception {
        final var evidence = new CppContextualNewTest();
        evidence.typeOnlyAndLongerPlacementKeepActualPrefixAndPreciseDiagnostic();
        evidence.unknownKeepsActualIndependentCandidateRangesAndNoSemanticFacts();
        evidence.valuePlacementRetainsGroupMetadataAcrossMacroAndInclude();
        evidence.malformedThirdKeepsBoundedRecoveryAndNextSyntax();
        evidence.discardedMacroArgumentsNeverCommitTrialOrdinalsOrPlacementSemantics();
    }

    @Test
    void contextualTypeidPreservesActualTypeIdOrExpressionWithoutRttiClaims() throws Exception {
        final var evidence = new CppContextualTypeidTest();
        evidence.exactFixturePreservesTypeIdsExpressionsShadowingAndOuterPostfix();
        evidence.unknownAndProvedInvalidTypeNeverRetryAnExpression();
        evidence.nestedAndControlledLookupsAndUnmodeledExpressionCallsStayHonest();
        evidence.macroIncludedAndRangelessOperandsKeepRealOrigins();
        evidence.malformedFormsAndRawDiscardedArgumentsPreserveRecoveryBoundaries();
    }

    @Test
    void namedSizeofTypeIdUsesContextWithoutInventingAnOperand() throws Exception {
        final var evidence = new CppContextualSizeofTest();
        evidence.exactParentFixtureRetainsDefiniteNamedTypeAndCastOperand();
        evidence.sameSpanAlternativesAreIndependentAndOnlyActualCategoryBinds();
        evidence.unknownAndProvedInvalidTypeNeverInventValueFallbackOrExecution();
    }
    @Test
    void recursiveFunctionSuffixSyntaxRemainsIndependentOfCanonicalTypes() throws Exception {
        new CppRecursiveFunctionDeclaratorTest().namedAndAbstractClausesHaveExactRangesAndKeepOrdinaryParameterProjection();
    }
}
