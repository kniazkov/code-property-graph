/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;
import static com.kniazkov.cpg.parser.cpp.CppParameterAdjustmentTest.*;
import static com.kniazkov.cpg.parser.cpp.CppDefaultArgumentsStatementTest.calls;

import com.kniazkov.cpg.analysis.DiagnosticCodes;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.CallLookupResult;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.*;
import com.kniazkov.cpg.tree.*;
import com.kniazkov.cpg.tree.cpp.Sizeof;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "8.3.6/9", title = "Default Argument Evaluation and Type", missing = {
    "T1 proves that defaults do not enter a canonical function type, and T2 proves evaluated parameter-use rejection with the true lexical target. The historical wording also forbids unevaluated parameter uses; CPG follows the later CWG 2082 unevaluated-operand policy for supported sizeof and does not prove that literal historical restriction.",
    "Separate opaque evaluations and argument values do not constitute full expression execution or side-effect/order reasoning. Nonstatic members, member-access and pointer-to-member exceptions and complete class/qualified contexts (#385, #386, #409, #412, #415, #416), broader overload and reference/conversion rules (#435, #448), namespace and template contexts (#395, #550) remain unproved."
})
class CppDefaultArgumentEvaluationStatementTest {

    @Test
    void t1OriginalFunctionPointerTypeDoesNotContainDefaultAndExplicitCallStaysIndirect() throws Exception {
        final var original = CppDefaultBindingCorpus.original("8.3.6/9");
        for (final var graph : original.graphs()) {
            final var f = function(graph,"f");
            final var parameter = f.parameters().getFirst();
            CppDefaultBindingCorpus.ownDefault(graph,original.source(),parameter,"int = 0","0");
            final var pointer = CppDefaultBindingCorpus.object(graph,"p");
            final var fnType = graph.functionType(f).orElseThrow();
            assertEquals(ComputedType.Kind.POINTER,type(graph,pointer).kind());
            assertSame(fnType,element(graph,type(graph,pointer)));
            final var signature = graph.functionSignature(fnType).orElseThrow();
            assertEquals(List.of(type(graph,parameter)),signature.parameters());
            assertSame(type(graph,f),signature.result());
            assertFalse(f.isVariadic());
            final var address = assertInstanceOf(AddressOf.class,pointer.initializer().orElseThrow());
            assertSame(type(graph,pointer),type(graph,address));
            assertEquals(List.of(f),targets(graph,address.operand(),Relation.REFERS_TO));
            final var actual = calls(graph,"p").getFirst();
            assertEquals("p(5)",text(original.source(),actual));
            assertEquals(List.of("5"),actual.arguments().stream().map(arg -> text(original.source(),arg)).toList());
            assertEquals(List.of(pointer),targets(graph,actual,Relation.REFERS_TO));
            assertSame(signature.result(),type(graph,actual));
            assertEquals(CallLookupResult.Status.HIDDEN,graph.callLookup(actual).orElseThrow().status());
            assertTrue(graph.callLookup(actual).orElseThrow().candidates().isEmpty());
            noIndirectSubstitution(graph,actual);
            CppDefaultBindingCorpus.noStoredExecution(graph,parameter.defaultArgument().orElseThrow());
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        }
    }

    @Test
    void t2TextualEvaluatedParameterUsesKeepActualLexicalTargetAndExactDiagnostic() throws Exception {
        final var file = Path.of("src/test/resources/fixtures/cpp/03/functions/default-parameter-restrictions.cpp");
        final String source = Files.readString(file);
        for (final var level : List.of(DiagnosticLevel.INFO,DiagnosticLevel.OFF)) {
            try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).diagnosticLevel(level).build())) {
                for (final var graph : CppDefaultBindingCorpus.variants(parser.parse(new StringSource(file.toString(),source)))) {
                    final var invalid = function(graph,"invalid");
                    final var self = function(graph,"self");
                    for (final Function f : List.of(invalid,self)) {
                        final var parameter = f.parameters().getLast();
                        final var value = assertInstanceOf(Variable.class,parameter.defaultArgument().orElseThrow());
                        assertSame(parameter,graph.parent(value).orElseThrow());
                        assertEquals(List.of(f.parameters().getFirst()),targets(graph,value,Relation.REFERS_TO));
                        assertTrue(graph.property(value,Properties.INVALID_DEFAULT_NAME).orElse(false));
                        assertTrue(targets(graph,value,Relation.HAS_TYPE).isEmpty());
                        assertTrue(targets(graph,parameter,Relation.HAS_CONVERSION).isEmpty());
                        CppDefaultBindingCorpus.noStoredExecution(graph,value);
                        if (level==DiagnosticLevel.OFF) assertTrue(targets(graph,value,Relation.HAS_DIAGNOSTIC).isEmpty());
                        else {
                            final var finding = DiagnosticCollector.findings(graph).stream()
                                .filter(item -> item.anchors().equals(List.of(value))).findFirst().orElseThrow();
                            CppDefaultBindingCorpus.exactFinding(source,finding,value,DiagnosticCodes.INVALID_DEFAULT_NAME,List.of(value.name()));
                        }
                    }
                    assertEquals(level==DiagnosticLevel.OFF?0:2,DiagnosticCollector.collect(graph).size());
                    assertEquals(1,assertInstanceOf(IntegerLiteral.class,CppFunctionTypeTest.returned(function(graph,"tail"))).value());
                }
            }
        }
    }

    @Test
    void laterUnevaluatedOperandPolicyIsKeptDistinctFromHistoricalText() throws Exception {
        final var file = Path.of("src/test/resources/fixtures/cpp/03/functions/default-unevaluated-parameter.cpp");
        final String source = Files.readString(file);
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : CppDefaultBindingCorpus.variants(parser.parse(new StringSource(file.toString(),source)))) {
                final var f = function(graph,"f");
                final var parameter = f.parameters().getLast();
                final var size = assertInstanceOf(Sizeof.class,parameter.defaultArgument().orElseThrow());
                final var group = assertInstanceOf(Grouping.class,size.expression().orElseThrow());
                final var value = assertInstanceOf(Variable.class,group.expression());
                assertEquals("a",text(source,value));
                assertEquals(List.of(f.parameters().getFirst()),targets(graph,value,Relation.REFERS_TO));
                assertFalse(graph.property(value,Properties.INVALID_DEFAULT_NAME).orElse(false));
                assertEquals(ComputedType.Kind.INT,type(graph,value).kind());
                CppDefaultBindingCorpus.noStoredExecution(graph,value);
                CppDefaultBindingCorpus.noStoredExecution(graph,size);
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                assertEquals(1,assertInstanceOf(IntegerLiteral.class,CppFunctionTypeTest.returned(function(graph,"tail"))).value());
            }
        }
    }

    @Test
    void omissionThroughPointerIsRejectedWithoutChangingSubsequentExplicitCall() throws Exception {
        final var file = Path.of("src/test/resources/fixtures/cpp/03/functions/default-pointer-omission.cpp");
        final String source = Files.readString(file);
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : CppDefaultBindingCorpus.variants(parser.parse(new StringSource(file.toString(),source)))) {
                final var f = function(graph,"f");
                final var pointer = CppDefaultBindingCorpus.object(graph,"p");
                assertSame(graph.functionType(f).orElseThrow(),element(graph,type(graph,pointer)));
                final var uses = calls(graph,"p");
                assertEquals(List.of("p()","p(5)"),uses.stream().map(c -> text(source,c)).toList());
                assertEquals(List.of(0,1),uses.stream().map(c -> c.arguments().size()).toList());
                for (final var call : uses) {
                    assertEquals(List.of(pointer),targets(graph,call,Relation.REFERS_TO));
                    noIndirectSubstitution(graph,call);
                }
                final var errors = DiagnosticCollector.findings(graph);
                assertEquals(1,errors.size());
                CppDefaultBindingCorpus.exactFinding(source,errors.getFirst(),uses.getFirst(),DiagnosticCodes.INVALID_CALL_ARITY,List.of("1","0"));
                assertTrue(targets(graph,uses.getFirst(),Relation.HAS_TYPE).isEmpty());
                assertEquals(ComputedType.Kind.INT,type(graph,uses.getLast()).kind());
                CppDefaultBindingCorpus.noStoredExecution(graph,f.parameters().getFirst().defaultArgument().orElseThrow());
            }
        }
    }

    private static void noIndirectSubstitution(final Graph graph, final NamedCall call) {
        assertTrue(targets(graph,call,Relation.CALLS).isEmpty());
        assertFalse(graph.hasEffectiveArgumentFacts(call));
        assertTrue(targets(graph,call,Relation.HAS_DEFAULT_APPLICATION).isEmpty());
        assertTrue(graph.incoming(call,Relation.CFG_DEFAULT_CALL).isEmpty());
        assertTrue(graph.incoming(call,Relation.DFG_RETURN).isEmpty());
        assertTrue(call.arguments().stream().allMatch(arg -> targets(graph,arg,Relation.DFG_ARGUMENT).isEmpty()));
    }
}
