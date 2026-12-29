/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "8/1", title = "Declarators", missing = {
    "Remaining function typedefs, illegal derived forms and mixed function/object/alias init-declarator lists (tasks #376, #377, #551)"
})
class CppDeclaratorsStatementTest {
    @Test
    void twoGlobalInitDeclaratorsKeepDistinctEntitiesAndOptionalInitializers() throws Exception {
        new CppGlobalDeclarationsTest().exactIssueExampleHasTwoNamedObjectsInOneDeclarationAndFollowingFunction();
        new CppGlobalDeclarationsTest().pointerDeclaratorsAndCallCommaRetainOwnInitializerAndType();
    }

    @Test
    void sharedSpecifiersApplyToValidSlotsOnce() throws Exception {
        new CppDeclarationSpecifierTest().sharedStorageAndTypedefApplyToEachValidNameWithoutMovingInitializers();
        new CppDeclarationSpecifierTest().conflictsHaveOnePrimaryDiagnosticAndRecoveredSlotsNeverInheritStorage();
    }

    @Test
    void typeAliasSyntaxHasOneNamePerDeclaratorWithoutClaimingAliasResolution() throws Exception {
        final String text = "typedef int A, B; int f() { return 0; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(text);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var declaration = CppGlobalDeclarationsTest.global(graph, 0);
                assertTrue(declaration.isTypedef());
                assertEquals(List.of("A", "B"), CppGlobalDeclarationsTest.names(declaration));
                assertEquals(2, declaration.initDeclarators().size());
                assertTrue(declaration.declarators().stream().allMatch(item -> item.initializer().isEmpty()));
                assertNotSame(declaration.declarators().getFirst(), declaration.declarators().getLast());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }
    @Test
    void actualTypedefBasePreservesAliasSemantics() throws Exception {
        new CppTypedefAliasTest().exactFixtureTwoAliasesAndBareNamesShareCanonicalTypes();
    }
    @Test
    void commonRecursiveCallableHeader() throws Exception {
        new CppCommonFunctionDeclaratorTest().actualNameAdjacentModifierDistinguishesCallableObjectAndAlias();
    }

    @Test
    void canonicalFunctionPointerObjectsAndIndependentDeclarators() throws Exception {
        new CppFunctionPointerObjectTest().exactIssueDistinguishesFunctionObjectArrayAndQualifiedPointer();
    }

    @Test
    void canonicalComplexResultAndFunctionReferenceLayers() throws Exception {
        new CppComplexFunctionResultTest().exactIssueSeparatesReferenceObjectReferenceResultAndNestedFunctionPointer();
    }
}
