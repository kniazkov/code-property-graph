/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;
import static com.kniazkov.cpg.parser.cpp.CppParameterAdjustmentTest.*;
import static com.kniazkov.cpg.parser.cpp.CppFunctionPointerObjectTest.object;

import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.*;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppFunctionResultRestrictionsTest {
    @Test
    void exactIssueRejectsDirectArrayResultButPreservesPointerAndTail() throws Exception {
        final String source = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/functions/function-result-restrictions.cpp"));
        assertEquals("int (*good())[3]; int bad()[3]; int tail();\n", source);
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw, CppFunctionTypeTest.roundTrip(raw))) {
                final var good = function(graph, "good");
                final var result = type(graph, good);
                assertEquals(ComputedType.Kind.POINTER, result.kind());
                final var array = element(graph, result);
                assertEquals(ComputedType.Kind.ARRAY, array.kind());
                assertEquals(BigInteger.valueOf(3), array.arrayBound().orElseThrow());
                assertEquals(ComputedType.Kind.INT, element(graph, array).kind());
                assertSame(result, graph.functionSignature(graph.functionType(good).orElseThrow()).orElseThrow().result());
                assertEquals("(*good())[3]", text(source, good.declarator().orElseThrow()));
                final var bad = function(graph, "bad");
                assertEquals("bad()[3]", text(source, bad.declarator().orElseThrow()));
                assertInvalid(graph, bad);
                final var diagnostic = DiagnosticCollector.collect(graph).getFirst();
                assertEquals(1, DiagnosticCollector.collect(graph).size());
                assertEquals("type.invalidFunctionResult", diagnostic.code());
                assertEquals(List.of("ARRAY_RESULT"), diagnostic.parameters());
                assertEquals("[3]", text(source, diagnostic));
                assertTrue(targets(graph, bad, Relation.HAS_DIAGNOSTIC).contains(diagnostic));
                final var tail = function(graph, "tail");
                assertSame(element(graph, array), type(graph, tail));
                assertSame(type(graph, tail), graph.functionSignature(graph.functionType(tail).orElseThrow()).orElseThrow().result());
            }
        }
    }

    @Test
    void aliasesAndWrappedFunctionOrArrayResultsRemainDistinctAndCanonical() throws Exception {
        final String source = "typedef int A[3]; A *aliasPointer(); A &aliasReference(); A badAlias(); "
            + "int (*p())[3]; int (*p())[3]{return 0;} int (&r())[3]; "
            + "int (*factory())(int); int (&refFactory())(int); int (*arr[2])(int); int badArray[2](int);";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw, CppFunctionTypeTest.roundTrip(raw))) {
                final var array = type(graph, object(graph, "A"));
                final var p = ((TranslationUnit) graph.root()).functions().stream().filter(f -> f.name().equals("p")).toList();
                assertEquals(2, p.size());
                assertNotSame(p.getFirst(), p.getLast());
                assertTrue(p.getFirst().bodyOptional().isEmpty());
                assertTrue(p.getLast().bodyOptional().isPresent());
                final var pointer = type(graph, p.getFirst());
                assertSame(pointer, type(graph, p.getLast()));
                assertSame(pointer, type(graph, function(graph, "aliasPointer")));
                assertSame(array, element(graph, pointer));
                assertSame(graph.functionType(p.getFirst()).orElseThrow(), graph.functionType(p.getLast()).orElseThrow());
                final var ref = type(graph, function(graph, "r"));
                assertEquals(ComputedType.Kind.REFERENCE, ref.kind());
                assertSame(array, element(graph, ref));
                assertSame(ref, type(graph, function(graph, "aliasReference")));
                assertInvalid(graph, function(graph, "badAlias"));
                final var factory = type(graph, function(graph, "factory"));
                final var refFactory = type(graph, function(graph, "refFactory"));
                assertEquals(ComputedType.Kind.POINTER, factory.kind());
                assertEquals(ComputedType.Kind.REFERENCE, refFactory.kind());
                final var inner = element(graph, factory);
                assertSame(inner, element(graph, refFactory));
                assertEquals(ComputedType.Kind.FUNCTION, inner.kind());
                final var arr = type(graph, object(graph, "arr"));
                assertEquals(BigInteger.TWO, arr.arrayBound().orElseThrow());
                assertSame(factory, element(graph, arr));
                final var badArray = object(graph, "badArray");
                assertTrue(targets(graph, badArray, Relation.HAS_TYPE).isEmpty());
                final var errors = DiagnosticCollector.collect(graph);
                assertEquals(List.of("type.invalidFunctionResult", "type.invalidArrayElement"), errors.stream().map(Diagnostic::code).toList());
                assertEquals(List.of(List.of("ARRAY_RESULT"), List.of("FUNCTION_ELEMENT")), errors.stream().map(Diagnostic::parameters).toList());
                assertEquals(List.of("A", "[2]"), errors.stream().map(n -> text(source, n)).toList());
            }
        }
    }

    @Test
    void omittedResultArrayBoundIsAProvedIncompleteArrayNotAnUnknownExpression() throws Exception {
        final String source = "typedef int A[]; A badAlias(); int badOmitted()[]; A *aliasPointer(); "
            + "int (*pointer())[]; int (&reference())[]; int (*unknown())[N];";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw, CppFunctionTypeTest.roundTrip(raw))) {
                final var array = type(graph, object(graph,"A"));
                assertEquals(ComputedType.Kind.ARRAY, array.kind());
                assertTrue(array.arrayBound().isEmpty());
                assertInvalid(graph, function(graph,"badAlias"));
                assertInvalid(graph, function(graph,"badOmitted"));
                final var pointer = type(graph, function(graph,"pointer"));
                assertEquals(ComputedType.Kind.POINTER, pointer.kind());
                assertSame(pointer, type(graph, function(graph,"aliasPointer")));
                assertSame(array, element(graph,pointer));
                final var reference = type(graph, function(graph,"reference"));
                assertEquals(ComputedType.Kind.REFERENCE, reference.kind());
                assertSame(array, element(graph,reference));
                final var unknown = function(graph,"unknown");
                assertTrue(targets(graph,unknown,Relation.HAS_TYPE).isEmpty());
                assertTrue(graph.property(unknown,Properties.INVALID_FUNCTION_TYPE).isEmpty());
                final var errors = DiagnosticCollector.collect(graph);
                assertEquals(List.of("type.invalidFunctionResult","type.invalidFunctionResult"), errors.stream().map(Diagnostic::code).toList());
                assertEquals(List.of("A","[]"), errors.stream().map(n -> text(source,n)).toList());
            }
        }
    }

    @Test
    void nestedForbiddenResultsAndArraysUseExactOffendingSuffixButUnknownShapesStayUnknown() throws Exception {
        final String source = "int directFunction()(int); int (*nestedBad())()[3]; int (*badPointer)()[3]; "
            + "int (*nestedArray)[2](int); int (*unknown())(Missing); int unknownBound()[N]; "
            + "int unknownArray[2](Missing); Unknown missing(); int tail();";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw, CppFunctionTypeTest.roundTrip(raw))) {
                assertInvalid(graph, function(graph, "directFunction"));
                assertInvalid(graph, function(graph, "nestedBad"));
                for (final String name : List.of("badPointer", "nestedArray", "unknownArray")) {
                    assertTrue(targets(graph, object(graph, name), Relation.HAS_TYPE).isEmpty());
                }
                for (final String name : List.of("unknown", "unknownBound", "missing")) {
                    final var fn = function(graph, name);
                    assertTrue(targets(graph, fn, Relation.HAS_TYPE).isEmpty());
                    assertTrue(graph.functionType(fn).isEmpty());
                    assertTrue(graph.property(fn, Properties.INVALID_FUNCTION_TYPE).isEmpty());
                }
                final var errors = DiagnosticCollector.collect(graph);
                assertEquals(List.of("type.invalidFunctionResult","type.invalidFunctionResult","type.invalidFunctionResult","type.invalidArrayElement"),
                    errors.stream().map(Diagnostic::code).toList());
                assertEquals(List.of(List.of("FUNCTION_RESULT"),List.of("ARRAY_RESULT"),List.of("ARRAY_RESULT"),List.of("FUNCTION_ELEMENT")),
                    errors.stream().map(Diagnostic::parameters).toList());
                assertEquals(List.of("(int)", "[3]", "[3]", "[2]"), errors.stream().map(n -> text(source, n)).toList());
                assertEquals(ComputedType.Kind.INT, type(graph, function(graph, "tail")).kind());
            }
        }
    }

    @Test
    void ellipsisProvesForbiddenFunctionLayerWithoutInventingFixedVariadicType() throws Exception {
        final String source = "int badArray[2](...); int badResult()(...); int (*validPointer)(...); int tail();";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw, CppFunctionTypeTest.roundTrip(raw))) {
                assertInvalid(graph, function(graph, "badResult"));
                assertTrue(targets(graph, object(graph, "badArray"), Relation.HAS_TYPE).isEmpty());
                assertTrue(targets(graph, object(graph, "validPointer"), Relation.HAS_TYPE).isEmpty());
                final var errors = DiagnosticCollector.collect(graph);
                assertEquals(List.of("type.invalidArrayElement", "type.invalidFunctionResult"), errors.stream().map(Diagnostic::code).toList());
                assertEquals(List.of(List.of("FUNCTION_ELEMENT"), List.of("FUNCTION_RESULT")), errors.stream().map(Diagnostic::parameters).toList());
                assertEquals(List.of("[2]", "(...)"), errors.stream().map(n -> text(source,n)).toList());
                assertEquals(ComputedType.Kind.INT, type(graph, function(graph,"tail")).kind());
            }
        }
    }

    @Test
    void invalidCallableCannotBecomeATargetEvenWhenDiagnosticsAreDisabled() throws Exception {
        final String source = "int (*good())[3]; int bad()[3]; int badZero()[0]; Unknown missing(); "
            + "int tail(); int run(){good(); bad(); badZero(); missing(); return tail();}";
        for (final var level : List.of(com.kniazkov.cpg.parser.DiagnosticLevel.INFO, com.kniazkov.cpg.parser.DiagnosticLevel.OFF)) {
            try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).diagnosticLevel(level).build())) {
                final var raw = parser.parse(source);
                for (final var graph : List.of(raw, CppFunctionTypeTest.roundTrip(raw))) {
                    final var run = function(graph, "run");
                    final var calls = run.body().statements().stream().filter(ExpressionStatement.class::isInstance)
                        .map(ExpressionStatement.class::cast).map(s -> assertInstanceOf(NamedCall.class, s.expression().orElseThrow())).toList();
                    assertEquals(List.of("good", "bad", "badZero", "missing"), calls.stream().map(NamedCall::name).toList());
                    assertEquals(List.of(function(graph, "good")), targets(graph, calls.getFirst(), Relation.CALLS));
                    assertSame(type(graph, function(graph, "good")), type(graph, calls.getFirst()));
                    for (int index : List.of(1, 2)) {
                        assertInvalid(graph, function(graph, calls.get(index).name()));
                        assertTrue(targets(graph, calls.get(index), Relation.CALLS).isEmpty());
                        assertTrue(targets(graph, calls.get(index), Relation.HAS_TYPE).isEmpty());
                    }
                    // Unknown result is distinct from positive invalidity: the
                    // historical exact-name/argument target is not reinterpreted.
                    assertTrue(graph.property(function(graph, "missing"), Properties.INVALID_FUNCTION_TYPE).isEmpty());
                    assertEquals(List.of(function(graph, "missing")), targets(graph, calls.getLast(), Relation.CALLS));
                    assertTrue(targets(graph, calls.getLast(), Relation.HAS_TYPE).isEmpty());
                    final var tail = assertInstanceOf(NamedCall.class, CppFunctionTypeTest.returned(run));
                    assertEquals(List.of(function(graph, "tail")), targets(graph, tail, Relation.CALLS));
                    assertSame(type(graph, function(graph, "tail")), type(graph, tail));
                    final var errors = DiagnosticCollector.collect(graph);
                    if (level == com.kniazkov.cpg.parser.DiagnosticLevel.OFF) assertTrue(errors.isEmpty());
                    else {
                        assertEquals(List.of("type.invalidFunctionResult", "type.invalidArrayBound"), errors.stream().map(Diagnostic::code).toList());
                        assertEquals(List.of("[3]", "0"), errors.stream().map(n -> text(source, n)).toList());
                    }
                }
            }
        }
    }

    private static void assertInvalid(final Graph graph, final Function function) {
        assertEquals(Boolean.TRUE, graph.property(function, Properties.INVALID_FUNCTION_TYPE).orElseThrow());
        assertTrue(targets(graph, function, Relation.HAS_TYPE).isEmpty());
        assertTrue(targets(graph, function, Relation.HAS_FUNCTION_TYPE).isEmpty());
        assertTrue(graph.functionType(function).isEmpty());
    }
}
