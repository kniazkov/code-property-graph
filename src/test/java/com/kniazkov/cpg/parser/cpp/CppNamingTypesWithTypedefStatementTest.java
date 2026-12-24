/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "8.1/2", title = "Naming Types with typedef")
class CppNamingTypesWithTypedefStatementTest {
    @Test
    void aliasNamesSameCanonicalTypeAsDirectSpelling() throws Exception {
        final var evidence = new CppTypedefAliasTest();
        evidence.exactFixtureTwoAliasesAndBareNamesShareCanonicalTypes();
        evidence.exactCorpusAndInvalidTypedefDefinitionRecoverWithNoInventedType();
        evidence.referencePointerAndArrayAliasesHaveExactCanonicalCvWithoutLaterReferencePolicy();
        evidence.equalAliasNamesInParallelTranslationUnitsRetainLocalBindingsAndTargetTypes();
    }
}
