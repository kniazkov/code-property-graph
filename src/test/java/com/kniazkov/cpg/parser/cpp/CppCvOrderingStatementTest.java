/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "3.9.3/4", title = "Ordering of CV-Qualifiers")
class CppCvOrderingStatementTest {
    @Test
    void allSixteenPairsOfQualifierSetsFollowInclusion() throws Exception {
        new CppCvQualifierTest().allQualifierSetsHavePartialOrderingAndCanonicalUnionAtTheSameLevel();
    }

    @Test
    void actualPointerTargetQualifierSetsExposeIncomparability() throws Exception {
        new CppCvQualifierTest().actualPointerTargetQualifierOrderingIsNotAnInventedConversion();
    }

}
