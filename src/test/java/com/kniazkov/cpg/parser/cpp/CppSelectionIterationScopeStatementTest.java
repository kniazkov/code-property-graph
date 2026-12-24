/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "3.3.2/4", title = "Names Declared in Selection and Iteration Statements", missing = {
    "Type-dependent ambiguous named-type declaration conditions (task #369)"
})
class CppSelectionIterationScopeStatementTest {
    @Test
    void ifConditionAndBothBranches() throws Exception {
        final var evidence = new CppConditionScopeTest();
        evidence.exactFixtureRetainsDeclarationConditionAndBothReturnBindings();
        evidence.headerNamesStayInBothBranchesAndAllForClausesButNotAfter();
        evidence.conditionNameControlsExistingTypeValueAlternativeInBranch();
    }

    @Test
    void controlledRedeclarationsAndCorpusExamples() throws Exception {
        final var evidence = new CppConditionScopeTest();
        evidence.controlledOutermostRedeclarationAndRepeatedForConditionAreErrors();
        evidence.unbracedControlledDeclarationDoesNotLeakAndLegacyForConditionIsDistinct();
        evidence.exactCorpusLoopAndConditionNamesAndControlledConflict();
    }

    @Test
    void malformedConditionAndExclusiveSyntaxRoles() throws Exception {
        new CppConditionScopeTest().malformedConditionShapeDoesNotCreateAnUninitializedOrMultipleDeclaration();
    }
    @Test
    void whileDeclarationAndExpressionConditions() throws Exception {
        final var evidence = new CppWhileScopeTest();
        evidence.exactFixtureHasDeclarationConditionAndBodyReferenceWithoutInventedFlow();
        evidence.nestedShadowUnbracedBodyAndOuterNameRestorationAreDistinct();
        evidence.directControlledRedeclarationReportsConflictAndDoesNotChooseAnInvalidShadow();
        evidence.malformedConditionRecoveryAndExclusiveBuilderRoles();
        evidence.generatedDeclarationConditionPreservesTokenOrderAndProvenance();
    }
    @Test
    void switchDeclarationAndExpressionConditionsWithTransparentLabels() throws Exception {
        final var evidence = new CppSwitchScopeTest();
        evidence.exactFixtureHasWrittenConditionLabelsAndBodyReference();
        evidence.transparentLabelsDoNotHideOuterNameAcrossCasesAndNestedBlocksCanShadow();
        evidence.labeledDirectRedeclarationsAreErrorsEvenWithoutBraces();
        evidence.caseConstantContextDoesNotCreateRuntimeCallsButBodyBindingsRemain();
        evidence.malformedConditionsOrLabelsRecoverWithExactLocationsAndDepthDoesNotLeak();
    }
}
