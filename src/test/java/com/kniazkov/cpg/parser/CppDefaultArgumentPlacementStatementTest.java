/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser;

import static org.junit.jupiter.api.Assertions.*;
import static com.kniazkov.cpg.parser.DefaultArgumentCorpusSupport.*;

import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.analysis.DiagnosticCodes;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.DefaultArguments;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Constructor;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.FunctionSuffix;
import com.kniazkov.cpg.tree.NameOrder;
import com.kniazkov.cpg.tree.Properties;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "8.3.6/3", title = "Placement of Default Arguments", missing = {
    "Template-parameter defaults and template declaration contexts (#550) are not modeled.",
    "Complete class/member and qualified declaration contexts (#386, #415), including additional out-of-class forms, are not generalized.",
    "T1 proves written placement, declaration availability and identity omitted-argument selection/application. Nonidentity invocation conversions (#693), contextual evaluation and invocation data flow (#686, #687) remain unproved."
})
class CppDefaultArgumentPlacementStatementTest {
    @Test
    void t1OriginalCorpusClauseKeepsWrittenDefaultAndOmittedCallBoundary() throws Exception {
        final var corpus = original(3);
        for (final var view : corpus.views()) {
            final var graph = view.graph();
            final var f = functions(graph,"f").getFirst();
            final var parameter = f.parameters().getFirst();
            ownDefault(graph,corpus.source(),parameter,"int a = 2","2");
            assertEquals(corpus.path().toString(),parameter.fragment().orElseThrow().source().name());
            assertEquals(corpus.source().indexOf("a =") + 1,graph.property(parameter,Properties.DECLARATION_OFFSET).orElseThrow());
            assertEquals(NameOrder.from(parameter).ordinal()+1,NameOrder.from(parameter).declaration());
            final var signature = graph.functionSignature(graph.functionType(f).orElseThrow()).orElseThrow();
            assertEquals(List.of(type(graph,parameter)),signature.parameters());
            assertEquals(ComputedType.Kind.INT,signature.result().kind());
            final var result = available(graph,f,DefaultArguments.Status.COMPLETE);
            assertEquals(List.of(0),result.slots().stream().map(DefaultArguments.Slot::position).toList());
            assertSame(parameter,result.slots().getFirst().parameter());
            final var call = call(graph,"f");
            assertEquals("f()",text(corpus.source(),call));
            assertTrue(call.arguments().isEmpty());
            omitted(graph,call,List.of(f),view.selected());
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        }
    }

    @Test
    void t2TextualFunctionPointerVectorRetainsTheInvalidWrittenDefaultAndRecovers() throws Exception {
        // T2 is a textual vector in the original Markdown, not a second .cpp.
        final String source = "int (*p)(int = 2); int tail(int a = 3); int use(){return tail(4);}";
        for (final boolean selected : List.of(false,true)) {
            final var builder = ParserConfiguration.builder(Language.CPP03);
            if (selected) builder.analysis(AnalysisResult.DEFAULT_ARGUMENTS,AnalysisResult.DIAGNOSTICS);
            try (var parser = new Parser(builder.build())) {
                for (final var graph : variants(parser.parse(source))) {
                    final var pointer = graph.treeNodes().stream().filter(Declarator.class::isInstance)
                        .map(Declarator.class::cast).filter(d -> d.name().equals("p")).findFirst().orElseThrow();
                    final var suffix = pointer.modifiers().stream().filter(FunctionSuffix.class::isInstance)
                        .map(FunctionSuffix.class::cast).findFirst().orElseThrow();
                    final var parameter = suffix.parameters().getFirst();
                    ownDefault(graph,source,parameter,"int = 2","2");
                    assertSame(suffix,graph.parent(parameter).orElseThrow());
                    assertEquals(ComputedType.Kind.POINTER,type(graph,pointer).kind());
                    assertEquals(ComputedType.Kind.INT,type(graph,parameter).kind());
                    assertTrue(functions(graph,"p").isEmpty());
                    assertTrue(graph.incoming(parameter,Relation.AVAILABLE_DEFAULT).isEmpty());
                    final var reports = DiagnosticCollector.findings(graph);
                    assertEquals(1,reports.size());
                    final var diagnostic = reports.getFirst().diagnostic();
                    assertEquals(List.of(parameter),reports.getFirst().anchors());
                    assertEquals(DiagnosticCodes.INVALID_DEFAULT_ARGUMENT_PLACEMENT,diagnostic.code());
                    assertEquals(Diagnostic.Phase.SYNTAX,diagnostic.phase());
                    assertEquals("2",text(source,diagnostic));
                    assertEquals(parameter.defaultArgument().orElseThrow().fragment().orElseThrow().begin(),
                        diagnostic.fragment().orElseThrow().begin());
                    final var tail = functions(graph,"tail").getFirst();
                    assertSame(tail.parameters().getFirst(),available(graph,tail,DefaultArguments.Status.COMPLETE).slots().getFirst().parameter());
                    final var call = call(graph,"tail");
                    assertEquals("tail(4)",text(source,call));
                    assertEquals(selected ? List.of() : List.of(tail),targets(graph,call,Relation.CALLS));
                }
            }
        }
    }

    @Test
    void independentClauseAndRecursiveTypeWitnessesDistinguishTheActualOwner() throws Exception {
        final String source = "class C {public: C(int a = 2){} int m(int a = 3){return a;} }; "
            + "typedef int F(int = 5); void nested(int (*cb)(int n = 6)); "
            + "int (*returned(int a = 7))(int z = 8); void probe(){sizeof(int (*)(int = 9));} int tail(int = 10);";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                final var ctor = graph.treeNodes().stream().filter(Constructor.class::isInstance)
                    .map(Constructor.class::cast).findFirst().orElseThrow();
                ownDefault(graph,source,ctor.parameters().getFirst(),"int a = 2","2");
                final var returned = functions(graph,"returned").getFirst();
                ownDefault(graph,source,returned.parameters().getFirst(),"int a = 7","7");
                assertTrue(graph.functionType(returned).isPresent());
                assertTrue(available(graph,returned,DefaultArguments.Status.UNPROVEN).slots().isEmpty());
                assertTrue(available(graph,functions(graph,"nested").getFirst(),DefaultArguments.Status.UNPROVEN).slots().isEmpty());
                final var reports = DiagnosticCollector.findings(graph);
                assertEquals(List.of("5","6","8","9"),reports.stream().map(r -> text(source,r.diagnostic())).toList());
                for (final var report : reports) {
                    assertEquals(DiagnosticCodes.INVALID_DEFAULT_ARGUMENT_PLACEMENT,report.diagnostic().code());
                    final var parameter = assertInstanceOf(com.kniazkov.cpg.tree.Parameter.class,report.anchors().getFirst());
                    assertInstanceOf(FunctionSuffix.class,graph.parent(parameter).orElseThrow());
                    assertTrue(graph.incoming(parameter,Relation.AVAILABLE_DEFAULT).isEmpty());
                }
                assertEquals("10",text(source,available(graph,functions(graph,"tail").getFirst(),
                    DefaultArguments.Status.COMPLETE).slots().getFirst().expression()));
            }
        }
    }
}
