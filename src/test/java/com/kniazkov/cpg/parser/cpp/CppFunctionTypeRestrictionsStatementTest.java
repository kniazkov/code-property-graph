/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;
import static com.kniazkov.cpg.parser.cpp.CppParameterAdjustmentTest.*;

import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.*;
import com.kniazkov.cpg.tree.*;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "8.3.5/6", title = "Function Type Restrictions", missing = {
    "Incomplete class parameters/results in unsupported nested or qualified class definitions and declaration contexts (tasks #387, #409, #415).",
    "General function typedef and unproved recursive forms (#375, #377), function qualification (#414) and reference binding (#448); enum definition syntax (#422, #424) and more complex type specifiers are not generalized by the class-key witnesses.",
    "T1: the exact static braced initializer requires declaration/initializer support (#475, #477); no runtime value evaluation of the original program is claimed."
})
class CppFunctionTypeRestrictionsStatementTest {
    @Test
    void t1ExactCorpusReturnsPointerToArrayAndRetainsTheOriginalCallDespiteInitializerRecovery() throws Exception {
        final Path file = Path.of("specifications/cpp/03/tests/8.3.5-6/t_8_3_5_6_001.cpp");
        final String source = Files.readString(file);
        final var config = ParserConfiguration.builder(Language.CPP03)
            // The original source and its include are unchanged. The stub is
            // an analysis boundary, not an implementation of the assert macro.
            .sourceProvider(SourceProvider.inMemory(Map.of("headers/cassert","void assert(bool);\n")))
            .translationUnit(new TranslationUnitOptions(Path.of(""),List.of(Path.of("headers")),List.of())).build();
        try (var parser = new Parser(config)) {
            final var raw = parser.parse(new StringSource(file.toString(),source));
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var f = function(graph,"f");
                final var signature = CppFunctionTypeTest.signature(graph,f);
                final var pointer = signature.result();
                assertEquals(ComputedType.Kind.POINTER,pointer.kind());
                final var array = element(graph,pointer);
                assertEquals(ComputedType.Kind.ARRAY,array.kind());
                assertEquals(BigInteger.valueOf(3),array.arrayBound().orElseThrow());
                final var integer = element(graph,array);
                assertEquals(ComputedType.Kind.INT,integer.kind());
                assertEquals(List.of(),signature.parameters());
                assertEquals("(*f())[3]",text(source,f.declarator().orElseThrow()));
                final var address = assertInstanceOf(AddressOf.class,CppFunctionTypeTest.returned(f));
                assertEquals("&a",text(source,address));
                assertTrue(targets(graph,address,Relation.HAS_TYPE).isEmpty());
                final var call = graph.treeNodes().stream().filter(NamedCall.class::isInstance).map(NamedCall.class::cast)
                    .filter(n -> n.name().equals("f")).findFirst().orElseThrow();
                assertEquals("f()",text(source,call));
                assertEquals(List.of(f),targets(graph,call,Relation.CALLS));
                assertSame(pointer,type(graph,call));
                final var subscript = graph.treeNodes().stream().filter(Subscript.class::isInstance).map(Subscript.class::cast).findFirst().orElseThrow();
                assertEquals("(*f())[1]",text(source,subscript));
                assertSame(integer,type(graph,subscript));
                assertTrue(graph.property(subscript,Properties.CONSTANT_VALUE).isEmpty());
                final var main = function(graph,"main");
                assertSame(integer,type(graph,main));
                final var errors = DiagnosticCollector.collect(graph);
                assertEquals(List.of("expectedToken","expectedToken"),errors.stream().map(Diagnostic::code).toList());
                assertEquals(List.of(List.of("expression","LEFT_BRACE"),List.of("SEMICOLON","COMMA")),errors.stream().map(Diagnostic::parameters).toList());
                assertEquals(List.of("static int a[3] =","1, 2, 3"),errors.stream().map(n -> text(source,n)).toList());
            }
        }
    }

    @Test
    void t2NormalizedForbiddenArrayResultVectorUsesTheExactIssueFixture() throws Exception {
        // The corpus lists T2 in its Markdown table; it has no independent
        // t_8_3_5_6_002.cpp. Keep that distinct from the original T1 above.
        final var evidence = new CppFunctionResultRestrictionsTest();
        evidence.exactIssueRejectsDirectArrayResultButPreservesPointerAndTail();
        evidence.aliasesAndWrappedFunctionOrArrayResultsRemainDistinctAndCanonical();
        evidence.omittedResultArrayBoundIsAProvedIncompleteArrayNotAnUnknownExpression();
        evidence.nestedForbiddenResultsAndArraysUseExactOffendingSuffixButUnknownShapesStayUnknown();
        evidence.invalidCallableCannotBecomeATargetEvenWhenDiagnosticsAreDisabled();
    }

    @Test
    void parameterRestrictionsAndTypeDefinitionsHaveIndependentRuleWitnesses() throws Exception {
        final var params = new CppArrayParameterRestrictionsTest();
        params.issueFixtureDistinguishesAdjustmentFromForbiddenImmediateReferent();
        params.aliasesAndKnownBoundsPreserveCanonicalIdentityAndUnknownExpressionsRemainUnknown();
        params.normalizedDeclarationsAndCallsWithoutReferenceBindingOrInvalidDataFlow();
        final var definitions = new CppHeaderTypeDefinitionTest();
        definitions.exactIssueKeepsOnePreciseErrorAndTail();
        definitions.actualReturnDeclaratorAndNestedParameterProofDoesNotConstructTypesOrTargets();
        definitions.memberAndBlockErrorsRetainTheirFollowingDeclarations();
        definitions.macroDefinitionLocationAndPointerObjectClauseAreNotLost();
        definitions.returnDefinitionBodyAndFollowingFunctionAreSeparateEvenWithoutDiagnostics();
        definitions.elaboratedTypeAndStandaloneClassAreNotMisdiagnosedAsHeaderDefinitions();
    }
    @Test
    void actualDefinitionsRequireCompleteByValueComponentsExceptOwnMemberSpecification() throws Exception {
        final var evidence = new CppIncompleteClassFunctionTest();
        evidence.exactGoatDistinguishesPrototypeAndDefinitionsAndPreservesWrittenTypes();
        evidence.selfMemberAndWrappedParametersRemainLegalButOtherIncompleteClassesDoNot();
        evidence.aliasCvUnnamedParametersAndUnknownPrefixesStayDistinct();
        evidence.invalidDefinitionsNeverBecomeCallOrDataflowTargetsEvenWithDiagnosticsOff();
        evidence.earlierPrototypeRemainsTheExactTargetWithoutInventingLaterBodyFlow();
        evidence.independentProductsPreserveInvalidityWithoutNewPrerequisites();
    }
}
