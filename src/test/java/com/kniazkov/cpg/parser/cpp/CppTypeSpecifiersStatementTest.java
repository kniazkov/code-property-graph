/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.tree.ErrorStatement;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "7.1.5/1", title = "Type Specifiers", missing = {
    "Class/enum/typename specifier contexts and their combination restrictions, and elaborated forms beyond the proved unqualified ordinary objects and direct translation-unit headers (tasks #391, #395, #409, #422, #432, #434, #547)",
    "Redundant cv in dependent template uses (task #547)"
})
class CppTypeSpecifiersStatementTest {
    @Test
    void canonicalQualifierSetsDoNotDuplicateAlreadyPresentQualifiers() {
        new CppCvQualifierTest().allQualifierSetsHavePartialOrderingAndCanonicalUnionAtTheSameLevel();
    }

    @Test
    void permittedFundamentalCombinationsAndCvArePreserved() throws Exception {
        new CppBaseTypeSpecifierTest().exactIssueExampleKeepsThreeDeclarationsAndActualTargetTypes();
        new CppBaseTypeSpecifierTest().baseQualifiersComputeQualifiedTypeAndReplacementKeepsMetadata();
    }

    @Test
    void unrelatedAndRepeatedSpecifiersAreRejectedAsOneDamagedDeclaration() throws Exception {
        new CppBaseTypeSpecifierTest().incompatibleCombinationsRecoverWithoutInventingDeclarationsOrTypes();
        final String text = "int f() { float int wrong; const const char x; volatile volatile long y; return 0; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(text));
            final var statements = ((TranslationUnit) graph.root()).functions().getFirst().body().statements();
            final var expected = List.of(List.of("float int", "incompatibleTypeSpecifiers"),
                List.of("const const char", "duplicateQualifier"), List.of("volatile volatile long", "duplicateQualifier"));
            for (int i = 0; i < 3; i++) {
                final var error = assertInstanceOf(ErrorStatement.class, statements.get(i));
                assertEquals("syntax.invalidTypeSpecifiers", error.code());
                assertEquals(expected.get(i), error.parameters());
                assertTrue(DirectiveLifecycleChecks.targets(graph, error, Relation.HAS_TYPE).isEmpty());
            }
            assertEquals(3, DiagnosticCollector.collect(graph).size());
        }
    }
    @Test
    void actualTypedefBasePreservesAliasSemantics() throws Exception {
        new CppTypedefAliasTest().referencePointerAndArrayAliasesHaveExactCanonicalCv();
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
    @Test
    void cvElaboratedClassBaseAndIncompatibleFundamentalRemainDistinct() throws Exception {
        new CppElaboratedResidualCoverageChecks().cvElaboratedClassBaseAndIncompatibleFundamentalRemainDistinct();
    }
}
