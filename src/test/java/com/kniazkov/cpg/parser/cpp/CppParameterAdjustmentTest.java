/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.analysis.DiagnosticCodes;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.TranslationUnitOptions;
import com.kniazkov.cpg.parser.cpp.CppTargetDataModel;
import com.kniazkov.cpg.tree.*;
import com.kniazkov.cpg.tree.cpp.Sizeof;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CppParameterAdjustmentTest {
    @Test
    void exactIssueFixtureKeepsWrittenArrayAndConstObjectButInternsOneSignature() throws Exception {
        final String input = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/functions/parameter-adjustment.cpp"));
        assertEquals("int f(int a[3], const int b); int f(int *a, int b);\n", input);
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(input);
            for (final var graph : List.of(raw, CppFunctionTypeTest.roundTrip(raw))) {
                final var functions = ((TranslationUnit) graph.root()).functions();
                final var first = functions.getFirst();
                final var second = functions.getLast();
                assertNotSame(first, second);
                assertTrue(first.bodyOptional().isEmpty());
                assertTrue(second.bodyOptional().isEmpty());
                final var a = first.parameters().getFirst();
                final var b = first.parameters().getLast();
                final var written = graph.parameterWrittenType(a).orElseThrow();
                final var actual = type(graph, a);
                assertEquals("int a[3]", text(input, a));
                assertEquals("const int b", text(input, b));
                assertEquals("[3]", text(input, a.declarator().orElseThrow().arrays().getFirst()));
                assertEquals(BigInteger.valueOf(3), written.arrayBound().orElseThrow());
                assertEquals(ComputedType.Kind.ARRAY, written.kind());
                assertEquals(ComputedType.Kind.POINTER, actual.kind());
                assertSame(written, target(graph, a, Relation.HAS_WRITTEN_TYPE));
                assertSame(element(graph, written), element(graph, actual));
                assertSame(actual, type(graph, second.parameters().getFirst()));
                assertEquals(CvQualifiers.CONST, type(graph, b).qualifiers());
                assertSame(type(graph, b), graph.parameterWrittenType(b).orElseThrow());
                assertTrue(targets(graph, b, Relation.HAS_WRITTEN_TYPE).isEmpty());
                assertEquals(CvQualifiers.NONE, type(graph, second.parameters().getLast()).qualifiers());
                assertNotSame(type(graph, b), type(graph, second.parameters().getLast()));
                assertSame(graph.functionType(first).orElseThrow(), graph.functionType(second).orElseThrow());
                final var signature = CppFunctionTypeTest.signature(graph, first);
                assertEquals(List.of(actual, type(graph, second.parameters().getLast())), signature.parameters());
                assertSame(type(graph, first), signature.result());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void multidimensionalArraysQualifiedAliasesAndPointerCvRetainEveryInnerDimension() throws Exception {
        final String input = "typedef int Grid[3][4]; int m(int a[3][4]); int ptr(int (*a)[4]); "
            + "int alias(Grid a); int unsized(int a[][4]); int different(int a[3][5]); "
            + "int qualified(const Grid a); int explicitConst(const int a[3][4]); "
            + "int top(int *const p); int plain(int *p); int pointee(const int *p); "
            + "int reg(register int value); int bare(int value);";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(input);
            for (final var graph : List.of(original, CppFunctionTypeTest.roundTrip(original))) {
                final var m = function(graph, "m");
                final var param = m.parameters().getFirst();
                final var raw = graph.parameterWrittenType(param).orElseThrow();
                final var actual = type(graph, param);
                assertEquals(ComputedType.Kind.ARRAY, raw.kind());
                assertEquals(BigInteger.valueOf(3), raw.arrayBound().orElseThrow());
                final var inner = element(graph, raw);
                assertEquals(ComputedType.Kind.ARRAY, inner.kind());
                assertEquals(BigInteger.valueOf(4), inner.arrayBound().orElseThrow());
                assertEquals(ComputedType.Kind.POINTER, actual.kind());
                assertSame(inner, element(graph, actual));
                assertEquals(ComputedType.Kind.INT, element(graph, inner).kind());
                assertEquals("[3]", text(input, param.declarator().orElseThrow().arrays().getFirst()));
                assertEquals("[4]", text(input, param.declarator().orElseThrow().arrays().getLast()));
                for (final String name : List.of("ptr", "alias", "unsized")) {
                    assertSame(graph.functionType(m).orElseThrow(), graph.functionType(function(graph, name)).orElseThrow(), name);
                }
                assertSame(raw, graph.parameterWrittenType(function(graph, "alias").parameters().getFirst()).orElseThrow());
                final var omitted = graph.parameterWrittenType(function(graph, "unsized").parameters().getFirst()).orElseThrow();
                assertEquals(ComputedType.Kind.ARRAY, omitted.kind());
                assertTrue(omitted.arrayBound().isEmpty());
                assertSame(inner, element(graph, omitted));
                assertNotSame(graph.functionType(m).orElseThrow(), graph.functionType(function(graph, "different")).orElseThrow());
                final var cvAlias = function(graph, "qualified");
                final var cvActual = type(graph, cvAlias.parameters().getFirst());
                final var cvWritten = graph.parameterWrittenType(cvAlias.parameters().getFirst()).orElseThrow();
                assertEquals(CvQualifiers.NONE, cvActual.qualifiers());
                assertEquals(CvQualifiers.NONE, cvWritten.qualifiers());
                assertEquals(CvQualifiers.CONST, element(graph, element(graph, cvWritten)).qualifiers());
                assertSame(element(graph, cvWritten), element(graph, cvActual));
                assertSame(graph.functionType(cvAlias).orElseThrow(), graph.functionType(function(graph, "explicitConst")).orElseThrow());
                assertNotSame(graph.functionType(m).orElseThrow(), graph.functionType(cvAlias).orElseThrow());

                final var top = function(graph, "top");
                final var plain = function(graph, "plain");
                final var pointee = function(graph, "pointee");
                assertEquals(CvQualifiers.CONST, type(graph, top.parameters().getFirst()).qualifiers());
                assertSame(type(graph, top.parameters().getFirst()), graph.parameterWrittenType(top.parameters().getFirst()).orElseThrow());
                assertEquals(CvQualifiers.NONE, element(graph, type(graph, top.parameters().getFirst())).qualifiers());
                assertSame(graph.functionType(top).orElseThrow(), graph.functionType(plain).orElseThrow());
                assertNotSame(graph.functionType(top).orElseThrow(), graph.functionType(pointee).orElseThrow());
                assertEquals(CvQualifiers.CONST, element(graph, type(graph, pointee.parameters().getFirst())).qualifiers());
                final var reg = function(graph, "reg");
                final var bare = function(graph, "bare");
                assertEquals(StorageClass.REGISTER, reg.parameters().getFirst().storageClass().orElseThrow());
                assertSame(graph.functionType(reg).orElseThrow(), graph.functionType(bare).orElseThrow());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void functionParametersAndExplicitFunctionPointersShareIdentityIncludingNestedCvAdjustment() throws Exception {
        final String source = "void direct(int cb(int)); void pointer(int (*cb)(int)); "
            + "void different(int cb(double)); void cv(void(*)(const int)); void clean(void(*)(int)); "
            + "void top(void(*const p)(int)); void variadic(void(*p)(...));";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw, CppFunctionTypeTest.roundTrip(raw))) {
                final var direct = function(graph, "direct");
                final var pointer = function(graph, "pointer");
                final var directParameter = direct.parameters().getFirst();
                final var pointerParameter = pointer.parameters().getFirst();
                final var written = graph.parameterWrittenType(directParameter).orElseThrow();
                final var actual = type(graph, directParameter);
                assertEquals("int cb(int)", text(source, directParameter));
                assertEquals("int (*cb)(int)", text(source, pointerParameter));
                assertEquals(ComputedType.Kind.FUNCTION, written.kind());
                assertEquals(ComputedType.Kind.POINTER, actual.kind());
                assertSame(written, element(graph, actual));
                assertSame(actual, type(graph, pointerParameter));
                assertSame(actual, graph.parameterWrittenType(pointerParameter).orElseThrow());
                assertSame(graph.functionType(direct).orElseThrow(), graph.functionType(pointer).orElseThrow());
                final var signature = graph.functionSignature(written).orElseThrow();
                assertEquals(ComputedType.Kind.INT, signature.result().kind());
                assertEquals(List.of(signature.result()), signature.parameters());
                assertNotSame(graph.functionType(direct).orElseThrow(), graph.functionType(function(graph, "different")).orElseThrow());

                final var cv = function(graph, "cv");
                final var clean = function(graph, "clean");
                final var top = function(graph, "top");
                final var cb = cv.parameters().getFirst();
                assertEquals("void(*)(const int)", text(source, cb));
                final var clause = assertInstanceOf(FunctionSuffix.class, cb.declarator().orElseThrow().modifiers().getFirst());
                final var nested = clause.parameters().getFirst();
                assertEquals("const int", text(source, nested));
                assertEquals(CvQualifiers.CONST, type(graph, nested).qualifiers());
                final var nestedSignature = graph.functionSignature(element(graph, type(graph, cb))).orElseThrow();
                assertEquals(ComputedType.Kind.VOID, nestedSignature.result().kind());
                assertEquals(CvQualifiers.NONE, nestedSignature.parameters().getFirst().qualifiers());
                assertSame(type(graph, cb), type(graph, clean.parameters().getFirst()));
                assertSame(graph.functionType(cv).orElseThrow(), graph.functionType(clean).orElseThrow());
                assertSame(graph.functionType(cv).orElseThrow(), graph.functionType(top).orElseThrow());
                assertEquals(CvQualifiers.CONST, type(graph, top.parameters().getFirst()).qualifiers());
                assertTrue(graph.functionType(function(graph, "variadic")).isEmpty());
                assertTrue(targets(graph, function(graph, "variadic").parameters().getFirst(), Relation.HAS_TYPE).isEmpty());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void actualParameterStorageAndSizeofArePointersWhileExactCallsUseNormalizedSignature() throws Exception {
        final String text = "int f(int a[3], const int b); int f(int *a, int b){return b;} "
            + "int exact(int a[3],const int b){a;return b;} "
            + "int run(){int v;int *p=&v;int arr[3];exact(arr,1);f(p,1);return exact(p,1);} "
            + "int bytes(int a[3]){a;return sizeof(a);} "
            + "int callback(int cb(int)){cb;cb(2);return sizeof(cb);}";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var model : List.of(CppTargetDataModel.ILP32, CppTargetDataModel.LP64)) {
                final var original = parser.parse(new StringSource("adjust.cpp", text), TranslationUnitOptions.DEFAULT.withCppDataModel(model));
                for (final var graph : List.of(original, CppFunctionTypeTest.roundTrip(original))) {
                    final var protos = ((TranslationUnit) graph.root()).functions().stream().filter(n -> n.name().equals("f")).toList();
                    assertEquals(2, protos.size());
                    assertTrue(protos.getFirst().bodyOptional().isEmpty());
                    assertTrue(protos.getLast().bodyOptional().isPresent());
                    assertSame(graph.functionType(protos.getFirst()).orElseThrow(), graph.functionType(protos.getLast()).orElseThrow());
                    final var exact = function(graph, "exact");
                    final var run = function(graph, "run");
                    final var calls = run.body().statements().stream().filter(ExpressionStatement.class::isInstance)
                        .map(ExpressionStatement.class::cast).map(n -> n.expression().orElseThrow()).map(NamedCall.class::cast).toList();
                    assertEquals(List.of("exact", "f"), calls.stream().map(NamedCall::name).toList());
                    assertTrue(targets(graph, calls.getFirst(), Relation.CALLS).isEmpty()); // Array argument decay is a separate proof.
                    assertEquals(protos,graph.callLookup(calls.getLast()).orElseThrow().candidates());
                    assertEquals(List.of(protos.getLast()),targets(graph,calls.getLast(),Relation.CALLS));
                    assertSame(type(graph,protos.getLast()),type(graph,calls.getLast())); // Actual pointer argument; no decay is inferred.
                    final var call = assertInstanceOf(NamedCall.class, CppFunctionTypeTest.returned(run));
                    assertEquals("exact", call.name());
                    assertEquals(List.of(exact), targets(graph, call, Relation.CALLS));
                    assertSame(type(graph, exact), type(graph, call)); // Top-level const on b did not conceal an exact argument match.
                    for (final String name : List.of("bytes", "callback")) {
                        final var function = function(graph, name);
                        final var param = function.parameters().getFirst();
                        final var actual = type(graph, param);
                        assertEquals(ComputedType.Kind.POINTER, actual.kind());
                        final var read = assertInstanceOf(Variable.class,
                            assertInstanceOf(ExpressionStatement.class, function.body().statements().getFirst()).expression().orElseThrow());
                        assertSame(actual, type(graph, read));
                        assertEquals(List.of(param), targets(graph, read, Relation.REFERS_TO));
                        assertEquals(Set.of(param), graph.incoming(read, Relation.DFG_READ));
                        final var query = assertInstanceOf(Sizeof.class, CppFunctionTypeTest.returned(function));
                        final var unevaluated = assertInstanceOf(Grouping.class, query.expression().orElseThrow()).expression();
                        assertSame(actual, type(graph, unevaluated));
                        assertEquals(BigInteger.valueOf(model.pointerBits()/model.charBits()),
                            graph.property(query, Properties.UNSIGNED_CONSTANT_VALUE).orElseThrow());
                        assertTrue(graph.incoming(unevaluated, Relation.DFG_READ).isEmpty());
                    }
                    final var callbackCall = assertInstanceOf(NamedCall.class, assertInstanceOf(ExpressionStatement.class,
                        function(graph, "callback").body().statements().get(1)).expression().orElseThrow());
                    assertEquals("cb", callbackCall.name());
                    assertTrue(targets(graph, callbackCall, Relation.CALLS).isEmpty());
                    final var callbackParam = function(graph, "callback").parameters().getFirst();
                    assertEquals(List.of(callbackParam), targets(graph, callbackCall, Relation.REFERS_TO));
                    final var signature = graph.functionSignature(element(graph,type(graph,callbackParam))).orElseThrow();
                    assertSame(signature.result(), type(graph,callbackCall));
                    assertTrue(callbackCall.arguments().stream().allMatch(arg -> targets(graph,arg,Relation.DFG_ARGUMENT).isEmpty()));
                    assertTrue(graph.incoming(callbackCall, Relation.DFG_RETURN).isEmpty());
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
    }

    @Test
    void invalidAndUnprovedBoundsAreNotTreatedAsOmittedOrAdjusted() throws Exception {
        final String source = "int n;int bad(int a[0]);int unknown(int a[n]);int incomplete(int a[3][]);int tail(int a[]);";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw, CppFunctionTypeTest.roundTrip(raw))) {
                for (final String name : List.of("bad", "unknown", "incomplete")) {
                    final var function = function(graph, name);
                    assertTrue(graph.functionType(function).isEmpty(), name);
                    assertTrue(graph.parameterWrittenType(function.parameters().getFirst()).isEmpty(), name);
                    assertTrue(targets(graph, function.parameters().getFirst(), Relation.HAS_TYPE).isEmpty(), name);
                }
                final var diagnostics = DiagnosticCollector.collect(graph);
                assertEquals(List.of(DiagnosticCodes.INVALID_ARRAY_BOUND, DiagnosticCodes.INVALID_ARRAY_ELEMENT),
                    diagnostics.stream().map(Diagnostic::code).toList());
                assertEquals("0", text(source, diagnostics.getFirst()));
                assertEquals("[3]", text(source, diagnostics.getLast()));
                final var tail = function(graph, "tail");
                assertEquals(ComputedType.Kind.POINTER, type(graph, tail.parameters().getFirst()).kind());
                assertTrue(graph.parameterWrittenType(tail.parameters().getFirst()).orElseThrow().arrayBound().isEmpty());
                assertTrue(graph.functionType(tail).isPresent());
            }
        }
    }

    @Test
    void parallelUnitsShareAdjustedPointerIdentityOnlyForCompatibleModels() throws Exception {
        final var source = new StringSource("models.cpp", "int f(int a[3]); int g(int*); void cb(int fn(int));");
        final var models = List.of(CppTargetDataModel.ILP32, CppTargetDataModel.LP64, CppTargetDataModel.ILP32);
        try (var parser = new Parser(com.kniazkov.cpg.parser.ParserConfiguration.builder(Language.CPP03)
            .maxWorkers(2).build())) {
            final var raw = parser.parseProjectUnits(models.stream().map(model -> new Parser.ProjectInput(source,
                TranslationUnitOptions.DEFAULT.withCppDataModel(model))).toList());
            for (final var graph : List.of(raw, CppFunctionTypeTest.roundTrip(raw))) {
                final var units = assertInstanceOf(Project.class, graph.root()).translationUnits();
                final var adjusted = units.stream().map(unit -> type(graph, unit.functions().getFirst().parameters().getFirst())).toList();
                final var callback = units.stream().map(unit -> type(graph, unit.functions().getLast().parameters().getFirst())).toList();
                for (int index=0; index < units.size(); index++) {
                    final var functions = units.get(index).functions();
                    assertSame(adjusted.get(index), type(graph, functions.get(1).parameters().getFirst()));
                    assertSame(graph.functionType(functions.getFirst()).orElseThrow(), graph.functionType(functions.get(1)).orElseThrow());
                }
                assertSame(adjusted.getFirst(), adjusted.getLast());
                assertNotSame(adjusted.getFirst(), adjusted.get(1));
                assertSame(callback.getFirst(), callback.getLast());
                assertNotSame(callback.getFirst(), callback.get(1));
                assertSame(element(graph, callback.getFirst()), element(graph, callback.get(1)));
            }
        }
    }

    @Test
    void historicalParameterTypeRemainsWrittenTypeWithoutInventingNewFacts() throws Exception {
        final var parameter = new Parameter(null, "int", "int", "a");
        final var function = new Function(null, "old", "int", List.of(parameter), false, null);
        final var integer = new ComputedType(ComputedType.Kind.INT);
        final var legacy = Graph.builder().setRoot(function).addEdge(parameter, integer, Relation.HAS_TYPE).create();
        final var graph = CppFunctionTypeTest.roundTrip(legacy);
        final var copied = assertInstanceOf(Function.class, graph.root()).parameters().getFirst();
        assertSame(type(graph, copied), graph.parameterWrittenType(copied).orElseThrow());
        assertTrue(targets(graph, copied, Relation.HAS_WRITTEN_TYPE).isEmpty());
        final var corrupted = legacy.edit().addEdge(parameter, new ComputedType(ComputedType.Kind.ARRAY, CvQualifiers.NONE, BigInteger.TWO),
            Relation.HAS_WRITTEN_TYPE).create();
        assertTrue(corrupted.parameterWrittenType(parameter).isEmpty());
    }

    static Function function(final Graph graph, final String name) { return CppFunctionTypeTest.function(graph, name); }
    static String text(final String source, final Node node) { return CppFunctionTypeTest.text(source, node); }
    static Node target(final Graph graph, final Node node, final Relation relation) {
        return CppFunctionTypeTest.target(graph, node, relation);
    }
    static List<Node> targets(final Graph graph, final Node node, final Relation relation) {
        return CppFunctionTypeTest.targets(graph, node, relation);
    }
    static ComputedType type(final Graph graph, final Node node) {
        return assertInstanceOf(ComputedType.class, target(graph, node, Relation.HAS_TYPE));
    }
    static ComputedType element(final Graph graph, final ComputedType type) {
        return assertInstanceOf(ComputedType.class, target(graph, type, Relation.TYPE_ELEMENT));
    }
}
