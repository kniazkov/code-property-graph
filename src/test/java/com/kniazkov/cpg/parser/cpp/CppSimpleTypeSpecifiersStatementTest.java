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
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "7.1.5.2/1", title = "Simple Type Specifiers", missing = {
    "Other named-type declaration contexts and visibility outside the proved unqualified ordinary objects and direct translation-unit header/body cases, including enumeration and qualified/member/dependent contexts (tasks #372, #375, #395, #409, #422, #547)",
    "Signedness of actual bit-fields (task #549), and other dependent declaration specifiers (tasks #432, #462)"
})
class CppSimpleTypeSpecifiersStatementTest {
    @Test
    void allFundamentalRanksAndPlainCharRepresentation() throws Exception {
        new CppBaseTypeSpecifierTest().everyFundamentalNameAndRankUsesTheTargetPoolWithoutCollapsingDistinctTypes();
        new CppBaseTypeSpecifierTest().resultParameterAndLocalUseSameNormalizerEvenWhenWrittenThroughMacro();
    }

    @Test
    void mixedStorageAndTypedefPreserveTheBase() throws Exception {
        new CppDeclarationSpecifierTest().writtenOrderAndCanonicalBaseRemainIndependentAcrossMacrosFunctionsAndParameters();
    }

    @Test
    void declaredClassAndVoidResultAreDistinctFromFundamentalIntegerTypes() throws Exception {
        final String text = "class C {}; void f() { C value; return; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(text);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var unit = (TranslationUnit) graph.root();
                final var function = unit.functions().getFirst();
                assertEquals(ComputedType.Kind.VOID, CppLiteralKindsStatementTest.kind(graph, function));
                final var decl = CppBaseTypeSpecifierTest.declarations(graph).getFirst();
                assertEquals("C", decl.typeName());
                final var type = CppBaseTypeSpecifierTest.type(graph, decl);
                assertEquals(ComputedType.Kind.CLASS, type.kind());
                assertSame(unit.classes().getFirst(), CppFunctionMacroExpansionStatementTest.only(graph, type, Relation.TYPE_DECLARATION));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }
    @Test
    void actualTypedefBasePreservesAliasSemantics() throws Exception {
        new CppTypedefAliasTest().exactFixtureTwoAliasesAndBareNamesShareCanonicalTypes();
    }
    @Test
    void actualNamedParameterBasePreservesTypeAndNameBoundary() throws Exception {
        new CppNamedParameterTest().parameterNameBoundaryAndNearestActualAliasAreIndependent();
    }
    @Test
    void ordinarySimpleClassTypeUsesOnlyVisibleEarlierActualIdentity() throws Exception {
        new CppElaboratedResidualCoverageChecks().ordinarySimpleClassTypeUsesOnlyVisibleEarlierActualIdentity();
    }
}
