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
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.*;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.StringSource;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import com.kniazkov.cpg.tree.ExpressionCall;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.MemberCall;
import com.kniazkov.cpg.tree.NamedCall;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "5.2.2/1", title = "Function Call Expressions", missing = {
    "T1 exact ordinary call has a proved target, result type and body flow; T2 fixed pointer-call forms have signature/result proof but no indirect target inference or general argument conversions (§13), reference binding (#448) or variadic semantics.",
    "T3 language-linkage mismatch is undefined behavior: language linkage is not modeled (#455, #456); a recovered call type does not prove execution validity.",
    "Implicit member and pointer-to-member calls (#412), callable classes (#385, #440), general overload resolution (§13) and virtual dispatch remain separate."
})
class CppCallGrammarStatementTest {

    @Test
    void postfixCallSyntaxAcceptsNamedMemberAndExpressionForms() {
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var named = assertInstanceOf(NamedCall.class,
                CppCallTest.expression(parser.parse(CppCallTest.source("add(2, 3)"))));
            assertEquals("add", named.name());
            assertEquals(2, assertInstanceOf(IntegerLiteral.class, named.arguments().getFirst()).value());
            assertEquals(3, assertInstanceOf(IntegerLiteral.class, named.arguments().getLast()).value());
            final var member = assertInstanceOf(MemberCall.class,
                CppCallTest.expression(parser.parse(CppCallTest.source("obj.get()"))));
            assertEquals(0, member.arguments().size());
            assertInstanceOf(ExpressionCall.class,
                CppCallTest.expression(parser.parse(CppCallTest.source("(*fp)(x)"))));
        }
    }

    @Test
    void explicitFunctionAddressAndIndirectCallBoundary() throws Exception {
        new CppFunctionAddressTest().groupedAddressOtherPointersAndDirectCallRemainDistinctFromIndirectSyntax();
    }

    @Test
    void t1ExactOrdinaryCallCorpusPreservesActualTargetArgumentsAndFlow() throws Exception {
        final var path = Path.of("specifications/cpp/03/tests/5.2.2-1/t_5_2_2_1_001.cpp");
        final String source = Files.readString(path);
        // Preserve the entire corpus source and its include, but do not claim
        // interpretation of the library assertion macro or runtime value 5.
        final var config = ParserConfiguration.builder(Language.CPP03)
            .sourceProvider(SourceProvider.inMemory(Map.of("headers/cassert","void assert(bool);\n")))
            .translationUnit(new TranslationUnitOptions(Path.of(""),List.of(Path.of("headers")),List.of())).build();
        try (var parser = new Parser(config)) {
            final var raw = parser.parse(new StringSource(path.toString(),source));
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var add = function(graph,"add");
                final var call = named(graph,"add");
                assertEquals("add(2, 3)",text(source,call));
                assertEquals(path.toString(),call.fragment().orElseThrow().source().name());
                assertEquals(List.of("2","3"),call.arguments().stream().map(arg -> text(source,arg)).toList());
                assertEquals(List.of(add),graph.callLookup(call).orElseThrow().candidates());
                assertEquals(List.of(add),targets(graph,call,Relation.CALLS));
                assertTrue(targets(graph,call,Relation.REFERS_TO).isEmpty());
                final var signature = graph.functionSignature(graph.functionType(add).orElseThrow()).orElseThrow();
                assertEquals(signature.parameters(),call.arguments().stream().map(arg -> type(graph,arg)).toList());
                assertEquals(ComputedType.Kind.INT,signature.result().kind());
                assertSame(signature.result(),type(graph,call));
                assertTrue(call.arguments().stream().allMatch(arg -> !targets(graph,arg,Relation.DFG_ARGUMENT).isEmpty()));
                assertFalse(graph.incoming(call,Relation.DFG_RETURN).isEmpty());
                assertTrue(graph.property(call,Properties.CONSTANT_VALUE).isEmpty());
                assertEquals(List.of(function(graph,"assert")),targets(graph,named(graph,"assert"),Relation.CALLS));
                assertEquals("0",text(source,CppFunctionTypeTest.returned(function(graph,"main"))));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void t2TextualPointerVectorAndOriginalIssueProveTypesButNeverPointerValues() throws Exception {
        // T2 has no separate corpus source. The exact original Goat input,
        // the second written form, arrays, prototypes, ordered arguments,
        // diagnostics/recovery and selected products are independent witnesses.
        final var expressions = new CppIndirectExpressionCallTest();
        expressions.exactOriginalExpressionCallRetainsCalleeAndParameterAndTypesWithoutTarget();
        expressions.prototypeDefinitionGroupedPointerArrayAndOrderedParametersShareProvedTypes();
        expressions.invalidArityNonfunctionAndImpossibleArgumentReportPreciselyAndRecover();
        expressions.unsupportedConversionsAndUnknownArgumentsNeverCauseAnIncorrectDiagnostic();
        expressions.diagnosticsOffAndUnevaluatedCallsStillRespectProofBoundaries();
        final var names = new CppNamedIndirectCallTest();
        names.exactNamedCallSeparatesReferenceLookupAndTypeProducts();
        names.ordinaryShadowingAndPrototypeDefinitionDoNotChangeDirectLookup();
        names.unstableOrUnsupportedBindingsCannotExposeAnOuterFunctionOrChooseAnObject();
        names.invalidNamedCallReportsArityOperandArgumentAndContinues();
        names.conversionsUnknownAndDiagnosticsOffRemainConservative();
        new CppParameterAdjustmentTest().actualParameterStorageAndSizeofArePointersWhileExactCallsUseNormalizedSignature();
        checkTextualLinkageBoundary();
    }

    private static void checkTextualLinkageBoundary() throws Exception {
        // T3 specifies undefined behavior and has no separate corpus file.
        // Do not execute this witness or mistake recovered typing for proof
        // of compatibility between its different language linkages.
        final String source = "extern \"C\" int cfun(int x){return x;} typedef int CppFunction(int); CppFunction *p=&cfun; int use(){return p(1);}";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var errors = DiagnosticCollector.collect(graph);
                assertEquals(List.of("expectedToken"),errors.stream().map(Diagnostic::code).toList());
                assertEquals(List.of("type name","STRING_LITERAL"),errors.getFirst().parameters());
                assertEquals("\"C\"",text(source,errors.getFirst()));
                final var call = named(graph,"p");
                assertEquals("p(1)",text(source,call));
                assertEquals(List.of(CppSameUnqualifiedNameStatementTest.objects(graph,"p").getFirst()),targets(graph,call,Relation.REFERS_TO));
                assertTrue(targets(graph,call,Relation.CALLS).isEmpty());
                assertTrue(call.arguments().stream().allMatch(arg -> targets(graph,arg,Relation.DFG_ARGUMENT).isEmpty()));
                assertTrue(graph.incoming(call,Relation.DFG_RETURN).isEmpty());
                assertEquals(ComputedType.Kind.INT,type(graph,call).kind()); // Structural recovery only.
            }
        }
    }

    private static NamedCall named(final Graph graph, final String name) {
        return graph.treeNodes().stream().filter(NamedCall.class::isInstance).map(NamedCall.class::cast)
            .filter(call -> call.name().equals(name)).findFirst().orElseThrow();
    }
}
