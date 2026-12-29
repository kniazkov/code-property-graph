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
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "7/4", title = "Init-Declarators and Declarator-Ids", missing = {
    "Remaining illegal derived forms and function qualifiers (task #376)",
    "Qualified declarator-id and mixed function/object init-declarator lists (tasks #409, #551)"
})
class CppInitDeclaratorIdsStatementTest {
    @Test
    void recursivePointerDeclaratorKeepsExactlyOneNameAndIndependentType() throws Exception {
        new CppIndependentDeclaratorTypesTest().exactIssueFixtureHasThreeIndependentSyntaxShapesAndCanonicalRecursiveTypes();
        new CppIndependentDeclaratorTypesTest().malformedPointerSlotDoesNotAffectOtherTypesOrStructuralReplacement();
    }

    @Test
    void localCorpusListContainsExactlyTwoDifferentNamesAndValues() throws Exception {
        final String text = "int main() { int a=1, b=2; return a+b; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(text);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var main = ((TranslationUnit) graph.root()).functions().getFirst();
                final var group = assertInstanceOf(Declaration.class, main.body().statements().getFirst());
                assertEquals(List.of("a", "b"), CppGlobalDeclarationsTest.names(group));
                assertEquals(2, group.initDeclarators().size());
                final var a = group.declarators().getFirst();
                final var b = group.declarators().getLast();
                assertNotSame(a, b);
                assertEquals(1, assertInstanceOf(com.kniazkov.cpg.tree.IntegerLiteral.class, a.initializer().orElseThrow()).value());
                assertEquals(2, assertInstanceOf(com.kniazkov.cpg.tree.IntegerLiteral.class, b.initializer().orElseThrow()).value());
                assertSame(CppGlobalDeclarationsTest.type(graph, a), CppGlobalDeclarationsTest.type(graph, b));
                final var expr = assertInstanceOf(Addition.class,
                    assertInstanceOf(com.kniazkov.cpg.tree.Return.class, main.body().statements().getLast()).expression().orElseThrow());
                assertSame(a, CppFunctionMacroExpansionStatementTest.only(graph, expr.left(), Relation.REFERS_TO));
                assertSame(b, CppFunctionMacroExpansionStatementTest.only(graph, expr.right(), Relation.REFERS_TO));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void eachOwnPointerStructureDeterminesTypeOverSharedBase() throws Exception {
        new CppGlobalDeclarationsTest().pointerDeclaratorsAndCallCommaRetainOwnInitializerAndType();
    }
    @Test
    void groupedDeclaratorsPreserveEachNameAndItsRecursiveType() throws Exception {
        new CppGroupedDeclaratorTest().exactFixtureHasDifferentGroupingButCanonicalPointerIdentity();
        new CppGroupedDeclaratorTest().nestedGroupsKeepIndependentCvLevelsAndSharedSpecifiersAtFileAndBlockScope();
    }

    @Test
    void referenceOperatorKeepsIndependentDeclaratorTypeAndReferredToCv() throws Exception {
        new CppReferenceDeclaratorTest().exactFixtureHasCanonicalReferenceAndReferenceToPointerWithGrouping();
        new CppReferenceDeclaratorTest().independentReferenceAndPointerOperatorsApplyBaseAndCvAtCorrectLevel();
    }

    @Test
    void directArraySuffixAndIndependentType() throws Exception {
        new CppArrayDeclaratorTest().sharedSpecifiersAndDigraphSuffixesPreserveIndependentDeclarators();
    }

    @Test
    void commonRecursiveCallableHeader() throws Exception {
        new CppCommonFunctionDeclaratorTest().actualNameAdjacentModifierDistinguishesCallableObjectAndAlias();
    }

    @Test
    void canonicalFunctionPointerObjectsAndIndependentDeclarators() throws Exception {
        new CppFunctionPointerObjectTest().aliasesAndNestedParametersShareCanonicalTypesEvenInReferencesOnlyMode();
    }

    @Test
    void canonicalComplexResultAndFunctionReferenceLayers() throws Exception {
        new CppComplexFunctionResultTest().aliasesNestedParametersComplexPrototypesAndIndependentModifiersStayCanonical();
    }
}
