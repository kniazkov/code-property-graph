/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;
import static com.kniazkov.cpg.parser.cpp.CppParameterAdjustmentTest.*;

import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.analysis.AnalysisPipeline;
import com.kniazkov.cpg.analysis.DiagnosticCodes;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.analysis.DiagnosticMessages;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.*;
import com.kniazkov.cpg.tree.*;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;

class CppDefaultArgumentPlacementTest {
    static final String SOURCE = "int ordinary(int a = 1); int ordinary(int a){return a;} "
        + "class C { public: C(int a = 2){} int method(int a = 3){return a;} }; "
        + "int (*p)(int = 4); typedef int F(int = 5); void nested(int (*cb)(int n = 6)); "
        + "int (*returned(int a = 7))(int z = 8); void probe(){ sizeof(int (*)(int = 9)); } "
        + "int (*damaged)(int = ); int tail(int a = 10); int use(){return ordinary(11);}";

    @Test
    void recursiveSuffixesAreDiagnosedAtTheirOwnExpressionsWithoutRemovingSyntax() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(new StringSource("placement.cpp",SOURCE));
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                assertPlacement(graph);
                final var unit = assertInstanceOf(TranslationUnit.class,graph.root());
                final var clazz = unit.classes().getFirst();
                final var ctor = clazz.members().stream().filter(Constructor.class::isInstance)
                    .map(Constructor.class::cast).findFirst().orElseThrow();
                assertEquals("2",text(SOURCE,ctor.parameters().getFirst().defaultArgument().orElseThrow()));
                assertEquals("7",text(SOURCE,function(graph,"returned").parameters().getFirst().defaultArgument().orElseThrow()));
                assertTrue(graph.functionType(function(graph,"returned")).isPresent());
                assertTrue(graph.functionType(function(graph,"nested")).isPresent());
                assertEquals("10",text(SOURCE,function(graph,"tail").parameters().getFirst().defaultArgument().orElseThrow()));
                final var call = CppFunctionTypeTest.returned(function(graph,"use"));
                assertEquals(List.of(unit.functions().stream().filter(f -> f.name().equals("ordinary") && f.bodyOptional().isPresent())
                    .findFirst().orElseThrow()),targets(graph,call,Relation.CALLS));
                assertEquals(List.of("missingExpression"),DiagnosticCollector.collect(graph).stream()
                    .filter(d -> !d.code().equals(DiagnosticCodes.INVALID_DEFAULT_ARGUMENT_PLACEMENT)).map(Diagnostic::code).toList());
            }
        }
    }

    @Test
    void diagnosticSelectionDoesNotChangeOtherProductsOrExecuteDefaults() throws Exception {
        final String source = "int next(); int (*p)(int = next()); int f(int a = 2);";
        for (final var config : List.of(
            ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.DIAGNOSTICS).build(),
            ParserConfiguration.builder(Language.CPP03).build(),
            ParserConfiguration.builder(Language.CPP03).syntaxOnly().build(),
            ParserConfiguration.builder(Language.CPP03).diagnosticLevel(DiagnosticLevel.OFF).build(),
            ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.HAS_TYPE).build(),
            ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.CALLS).build())) {
            try (var parser = new Parser(config)) {
                final var raw = parser.parse(source);
                for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                    final var p = CppSameUnqualifiedNameStatementTest.objects(graph,"p").getFirst();
                    final var clause = p.modifiers().stream().filter(FunctionSuffix.class::isInstance)
                        .map(FunctionSuffix.class::cast).findFirst().orElseThrow();
                    final var param = clause.parameters().getFirst();
                    final var expr = assertInstanceOf(NamedCall.class,param.defaultArgument().orElseThrow());
                    assertEquals("next()",text(source,expr));
                    assertSame(param,graph.parent(expr).orElseThrow());
                    assertTrue(targets(graph,expr,Relation.CALLS).isEmpty());
                    assertTrue(targets(graph,expr,Relation.REFERS_TO).isEmpty());
                    assertFalse(graph.hasCallLookupFacts(expr));
                    final boolean expected = config.analysisMode() != ParserConfiguration.AnalysisMode.SYNTAX_ONLY
                        && config.diagnosticLevel() != DiagnosticLevel.OFF
                        && config.analysisResults(java.util.Set.of(AnalysisResult.DIAGNOSTICS,AnalysisResult.HAS_TYPE,
                            AnalysisResult.CALLS)).contains(AnalysisResult.DIAGNOSTICS);
                    assertEquals(expected ? 1 : 0,DiagnosticCollector.collect(graph).size());
                    if (expected) {
                        final var finding = DiagnosticCollector.findings(graph).getFirst();
                        assertEquals(List.of(param),finding.anchors());
                        assertEquals("next()",text(source,finding.diagnostic()));
                        assertEquals(Diagnostic.Phase.SYNTAX,finding.diagnostic().phase());
                        assertEquals(Diagnostic.Severity.ERROR,finding.diagnostic().severity());
                        assertSameRange(finding.diagnostic(),expr);
                        for (final var locale : List.of(Locale.ENGLISH,Locale.forLanguageTag("ru"))) {
                            assertNotEquals(finding.diagnostic().code(),DiagnosticMessages.forLocale(locale).format(finding.diagnostic()));
                        }
                    }
                }
            }
        }
    }

    @Test
    void unresolvedAlternativesAndRepeatedDiagnosticPublicationStayConservative() throws Exception {
        final String source = "typedef int C; int C; int (*p)(int(C) = 4); int (*q)(int = 5); int tail();";
        try (var parser = new Parser(Language.CPP03); var workers = Executors.newSingleThreadExecutor()) {
            final var raw = parser.parse(new StringSource("ambiguous.cpp",source));
            final var graph = CppFunctionTypeTest.roundTrip(raw);
            final var p = CppSameUnqualifiedNameStatementTest.objects(graph,"p").getFirst();
            final var choice = assertInstanceOf(AmbiguousParameter.class,p.modifiers().stream()
                .filter(FunctionSuffix.class::isInstance).map(FunctionSuffix.class::cast).findFirst().orElseThrow()
                .parameters().getFirst());
            assertEquals("4",text(source,choice.typeAlternative().defaultArgument().orElseThrow()));
            assertEquals("4",text(source,choice.nameAlternative().defaultArgument().orElseThrow()));
            assertTrue(choice.defaultArgument().isEmpty());
            final var placements = DiagnosticCollector.collect(graph).stream()
                .filter(d -> d.code().equals(DiagnosticCodes.INVALID_DEFAULT_ARGUMENT_PLACEMENT)).toList();
            assertEquals(List.of("5"),placements.stream().map(d -> text(source,d)).toList());
            final var config = ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.DIAGNOSTICS).build();
            final var repeated = AnalysisPipeline.forLanguage(Language.CPP03).run(graph,config,workers);
            assertEquals(GraphSerializer.serialize(graph),GraphSerializer.serialize(repeated));
            assertEquals("int tail();",text(source,function(repeated,"tail")));
        }
    }

    private static void assertSameRange(final Diagnostic diagnostic, final Expression expression) {
        final var a = diagnostic.fragment().orElseThrow();
        final var b = expression.fragment().orElseThrow();
        // JSON preserves the physical source name and positions, not Java
        // object identity of the independent metadata source instances.
        assertEquals(b.source().name(),a.source().name());
        assertEquals(b.begin(),a.begin());
        assertEquals(b.end(),a.end());
    }

    private static void assertPlacement(final Graph graph) {
        final var placements = DiagnosticCollector.findings(graph).stream()
            .filter(f -> f.diagnostic().code().equals(DiagnosticCodes.INVALID_DEFAULT_ARGUMENT_PLACEMENT)).toList();
        assertEquals(List.of("4","5","6","8","9"),placements.stream().map(f -> text(SOURCE,f.diagnostic())).toList());
        for (final var finding : placements) {
            final var param = assertInstanceOf(Parameter.class,finding.anchors().getFirst());
            final var expr = param.defaultArgument().orElseThrow();
            assertSame(param,graph.parent(expr).orElseThrow());
            assertSameRange(finding.diagnostic(),expr);
            assertEquals(List.of(finding.diagnostic()),targets(graph,param,Relation.HAS_DIAGNOSTIC));
            assertInstanceOf(FunctionSuffix.class,graph.parent(param).orElseThrow());
            assertTrue(targets(graph,expr,Relation.CALLS).isEmpty());
            assertTrue(targets(graph,expr,Relation.REFERS_TO).isEmpty());
        }
    }
}
