/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "8.1/1", title = "Type Names", missing = {
    "Context-dependent dual-group named new type-id versus placement syntax (task #601), typeid (task #598), and function abstract declarators (tasks #372, #375)"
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
        evidence.potentialPlacementRemainsOpaqueWithoutTypeOrRuntimeFacts();
        evidence.unmodeledInitializationDoesNotPublishAllocationOrCallFlow();
        evidence.unknownMacroAndIncludedTypeIdKeepRealNameAndPhysicalRanges();
        evidence.damagedExplicitFormsAndUnsupportedBareNewRecoverFollowingStatements();
    }

    @Test
    void namedSizeofTypeIdUsesContextWithoutInventingAnOperand() throws Exception {
        final var evidence = new CppContextualSizeofTest();
        evidence.exactParentFixtureRetainsDefiniteNamedTypeAndCastOperand();
        evidence.sameSpanAlternativesAreIndependentAndOnlyActualCategoryBinds();
        evidence.unknownAndProvedInvalidTypeNeverInventValueFallbackOrExecution();
    }
}
