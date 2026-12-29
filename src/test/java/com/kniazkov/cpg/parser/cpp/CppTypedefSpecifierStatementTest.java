/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "7.1.3/1", title = "The typedef Specifier", missing = {
    "Function alias redeclaration/definition identity (#379, #380), qualified function typedef and member-pointer contexts (#414, #412), reference binding (#448), and mixed function/alias lists (#551)",
    "Typedef-name syntax in other named-type contexts and remaining class/enum/elaborated type-specifiers (tasks #368, #370, #389, #422, #547)"
})
class CppTypedefSpecifierStatementTest {
    @Test
    void twoNamesAndTypedefFunctionDefinitionRejection() throws Exception {
        final var evidence = new CppTypedefAliasTest();
        evidence.exactFixtureTwoAliasesAndBareNamesShareCanonicalTypes();
        evidence.exactCorpusAndInvalidTypedefDefinitionRecoverWithNoInventedType();
        evidence.chainNestedScopeAndAmbiguousIncompatibleOrUnknownNamesDoNotGuess();
    }
    @Test
    void commonRecursiveCallableHeader() throws Exception {
        new CppCommonFunctionDeclaratorTest().actualNameAdjacentModifierDistinguishesCallableObjectAndAlias();
    }
    @Test
    void unqualifiedFixedFunctionTypedefsAndWrappedUsesHaveCanonicalType() throws Exception {
        final var evidence = new CppFunctionTypedefTypeTest();
        evidence.exactFixtureSharesCanonicalFunctionTypeAcrossChainAndEquivalentAlias();
        evidence.parametersAdjustBareAliasesAndKeepReferenceAndPointerWrappersDistinct();
        evidence.orderedRepeatedParameterSlotsAndRecursiveResultsAreCanonical();
        evidence.bareNonTypedefClassifiesOnlyWithProvedAliasWhileOtherRestrictionsRemainProved();
    }
    @Test
    void provedFunctionAliasDeclaresCallableWithoutInventedParameterSyntax() throws Exception {
        final var evidence = new CppFunctionAliasDeclarationTest();
        evidence.exactIssueKeepsAliasFunctionAndStructRecovery();
        evidence.classMembersAndLocalPrototypeKeepSingleActualNameAndNoCopiedParameters();
        evidence.lexicalProofRejectsShadowedUnprovedAndMixedDeclarations();
    }
}
