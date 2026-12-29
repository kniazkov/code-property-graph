/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.parser.SourceProvider;
import com.kniazkov.cpg.parser.TranslationUnitOptions;
import com.kniazkov.cpg.tree.ComputedType;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "8.3.5/3", title = "Function Types and Parameter Adjustment", missing = {
    "Full overload selection and grouping compatible/incompatible declarations (tasks #379, #380); general function-pointer objects, type-ids, function typedefs and reference/illegal derived forms (tasks #375, #376, #377).",
    "T1: exact corpus braced initializer and array argument decay/call conversion are not yet proved; no runtime value evaluation is claimed."
})
class CppFunctionParameterAdjustmentStatementTest {
    @Test
    void t1ArrayParameterAdjustmentPreservesShapeAndOnlyRemovesFirstDimension() throws Exception {
        final var evidence = new CppParameterAdjustmentTest();
        evidence.exactIssueFixtureKeepsWrittenArrayAndConstObjectButInternsOneSignature();
        evidence.multidimensionalArraysQualifiedAliasesAndPointerCvRetainEveryInnerDimension();
        evidence.actualParameterStorageAndSizeofArePointersWhileExactCallsUseNormalizedSignature();
        evidence.invalidAndUnprovedBoundsAreNotTreatedAsOmittedOrAdjusted();
        evidence.historicalParameterTypeRemainsWrittenTypeWithoutInventingNewFacts();
        evidence.parallelUnitsShareAdjustedPointerIdentityOnlyForCompatibleModels();
        final String source = Files.readString(Path.of("specifications/cpp/03/tests/8.3.5-3/t_8_3_5_3_001.cpp"));
        final var config = ParserConfiguration.builder(Language.CPP03)
            .sourceProvider(SourceProvider.inMemory(Map.of("headers/cassert", "void assert(bool);\n")))
            .translationUnit(new TranslationUnitOptions(Path.of(""), List.of(Path.of("headers")), List.of())).build();
        try (var parser = new Parser(config)) {
            final var graph = CppFunctionTypeTest.roundTrip(parser.parse(source));
            final var f = CppParameterAdjustmentTest.function(graph, "f");
            final var param = f.parameters().getFirst();
            assertEquals(ComputedType.Kind.POINTER, CppParameterAdjustmentTest.type(graph, param).kind());
            assertEquals(java.math.BigInteger.valueOf(3), graph.parameterWrittenType(param).orElseThrow().arrayBound().orElseThrow());
            assertEquals(List.of(CppParameterAdjustmentTest.type(graph, param)), CppFunctionTypeTest.signature(graph, f).parameters());
            // The exact corpus uses a braced initializer outside this task's parser support.
            // Verify precisely the recovery diagnostics and the later written call, without a fabricated target.
            final var diagnostics = DiagnosticCollector.collect(graph);
            assertEquals(List.of("expectedToken", "expectedToken"), diagnostics.stream()
                .map(com.kniazkov.cpg.tree.Diagnostic::code).toList());
            assertEquals(List.of(List.of("expression", "LEFT_BRACE"), List.of("SEMICOLON", "COMMA")),
                diagnostics.stream().map(com.kniazkov.cpg.tree.Diagnostic::parameters).toList());
            assertEquals(List.of("int a[2] =", "5, 6"), diagnostics.stream().map(n -> CppParameterAdjustmentTest.text(source, n)).toList());
            final var call = graph.treeNodes().stream().filter(com.kniazkov.cpg.tree.NamedCall.class::isInstance)
                .map(com.kniazkov.cpg.tree.NamedCall.class::cast).filter(n -> n.name().equals("f")).findFirst().orElseThrow();
            assertEquals("f(a)", CppParameterAdjustmentTest.text(source, call));
            assertTrue(CppParameterAdjustmentTest.targets(graph, call, com.kniazkov.cpg.graph.Relation.CALLS).isEmpty());
        }
    }

    @Test
    void t2FunctionParameterAndPointerWithCvParameterHaveSameSignature() throws Exception {
        new CppParameterAdjustmentTest().functionParametersAndExplicitFunctionPointersShareIdentityIncludingNestedCvAdjustment();
    }
    @Test
    void t3OmittedArrayBoundAdjustsBeforeImmediateReferentRestriction() throws Exception {
        final var evidence = new CppArrayParameterRestrictionsTest();
        evidence.issueFixtureDistinguishesAdjustmentFromForbiddenImmediateReferent();
        evidence.aliasesAndKnownBoundsPreserveCanonicalIdentityAndUnknownExpressionsRemainUnknown();
        evidence.normalizedDeclarationsAndCallsWithoutReferenceBindingOrInvalidDataFlow();
    }
}
