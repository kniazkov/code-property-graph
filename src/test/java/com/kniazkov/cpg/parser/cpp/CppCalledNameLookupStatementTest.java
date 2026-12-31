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
import com.kniazkov.cpg.graph.CallLookupResult;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.*;
import com.kniazkov.cpg.tree.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "3.4.1/3", title = "Lookup for a Called Name", missing = {
    "T1: callable objects still require operator declaration/selection support (task #440); exact corpus recovers at the unsupported operator keyword with no proved call target.",
    "T2: the written nonfunction NamedCall now has its lexical object reference and precise noncallable diagnostic, but no selected target; full semantic parse reclassification is not proved, and plain object references remain variables.",
    "Argument-dependent and qualified lookup (tasks #435–#437), templates (#550) and general overload conversions (§13) remain outside ordinary exact selection."
})
class CppCalledNameLookupStatementTest {
    private static final Path T1 = Path.of("specifications/cpp/03/tests/3.4.1-3/t_3_4_1_3_001.cpp");
    private static final String NONFUNCTION_CALL = "int f; int main(){return f(1);}";
    private static final String OBJECT_REFERENCE = "int f; int main(){return f;}";
    private static final String ADL = "namespace N { struct X {}; int f(X) {return 1;} } int main(){N::X x;return f(x)-1;}";

    @Test
    void t1ExactCallableObjectCorpusRecoversWithoutInventingOperatorTarget() throws Exception {
        final String source = Files.readString(T1);
        final var config = ParserConfiguration.builder(Language.CPP03)
            // Keep the original include, with only a controlled declaration for analysis.
            .sourceProvider(SourceProvider.inMemory(Map.of("headers/cassert","void assert(bool);\n")))
            .translationUnit(new TranslationUnitOptions(Path.of(""),List.of(Path.of("headers")),List.of())).build();
        try (var parser = new Parser(config)) {
            final var raw = parser.parse(new StringSource(T1.toString(),source));
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var errors = DiagnosticCollector.collect(graph);
                assertEquals(1,errors.size());
                final var error = errors.getFirst();
                assertEquals("syntax.reservedIdentifier",error.code());
                assertEquals(List.of("operator"),error.parameters());
                assertEquals("operator",text(source,error));
                assertEquals(T1.toString(),error.fragment().orElseThrow().source().name());
                assertEquals(4,error.fragment().orElseThrow().begin().line());
                assertTrue(assertInstanceOf(TranslationUnit.class,graph.root()).classes().isEmpty());
                final var call = namedCall(graph,"f");
                assertEquals("f(3)",text(source,call));
                assertEquals("3",text(source,call.arguments().getFirst()));
                assertEquals(CallLookupResult.Status.HIDDEN,graph.callLookup(call).orElseThrow().status());
                noTarget(graph,call);
                assertEquals("assert(f(3) == 3)",text(source,namedCall(graph,"assert")));
                assertEquals("0",text(source,CppFunctionTypeTest.returned(function(graph,"main"))));
            }
        }
    }

    @Test
    void t2TextualNonfunctionWitnessRetainsSyntaxButNeverSelectsCall() throws Exception {
        // T2 is textual: no separate corpus .cpp exists. The independent
        // rejected call and legal object reference distinguish syntax from semantics.
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(NONFUNCTION_CALL);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var call = namedCall(graph,"f");
                assertEquals("f(1)",text(NONFUNCTION_CALL,call));
                assertEquals(CallLookupResult.Status.HIDDEN,graph.callLookup(call).orElseThrow().status());
                noTarget(graph,call);
                assertEquals(List.of(CppSameUnqualifiedNameStatementTest.objects(graph,"f").getFirst()),targets(graph,call,Relation.REFERS_TO));
                final var errors = DiagnosticCollector.collect(graph);
                assertEquals(List.of("type.nonCallableExpression"),errors.stream().map(Diagnostic::code).toList());
                assertEquals(List.of("INT"),errors.getFirst().parameters());
                assertEquals("f(1)",text(NONFUNCTION_CALL,errors.getFirst()));
            }
            final var reference = parser.parse(OBJECT_REFERENCE);
            for (final var graph : List.of(reference,CppFunctionTypeTest.roundTrip(reference))) {
                final var use = assertInstanceOf(Variable.class,CppFunctionTypeTest.returned(function(graph,"main")));
                assertEquals("f",text(OBJECT_REFERENCE,use));
                assertEquals(List.of(CppSameUnqualifiedNameStatementTest.objects(graph,"f").getFirst()),targets(graph,use,Relation.REFERS_TO));
                assertTrue(graph.treeNodes().stream().noneMatch(NamedCall.class::isInstance));
                assertEquals(ComputedType.Kind.INT,type(graph,use).kind());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void originalIssueLookupAndSelectionAreIndependentAndKeepRecovery() throws Exception {
        // The exact issue fixture, lexical scope, visible result type and body,
        // errors and subsequent declarations, and JSON are asserted separately.
        final var lookup = new CppCallLookupTest();
        lookup.originalIssueHasThreeVisibleWrittenOccurrencesBeforeSelection();
        lookup.lateFunctionsHiddenLocalNamesUnknownTypesAndMissingNamesHaveIndependentLookup();
        lookup.unresolvedDeclarationAlternativeDoesNotLeakOuterFunctions();
        lookup.selectedLookupDoesNotPublishTypesReferencesControlOrDataFlow();
        final var selection = new CppEntityAwareCallTest();
        selection.exactIssueHasThreeVisibleOccurrencesTwoEntitiesAndOneCallTarget();
        selection.definitionMustBeVisibleAndOnlyActualBodyCanSupplyDataFlow();
        selection.conflictUnknownDamagedAndMultipleVisibleDefinitionsNeverSelectArbitraryBody();
        selection.localHidingAndUnsupportedBlockRepeatsNeverMergeWithGlobalEntities();
        selection.equalSignaturesAcrossTranslationUnitsStillUseOnlyTheirOwnVisibleOccurrences();
    }

    @Test
    void adlIndependentWitnessNeverInventsAssociatedNamespaceTarget() throws Exception {
        // This legal compiler witness needs real namespace and ADL support;
        // a retained syntactic call is not proof of that semantic mechanism.
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(ADL);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var call = namedCall(graph,"f");
                assertEquals("f(x)",text(ADL,call));
                assertEquals(CallLookupResult.Status.NOT_FOUND,graph.callLookup(call).orElseThrow().status());
                noTarget(graph,call);
                final var errors = DiagnosticCollector.collect(graph);
                assertEquals(List.of("expectedToken","expectedToken"),errors.stream().map(Diagnostic::code).toList());
                assertEquals(List.of("namespace","N::X x;"),errors.stream().map(item -> text(ADL,item)).toList());
            }
        }
    }

    private static NamedCall namedCall(final Graph graph, final String name) {
        return graph.treeNodes().stream().filter(NamedCall.class::isInstance).map(NamedCall.class::cast)
            .filter(call -> call.name().equals(name)).findFirst().orElseThrow();
    }

    private static void noTarget(final Graph graph, final NamedCall call) {
        assertTrue(graph.callLookup(call).orElseThrow().candidates().isEmpty());
        assertTrue(targets(graph,call,Relation.CALL_CANDIDATE).isEmpty());
        assertTrue(targets(graph,call,Relation.CALLS).isEmpty());
        assertTrue(targets(graph,call,Relation.HAS_TYPE).isEmpty());
        assertTrue(call.arguments().stream().allMatch(arg -> targets(graph,arg,Relation.DFG_ARGUMENT).isEmpty()));
        assertTrue(graph.incoming(call,Relation.DFG_RETURN).isEmpty());
    }
}
