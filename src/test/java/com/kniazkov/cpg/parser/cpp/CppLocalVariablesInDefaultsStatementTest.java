/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;
import static com.kniazkov.cpg.parser.cpp.CppParameterAdjustmentTest.*;
import static com.kniazkov.cpg.parser.cpp.CppDefaultBindingCorpus.*;

import com.kniazkov.cpg.analysis.DiagnosticCodes;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.*;
import com.kniazkov.cpg.tree.*;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "8.3.6/7", title = "Local Variables in Default Arguments", missing = {
    "T1 proves the global binding and identity omitted-argument application, and T2 rejects evaluated references to local variables. Contextual evaluation and invocation data flow remain unproved (#686, #687).",
    "The C++03 evidence is limited to committed ordinary translation-unit and explicit-block declarations. Complete class/member (#385, #386, #415), namespace/qualified (#395), template (#550), and unresolved or synthetic scope contexts remain unproved.",
    "Potentially evaluated typeid and other unevaluated or dependent expressions are not generalized. The current GCC/Clang acceptance of sizeof(local) is documented separately from the literal C++03 text."
})
class CppLocalVariablesInDefaultsStatementTest {
    @Test
    void t1ExactOriginalGlobalDefaultRemainsBoundToGlobalDeclaration() throws Exception {
        final var original = original("8.3.6/7");
        for (final var graph : original.graphs()) {
            final var f = onlyFunction(graph,"f");
            final var p = f.parameters().getFirst();
            ownDefault(graph,original.source(),p,"int x = g","g");
            final var value = assertInstanceOf(Variable.class,p.defaultArgument().orElseThrow());
            final var global = object(graph,"g");
            assertEquals(List.of(global),targets(graph,value,Relation.REFERS_TO));
            assertSame(type(graph,global),type(graph,value));
            assertSame(type(graph,p),type(graph,value));
            assertFalse(graph.property(value,Properties.INVALID_DEFAULT_NAME).orElse(false));
            assertTrue(targets(graph,p,Relation.HAS_CONVERSION).isEmpty());
            assertEquals(original.path().toString(),value.fragment().orElseThrow().source().name());
            noStoredExecution(graph,value);
            final var omitted = call(graph,"f");
            assertEquals("f()",text(original.source(),omitted));
            assertEquals(List.of(f),graph.callLookup(omitted).orElseThrow().candidates());
            identityOmittedApplication(graph,omitted,f);
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        }
    }

    @Test
    void t2TextualLocalAutomaticWitnessRejectsUseButRetainsItsActualLexicalTarget() throws Exception {
        // No T2 source file exists; this is a separately normalized negative witness.
        final String source = "void body(){int x=1; int f(int a=x);} int tail(){return 1;}";
        for (final var level : List.of(DiagnosticLevel.INFO,DiagnosticLevel.OFF)) {
            try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).diagnosticLevel(level).build())) {
                for (final var graph : variants(parser.parse(new StringSource("local-default-witness.cpp",source)))) {
                    final var p = onlyFunction(graph,"f").parameters().getFirst();
                    ownDefault(graph,source,p,"int a=x","x");
                    final var value = assertInstanceOf(Variable.class,p.defaultArgument().orElseThrow());
                    final var local = object(graph,"x");
                    assertInstanceOf(Block.class,graph.parent(graph.parent(local).orElseThrow()).orElseThrow());
                    assertEquals(List.of(local),targets(graph,value,Relation.REFERS_TO));
                    assertTrue(graph.property(value,Properties.INVALID_DEFAULT_NAME).orElse(false));
                    assertTrue(targets(graph,value,Relation.HAS_TYPE).isEmpty());
                    assertTrue(targets(graph,p,Relation.HAS_CONVERSION).isEmpty());
                    noStoredExecution(graph,value);
                    final var reports = DiagnosticCollector.findings(graph);
                    if (level == DiagnosticLevel.OFF) assertTrue(reports.isEmpty());
                    else {
                        assertEquals(1,reports.size());
                        exactFinding(source,reports.getFirst(),value,DiagnosticCodes.INVALID_DEFAULT_NAME,List.of("x"));
                    }
                    final var tail = assertInstanceOf(IntegerLiteral.class,CppFunctionTypeTest.returned(onlyFunction(graph,"tail")));
                    assertEquals(1,tail.value());
                }
            }
        }
    }

    @Test
    void independentStaticExternUnevaluatedAndRecoveryControlsDoNotGuessLegality() throws Exception {
        final var evidence = new CppDefaultNameBindingTest();
        evidence.invalidNamesRetainLexicalTargetsAndDoNotAcquireValueTypeEvenWithDiagnosticsOff();
        evidence.lateUnknownAndInvalidPlacementStayConservative();
    }
}
