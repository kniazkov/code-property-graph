/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "7.1.3/7", title = "Typedef of a Reference Type")
class CppTypedefOfReferenceTypeStatementTest {
    @Test
    void plainReferenceAliasBindsAndSharesReferenceIdentity() throws Exception {
        final var evidence = new CppTypedefAliasTest();
        evidence.referencePointerAndArrayAliasesHaveExactCanonicalCv();
        evidence.exactCorpusAndInvalidTypedefDefinitionRecoverWithNoInventedType();
        evidence.referenceAndArrayAliasTypesDoNotBecomeIndependentScalarStorage();
    }
    @Test
    void repeatedTypedefsUseCanonicalQualifiedCompoundIdentity() throws Exception {
        new CppRepeatedTypedefTest().cvPointerArrayAndPlainReferenceAliasesCompareByExactCanonicalType();
    }
    @Test
    void historicalReferenceAliasCvUsesReferentUnionAndDirectInvalidOperatorsStayInvalid() throws Exception {
        final var evidence = new CppHistoricalReferenceAliasTest();
        evidence.exactFixturePlainAliasAndHistoricalCvFormsUseActualReferentTypes();
        evidence.pointerAndArrayReferentsQualifyAtTheHistoricalReferentLevel();
        evidence.onlyAliasMediatedReferenceCompositionIsAllowedAndUnknownTypeStaysUnknown();
    }
}
