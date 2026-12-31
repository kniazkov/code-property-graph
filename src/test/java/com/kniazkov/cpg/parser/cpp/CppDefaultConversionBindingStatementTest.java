/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;
import static com.kniazkov.cpg.parser.cpp.CppParameterAdjustmentTest.*;
import static com.kniazkov.cpg.parser.cpp.CppDefaultBindingCorpus.*;

import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.*;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "8.3.6/5", title = "Default Argument Conversion and Binding", missing = {
    "T1 proves identity omitted-argument selection and a detached application of the declaration-bound expression. T2 proves narrow copy-initialization at the written default and application of its existing proved conversion at an ordinary omitted-argument call. Contextual evaluation and invocation data flow (#686, #687) remain unproved.",
    "Broader copy-initialization constraints, reference binding (#448), user-defined conversions, overload ranking, member and indirect calls in defaults, and unsupported expression or declaration histories remain unproved.",
    "Complete class/member and out-of-class contexts (#385, #386, #415), namespace regions and qualified lookup (#395), and template declaration contexts (#550) are not generalized."
})
class CppDefaultConversionBindingStatementTest {
    @Test
    void t1ExactOriginalUsesEarlierPrototypeAndSharedCanonicalTypeWithoutExecutingTheDefault() throws Exception {
        final var original = original("8.3.6/5");
        for (final var graph : original.graphs()) {
            final var fs = functions(graph,"f");
            assertEquals(2,fs.size());
            final var prototype = fs.getFirst();
            final var definition = fs.getLast();
            assertTrue(prototype.bodyOptional().isEmpty());
            assertTrue(definition.bodyOptional().isPresent());
            final var signature = graph.functionType(prototype).orElseThrow();
            assertSame(signature,graph.functionType(definition).orElseThrow());
            assertEquals(List.of(type(graph,prototype.parameters().getFirst())),graph.functionSignature(signature).orElseThrow().parameters());
            assertSame(type(graph,prototype),type(graph,definition));
            assertEquals(ComputedType.Kind.INT,type(graph,prototype).kind());
            final var g = onlyFunction(graph,"g");
            final var parameter = g.parameters().getFirst();
            ownDefault(graph,original.source(),parameter,"int x = f(a)","f(a)");
            final var value = assertInstanceOf(NamedCall.class,parameter.defaultArgument().orElseThrow());
            assertEquals(original.path().toString(),value.fragment().orElseThrow().source().name());
            assertEquals(List.of(prototype),graph.callLookup(value).orElseThrow().candidates());
            assertEquals(List.of(prototype),targets(graph,value,Relation.DEFAULT_CALL_TARGET));
            assertEquals(1,value.arguments().size());
            final var arg = assertInstanceOf(Variable.class,value.arguments().getFirst());
            assertEquals("a",text(original.source(),arg));
            assertEquals(List.of(object(graph,"a")),targets(graph,arg,Relation.REFERS_TO));
            assertSame(type(graph,parameter),type(graph,value));
            assertTrue(targets(graph,parameter,Relation.HAS_CONVERSION).isEmpty());
            noStoredExecution(graph,value);
            final var omission = call(graph,"g");
            assertEquals("g()",text(original.source(),omission));
            assertEquals(List.of(g),graph.callLookup(omission).orElseThrow().candidates());
            identityOmittedApplication(graph,omission,g);
            // The existing ordinary call now has a separate contextual predecessor.
            // Neither the original expression nor the declaration is executed.
            assertTrue(graph.incoming(omission,Relation.CFG_EVALUATES).isEmpty());
            final var occurrences = graph.incoming(omission,Relation.CFG_DEFAULT_CALL);
            assertEquals(1,occurrences.size());
            final Node occurrence = assertInstanceOf(DefaultEvaluation.class,occurrences.iterator().next());
            assertEquals(List.of(value),targets(graph,occurrence,Relation.CFG_DEFAULT_ORIGIN));
            assertEquals(List.of(prototype),targets(graph,occurrence,Relation.CFG_DEFAULT_CALL_TARGET));
            assertEquals(List.of(omission),targets(graph,occurrence,Relation.CFG_NEXT));
            assertEquals(1,graph.incoming(occurrence,Relation.CFG_EVALUATES).size());
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        }
        new CppDefaultCallBindingTest().exactOriginalDeclarationPointRetainsEarlierPrototypeAndNoExecution();
    }

    @Test
    void t2TextualCopyInitializationWitnessRetainsNativeTypeAndWrittenOccurrence() throws Exception {
        // T2 is a textual conversion vector, not a second original .cpp file.
        final var evidence = new CppDefaultConversionTest();
        evidence.writtenLiteralObjectCallAndBlockDefaultsUseOneDetachedConversionAtTheirParameter();
        evidence.identityUnknownInvalidPlacementAndTaintedPrefixNeverPublishAConversion();
        evidence.priorAddressQualificationRuleOnlyAndNoNewPointerOrCvGuess();
    }

    @Test
    void exactGoatInputBindsGlobalNotCallerLocal() throws Exception {
        new CppDefaultNameBindingTest().exactGoatDefaultUsesDeclarationRatherThanCallerAndSelectedPasses();
    }

    @Test
    void independentLookupAndExecutionBoundariesPreserveUnknownInvalidAndNestedCalls() throws Exception {
        final var calls = new CppDefaultCallBindingTest();
        calls.onlyWrittenDefaultCallsRequestLookupForTypeAnalysis();
        calls.nestedCallsAndLocalPrototypesRetainTheirActualVisibleTargets();
        calls.unknownHiddenAmbiguousInvalidAndUnprovedConversionNeverSelect();
        new CppDefaultNameBindingTest().selectedReferencesBindActualCallArgumentsButNotNamedCallItself();
    }
}
