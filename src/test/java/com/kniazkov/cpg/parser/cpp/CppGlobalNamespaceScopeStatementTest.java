/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "3.3.5/3", title = "Global Namespace Scope")
class CppGlobalNamespaceScopeStatementTest {
    @Test
    void exactCorpusGlobalName() throws Exception {
        new CppGlobalVisibilityTest().corpusGlobalNameHasRootScopeAndInnerNameHidesGlobal();
    }
    @Test
    void translationUnitBoundariesAndHeaderPlacement() throws Exception {
        new CppGlobalVisibilityTest().exactFixtureAndHeaderPlacementPreserveOnlyVisibleTargets();
    }
    @Test
    void distinctTranslationUnits() throws Exception {
        new CppBlockScopesTest().repeatedTranslationUnitsAndInvalidDeclaratorSlotsDoNotCreateForeignNames();
    }
}
