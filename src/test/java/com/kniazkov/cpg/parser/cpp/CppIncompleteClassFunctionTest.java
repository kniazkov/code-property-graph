/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;
import static com.kniazkov.cpg.parser.cpp.CppParameterAdjustmentTest.*;

import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.analysis.DiagnosticCodes;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.*;
import com.kniazkov.cpg.tree.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CppIncompleteClassFunctionTest {
    private static final Path FIXTURES = Path.of("src/test/resources/fixtures/cpp/03/functions");

    @Test
    void exactGoatDistinguishesPrototypeAndDefinitionsAndPreservesWrittenTypes() throws Exception {
        final String source = Files.readString(FIXTURES.resolve("incomplete-class-function.cpp"));
        assertEquals("struct S; S f(S); S bad(S s) { return s; } struct S { int n; }; S ok(S s) { return s; }\n", source);
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                final var classes = ((TranslationUnit) graph.root()).classes();
                final var canonical = type(graph, classes.getFirst());
                assertSame(canonical, type(graph, classes.getLast()));
                final var prototype = function(graph, "f");
                final var bad = function(graph, "bad");
                final var ok = function(graph, "ok");
                assertSame(canonical, type(graph, prototype));
                assertSame(canonical, type(graph, prototype.parameters().getFirst()));
                assertTrue(graph.functionType(prototype).isPresent());
                assertInvalid(graph, bad);
                assertSame(canonical, type(graph, bad.parameters().getFirst()));
                assertTrue(graph.property(bad.parameters().getFirst(), Properties.INVALID_FUNCTION_TYPE).orElse(false));
                assertEquals(List.of(classes.getFirst()), targets(graph, bad.typeIdentifier().orElseThrow(), Relation.REFERS_TO));
                assertEquals(List.of(classes.getFirst()), targets(graph, bad.parameters().getFirst().typeIdentifier().orElseThrow(), Relation.REFERS_TO));
                assertSame(canonical, type(graph, ok));
                assertSame(canonical, type(graph, ok.parameters().getFirst()));
                assertTrue(graph.functionType(ok).isPresent());
                final var errors = DiagnosticCollector.collect(graph);
                assertEquals(List.of(DiagnosticCodes.INVALID_FUNCTION_RESULT, DiagnosticCodes.INVALID_FUNCTION_PARAMETER),
                    errors.stream().map(Diagnostic::code).toList());
                assertEquals(List.of(18, 24), errors.stream().map(d -> d.fragment().orElseThrow().begin().offset()).toList());
                for (final var error : errors) {
                    assertEquals(List.of("INCOMPLETE_CLASS"), error.parameters());
                    assertEquals(Diagnostic.Phase.SEMANTIC, error.phase());
                    assertEquals("S", text(source, error));
                }
            }
        }
    }

    @Test
    void selfMemberAndWrappedParametersRemainLegalButOtherIncompleteClassesDoNot() throws Exception {
        final String good = Files.readString(FIXTURES.resolve("incomplete-class-function-positive.cpp"));
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(good))) {
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                final var canonical = type(graph, ((TranslationUnit) graph.root()).classes().getFirst());
                final var self = anyFunction(graph, "self");
                assertSame(canonical, type(graph, self));
                assertSame(canonical, type(graph, self.parameters().getFirst()));
                assertTrue(graph.functionType(self).isPresent());
                assertSame(canonical, element(graph, type(graph, function(graph, "pointer"))));
                final var array = function(graph, "array").parameters().getFirst();
                assertSame(canonical, element(graph, type(graph, array)));
                assertEquals(ComputedType.Kind.ARRAY, assertInstanceOf(ComputedType.class, targets(graph, array, Relation.HAS_WRITTEN_TYPE).getFirst()).kind());
                assertTrue(graph.property(function(graph, "reference"), Properties.INVALID_FUNCTION_TYPE).isEmpty());
            }
        }
        final String source = "struct T; struct S { static S self(S s){return s;} static T other(T t){return t;} }; struct T {}; T ok(T t){return t;}";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                final var self = anyFunction(graph, "self");
                assertTrue(graph.functionType(self).isPresent());
                final var other = anyFunction(graph, "other");
                assertInvalid(graph, other);
                assertSame(type(graph, ((TranslationUnit) graph.root()).classes().getFirst()), type(graph, other.parameters().getFirst()));
                assertTrue(graph.functionType(function(graph, "ok")).isPresent());
                assertEquals(List.of(DiagnosticCodes.INVALID_FUNCTION_RESULT, DiagnosticCodes.INVALID_FUNCTION_PARAMETER),
                    DiagnosticCollector.collect(graph).stream().map(Diagnostic::code).toList());
            }
        }
    }

    @Test
    void aliasCvUnnamedParametersAndUnknownPrefixesStayDistinct() throws Exception {
        final String source = "struct S; typedef S Alias; const Alias bad(const Alias){return 0;} "
            + "int invalid(S){return 1;} union S; S unknown(S s){return s;} Missing missing(Missing m){return m;} int tail(){return 1;}";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                for (final String name : List.of("bad", "invalid")) assertInvalid(graph, function(graph, name));
                final var bad = function(graph, "bad");
                assertEquals(CvQualifiers.CONST, type(graph, bad.parameters().getFirst()).qualifiers());
                for (final String name : List.of("unknown", "missing", "tail")) {
                    assertTrue(graph.property(function(graph, name), Properties.INVALID_FUNCTION_TYPE).isEmpty());
                }
                final var errors = DiagnosticCollector.collect(graph).stream().filter(d ->
                    d.code().equals(DiagnosticCodes.INVALID_FUNCTION_RESULT) || d.code().equals(DiagnosticCodes.INVALID_FUNCTION_PARAMETER)).toList();
                assertEquals(List.of("Alias", "Alias", "S"), errors.stream().map(d -> text(source, d)).toList());
            }
        }
    }

    @Test
    void invalidDefinitionsNeverBecomeCallOrDataflowTargetsEvenWithDiagnosticsOff() throws Exception {
        final String source = "struct S; S bad(); S bad(){return 0;} int badParam(S s){return 1;} struct S {}; "
            + "int good(S s){return 2;} int run(S s){bad(); badParam(s); return good(s);}";
        for (final var level : List.of(DiagnosticLevel.INFO, DiagnosticLevel.OFF)) {
            try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).diagnosticLevel(level).build())) {
                for (final var graph : variants(parser.parse(source))) {
                    final var pair = ((TranslationUnit) graph.root()).functions().stream().filter(f -> f.name().equals("bad")).toList();
                    assertTrue(graph.functionType(pair.getFirst()).isPresent());
                    assertInvalid(graph, pair.getLast());
                    final var badParam = function(graph, "badParam");
                    assertInvalid(graph, badParam);
                    final var calls = graph.treeNodes().stream().filter(NamedCall.class::isInstance).map(NamedCall.class::cast).toList();
                    for (final var call : calls) {
                        if (call.name().equals("good")) {
                            assertEquals(List.of(function(graph, "good")), targets(graph, call, Relation.CALLS));
                        } else {
                            assertTrue(targets(graph, call, Relation.CALLS).isEmpty());
                            assertTrue(graph.incoming(call, Relation.DFG_RETURN).isEmpty());
                        }
                    }
                    assertTrue(graph.incoming(badParam.parameters().getFirst(), Relation.DFG_ARGUMENT).isEmpty());
                    final var errors = DiagnosticCollector.collect(graph);
                    if (level == DiagnosticLevel.OFF) assertTrue(errors.isEmpty());
                    else assertEquals(List.of(DiagnosticCodes.INVALID_FUNCTION_RESULT, DiagnosticCodes.INVALID_FUNCTION_PARAMETER),
                        errors.stream().map(Diagnostic::code).toList());
                }
            }
        }
    }

    @Test
    void earlierPrototypeRemainsTheExactTargetWithoutInventingLaterBodyFlow() throws Exception {
        final String source = "struct S; int f(S); struct S {}; int early(S s){return f(s);} "
            + "int f(S s){return 7;} int late(S s){return f(s);}";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                final var occurrences = ((TranslationUnit) graph.root()).functions().stream().filter(f -> f.name().equals("f")).toList();
                final var early = assertInstanceOf(NamedCall.class, CppFunctionTypeTest.returned(function(graph, "early")));
                final var late = assertInstanceOf(NamedCall.class, CppFunctionTypeTest.returned(function(graph, "late")));
                assertEquals(List.of(occurrences.getFirst()), targets(graph, early, Relation.CALLS));
                assertEquals(List.of(occurrences.getLast()), targets(graph, late, Relation.CALLS));
                assertTrue(graph.incoming(early, Relation.DFG_RETURN).isEmpty());
                assertFalse(graph.incoming(late, Relation.DFG_RETURN).isEmpty());
            }
        }
    }

    @Test
    void independentProductsPreserveInvalidityWithoutNewPrerequisites() throws Exception {
        final String source = "struct S; S bad(){return 0;} struct S {}; int run(){bad(); return 1;}";
        final var typed = Set.of(AnalysisResult.HAS_TYPE, AnalysisResult.CALLS, AnalysisResult.DFG,
            AnalysisResult.DECLARATION_ENTITIES, AnalysisResult.DEFAULT_ARGUMENTS);
        for (final var product : AnalysisResult.values()) {
            for (final var level : List.of(DiagnosticLevel.INFO, DiagnosticLevel.OFF)) {
                try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).analysis(product).diagnosticLevel(level).build())) {
                    for (final var graph : variants(parser.parse(source))) {
                        final var bad = function(graph, "bad");
                        assertEquals(typed.contains(product), graph.property(bad, Properties.INVALID_FUNCTION_TYPE).orElse(false), product.name());
                        assertTrue(targets(graph, bad, Relation.HAS_FUNCTION_TYPE).isEmpty());
                        final var call = graph.treeNodes().stream().filter(NamedCall.class::isInstance).findFirst().orElseThrow();
                        assertTrue(targets(graph, call, Relation.CALLS).isEmpty());
                        assertTrue(graph.incoming(call, Relation.DFG_RETURN).isEmpty());
                        assertEquals(typed.contains(product) && level == DiagnosticLevel.INFO ? 1 : 0, DiagnosticCollector.collect(graph).size(), product.name());
                    }
                }
            }
        }
    }

    private static Function anyFunction(final Graph graph, final String name) {
        return graph.treeNodes().stream().filter(Function.class::isInstance).map(Function.class::cast)
            .filter(f -> f.name().equals(name)).findFirst().orElseThrow();
    }

    private static List<Graph> variants(final Graph graph) throws Exception {
        return List.of(graph, CppFunctionTypeTest.roundTrip(graph));
    }

    private static void assertInvalid(final Graph graph, final Function function) {
        assertEquals(Boolean.TRUE, graph.property(function, Properties.INVALID_FUNCTION_TYPE).orElseThrow());
        assertTrue(targets(graph, function, Relation.HAS_TYPE).isEmpty());
        assertTrue(targets(graph, function, Relation.HAS_FUNCTION_TYPE).isEmpty());
        assertTrue(graph.functionType(function).isEmpty());
    }
}
