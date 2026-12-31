/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;
import static com.kniazkov.cpg.parser.cpp.CppParameterAdjustmentTest.*;

import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.analysis.DiagnosticCodes;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.EffectiveArguments;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.*;
import com.kniazkov.cpg.tree.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CppDefaultConversionTest {
    private static final String GOOD = "int global; int next(int); "
        + "double literal(double x=42); double variable(double x=global); "
        + "double call(double x=next(global)); "
        + "void body(){double local(double x=global);} "
        + "double ordinary=42; double use(){return literal();} int run(){return next(1);}";

    @Test
    void writtenLiteralObjectCallAndBlockDefaultsUseOneDetachedConversionAtTheirParameter() throws Exception {
        final var path = Path.of("src/test/resources/fixtures/cpp/03/functions/default-conversion.cpp");
        final String written = Files.readString(path);
        assertEquals(GOOD+"\n",written);
        for (final var selection : List.of(List.<AnalysisResult>of(),List.of(AnalysisResult.HAS_TYPE),
            List.of(AnalysisResult.REFERS_TO),List.of(AnalysisResult.CALL_LOOKUP),List.of(AnalysisResult.CALLS),
            List.of(AnalysisResult.CALLS,AnalysisResult.HAS_TYPE),
            List.of(AnalysisResult.DEFAULT_ARGUMENTS),List.of(AnalysisResult.DIAGNOSTICS))) {
            final var builder = ParserConfiguration.builder(Language.CPP03);
            if (!selection.isEmpty()) builder.analysis(selection.toArray(AnalysisResult[]::new));
            try (var parser = new Parser(builder.build())) {
                final var raw = parser.parse(new StringSource(path.toString(),written));
                for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                    final boolean typed = selection.isEmpty() || selection.contains(AnalysisResult.HAS_TYPE);
                    final boolean callTypes = typed || selection.contains(AnalysisResult.CALLS);
                    for (final var name : List.of("literal","variable","call","local")) {
                        final var parameter = function(graph,name).parameters().getFirst();
                        final var source = parameter.defaultArgument().orElseThrow();
                        if (typed) {
                            final var converted = conversion(graph,parameter);
                            assertSame(type(graph,parameter),type(graph,converted));
                            assertEquals(ComputedType.Kind.DOUBLE,type(graph,converted).kind());
                            assertEquals(ComputedType.Kind.INT,type(graph,source).kind());
                            assertEquals(switch(name) {
                                case "literal" -> "42";
                                case "call" -> "next(global)";
                                default -> "global";
                            },text(GOOD,source));
                        } else assertTrue(targets(graph,parameter,Relation.HAS_CONVERSION).isEmpty(),name);
                        assertSame(parameter,graph.parent(source).orElseThrow());
                        assertTrue(graph.incoming(source,Relation.CFG_EVALUATES).isEmpty());
                        assertTrue(graph.incoming(source,Relation.DFG_RETURN).isEmpty());
                        assertTrue(targets(graph,source,Relation.CALLS).isEmpty());
                        assertTrue(targets(graph,source,Relation.HAS_CONVERSION).isEmpty());
                        if (name.equals("call") && callTypes) {
                            assertEquals(List.of(function(graph,"next")),targets(graph,source,Relation.DEFAULT_CALL_TARGET));
                        }
                    }
                    final var omitted = assertInstanceOf(NamedCall.class,CppFunctionTypeTest.returned(function(graph,"use")));
                    assertTrue(omitted.arguments().isEmpty());
                    if (selection.isEmpty() || selection.contains(AnalysisResult.CALLS)) {
                        final var effective = graph.effectiveArguments(omitted).orElseThrow();
                        if (typed) {
                            final var literal = function(graph,"literal");
                            final var p = literal.parameters().getFirst();
                            final var slot = assertInstanceOf(EffectiveArguments.Defaulted.class,effective.slots().getFirst());
                            assertEquals(EffectiveArguments.Status.COMPLETE,effective.status());
                            assertSame(literal,effective.target().orElseThrow());
                            assertEquals(List.of(literal),targets(graph,omitted,Relation.CALLS));
                            assertSame(type(graph,literal),type(graph,omitted));
                            assertSame(p,slot.parameter());
                            assertSame(p.defaultArgument().orElseThrow(),slot.source());
                            assertSame(conversion(graph,p),slot.conversion().orElseThrow());
                            assertSame(type(graph,p),type(graph,slot.application()));
                            assertEquals(List.of(slot.conversion().orElseThrow()),
                                targets(graph,slot.application(),Relation.APPLICATION_CONVERSION));
                        } else {
                            assertTrue(targets(graph,omitted,Relation.CALLS).isEmpty());
                            assertEquals(EffectiveArguments.Status.UNPROVEN,effective.status());
                            assertTrue(effective.target().isEmpty());
                            assertTrue(effective.slots().isEmpty());
                        }
                    } else {
                        assertTrue(targets(graph,omitted,Relation.CALLS).isEmpty());
                        assertFalse(graph.hasEffectiveArgumentFacts(omitted));
                    }
                    assertTrue(targets(graph,omitted,Relation.HAS_CONVERSION).isEmpty());
                    assertTrue(targets(graph,omitted,Relation.DEFAULT_CALL_TARGET).isEmpty());
                    assertTrue(graph.incoming(omitted,Relation.DFG_RETURN).isEmpty());
                    if (selection.isEmpty() || selection.contains(AnalysisResult.CALLS)) {
                        final var run = CppFunctionTypeTest.returned(function(graph,"run"));
                        assertEquals(List.of(function(graph,"next")),targets(graph,run,Relation.CALLS));
                    }
                    if (typed) {
                        final var ordinary = graph.treeNodes().stream().filter(Declarator.class::isInstance)
                            .map(Declarator.class::cast).filter(d -> d.name().equals("ordinary")).findFirst().orElseThrow();
                        final var ordinaryConversion = assertInstanceOf(ImplicitConversion.class,target(graph,ordinary,Relation.HAS_CONVERSION));
                        assertEquals(ComputedType.Kind.DOUBLE,type(graph,ordinaryConversion).kind());
                        assertEquals(5,graph.nodes().stream().filter(ImplicitConversion.class::isInstance).count());
                    }
                    // A type-only request may privately prove history without publishing availability.
                    if (!selection.isEmpty() && !selection.contains(AnalysisResult.DEFAULT_ARGUMENTS)) {
                        assertFalse(graph.hasDefaultArgumentFacts(function(graph,"literal")));
                    }
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
    }

    @Test
    void identityUnknownInvalidPlacementAndTaintedPrefixNeverPublishAConversion() throws Exception {
        final String source = "int x; double same(double a=2.0); int identity(int a=2); "
            + "double deferred(double a=2u); double missing(double a=unknown); double missingCall(double a=unknown()); "
            + "double qual(const double a=2); double byRef(double &a=x); "
            + "double forbidden(int x,double a=x); void body(){int x=1; double local(double a=x);} "
            + "double dup(double a=1); double dup(double a=2); double gap(double a=1,int b); "
            + "double (*bad)(double a=1); double damaged(double a=); double tail(double a=3);";
        for (final var level : List.of(DiagnosticLevel.INFO,DiagnosticLevel.OFF)) {
            try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).diagnosticLevel(level).build())) {
                final var raw = parser.parse(source);
                for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                    for (final var name : List.of("same","identity","deferred","missing","missingCall","qual","byRef",
                        "forbidden","local","gap","damaged")) {
                        final var parameter = function(graph,name).parameters().stream()
                            .filter(p -> p.defaultArgument().isPresent()).findFirst().orElseThrow();
                        assertTrue(targets(graph,parameter,Relation.HAS_CONVERSION).isEmpty(),name);
                    }
                    final var duplicates = ((TranslationUnit)graph.root()).functions().stream().filter(f -> f.name().equals("dup")).toList();
                    assertEquals(2,duplicates.size());
                    conversion(graph,duplicates.getFirst().parameters().getFirst());
                    assertTrue(targets(graph,duplicates.getLast().parameters().getFirst(),Relation.HAS_CONVERSION).isEmpty());
                    final var pointer = graph.treeNodes().stream().filter(Parameter.class::isInstance).map(Parameter.class::cast)
                        .filter(p -> p.fragment().orElseThrow().begin().offset()>source.indexOf("(*bad)")
                            && p.fragment().orElseThrow().end().offset()<source.indexOf("double damaged"))
                        .findFirst().orElseThrow();
                    assertTrue(targets(graph,pointer,Relation.HAS_CONVERSION).isEmpty());
                    for (final var name : List.of("forbidden","local")) {
                        final var parameter = function(graph,name).parameters().getLast();
                        assertTrue(graph.property(parameter.defaultArgument().orElseThrow(),Properties.INVALID_DEFAULT_NAME).orElse(false));
                    }
                    final var diagnostics = DiagnosticCollector.collect(graph).stream().map(Diagnostic::code).toList();
                    if (level == DiagnosticLevel.INFO) {
                        assertTrue(diagnostics.contains(DiagnosticCodes.INVALID_DEFAULT_NAME));
                        assertTrue(diagnostics.contains(DiagnosticCodes.DUPLICATE_DEFAULT_ARGUMENT));
                        assertTrue(diagnostics.contains(DiagnosticCodes.MISSING_DEFAULT_ARGUMENT));
                        assertTrue(diagnostics.contains(DiagnosticCodes.INVALID_DEFAULT_ARGUMENT_PLACEMENT));
                    }
                    // The intentionally damaged earlier header may taint the remaining prefix;
                    // the following function's written node must nevertheless survive.
                    assertNotNull(function(graph,"tail"));
                }
            }
        }
    }

    @Test
    void priorAddressQualificationRuleOnlyAndNoNewPointerOrCvGuess() throws Exception {
        final String source = "int x; const int cx=0; double d; "
            + "void add(const int *p=&x); void same(int *p=&x); void remove(int *p=&cx); "
            + "void wrong(int *p=&d); void broad(void *p=&x); void unknown(int *p=&missing); "
            + "void qualified(const int *const p=&x);";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var p = function(graph,"add").parameters().getFirst();
                final var c = conversion(graph,p);
                final var original = type(graph,p.defaultArgument().orElseThrow());
                assertEquals(ComputedType.Kind.POINTER,original.kind());
                assertEquals(CvQualifiers.NONE,element(graph,original).qualifiers());
                assertEquals(CvQualifiers.CONST,element(graph,type(graph,c)).qualifiers());
                assertSame(type(graph,p),type(graph,c));
                for (final var name : List.of("same","remove","wrong","broad","unknown","qualified")) {
                    assertTrue(targets(graph,function(graph,name).parameters().getFirst(),Relation.HAS_CONVERSION).isEmpty(),name);
                }
                assertEquals(1,graph.nodes().stream().filter(ImplicitConversion.class::isInstance).count());
            }
        }
    }

    private static Function function(final Graph graph, final String name) {
        final var list = graph.treeNodes().stream().filter(Function.class::isInstance).map(Function.class::cast)
            .filter(f -> f.name().equals(name)).toList();
        assertEquals(1,list.size(),name);
        return list.getFirst();
    }

    private static ImplicitConversion conversion(final Graph graph, final Parameter site) {
        final var source = site.defaultArgument().orElseThrow();
        final var conversion = assertInstanceOf(ImplicitConversion.class,target(graph,site,Relation.HAS_CONVERSION));
        assertSame(source,target(graph,conversion,Relation.CONVERSION_SOURCE));
        assertEquals(Set.of(site),graph.incoming(conversion,Relation.HAS_CONVERSION));
        assertSame(site,graph.parent(source).orElseThrow());
        assertTrue(graph.parent(conversion).isEmpty());
        assertFalse(graph.treeNodes().contains(conversion));
        final var expected = source.fragment().orElseThrow();
        final var actual = conversion.fragment().orElseThrow();
        assertEquals(expected.source().name(),actual.source().name());
        assertEquals(expected.begin(),actual.begin());
        assertEquals(expected.end(),actual.end());
        return conversion;
    }
}
