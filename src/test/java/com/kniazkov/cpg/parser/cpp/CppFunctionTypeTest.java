/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.analysis.dataflow.DirectCallFlow;
import com.kniazkov.cpg.graph.FunctionSignature;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.parser.TranslationUnitOptions;
import com.kniazkov.cpg.tree.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CppFunctionTypeTest {
    private static final String EXAMPLE = "int inc(int x) { return x + 1; } int f() { return inc(2); }\n";

    @Test
    void issueExampleProvesResultTypeAndItsDataDependenciesNotTheCalculatedValue() throws Exception {
        final String source = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/functions/function-type.cpp"));
        assertEquals(EXAMPLE, source);
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(new StringSource("function-type.cpp", source));
            for (final var graph : List.of(raw, roundTrip(raw))) {
                final var inc = function(graph, "inc");
                final var f = function(graph, "f");
                final var parameter = inc.parameters().getFirst();
                final var integer = result(graph, inc);
                final var type = graph.functionType(inc).orElseThrow();
                assertEquals(ComputedType.Kind.INT, integer.kind());
                assertEquals(ComputedType.Kind.FUNCTION, type.kind());
                assertNotSame(integer, type);
                assertEquals(new FunctionSignature(integer, List.of(integer)), signature(graph, inc));
                assertSame(integer, target(graph, parameter, Relation.HAS_TYPE));
                assertEquals(1, type.functionParameterCount().orElseThrow());
                final var slot = assertInstanceOf(FunctionTypeParameter.class, target(graph, type, Relation.TYPE_PARAMETER));
                assertEquals(0, slot.position());
                assertSame(integer, target(graph, slot, Relation.TYPE_ELEMENT));
                assertFalse(graph.treeNodes().contains(type));
                assertFalse(graph.treeNodes().contains(slot));
                assertTrue(type.fragment().isEmpty());
                assertTrue(slot.fragment().isEmpty());
                assertTrue(graph.parent(type).isEmpty());
                assertTrue(graph.parent(slot).isEmpty());
                assertEquals("int inc(int x) { return x + 1; }", text(source, inc));
                assertEquals("int x", text(source, parameter));
                assertEquals("inc(int x)", text(source, inc.declarator().orElseThrow()));

                final var call = assertInstanceOf(NamedCall.class, returned(f));
                assertEquals("inc", call.name());
                assertEquals("inc(2)", text(source, call));
                assertEquals(List.of(inc), targets(graph, call, Relation.CALLS));
                assertSame(integer, target(graph, call, Relation.HAS_TYPE));
                assertTrue(graph.functionType(call).isEmpty());
                assertTrue(targets(graph, call, Relation.HAS_FUNCTION_TYPE).isEmpty());
                final var argument = assertInstanceOf(IntegerLiteral.class, call.arguments().getFirst());
                assertEquals(2, argument.value());
                final var addition = assertInstanceOf(Addition.class, returned(inc));
                final var unit = assertInstanceOf(IntegerLiteral.class, addition.right());
                assertEquals(1, unit.value());
                assertSame(parameter, target(graph, addition.left(), Relation.REFERS_TO));
                final var boundary = DirectCallFlow.forCall(graph, f, call).orElseThrow();
                assertEquals(List.of(Set.of(argument)), boundary.arguments());
                assertEquals(Set.of(argument, unit), boundary.resultSources());
                assertFalse(targets(graph, argument, Relation.DFG_ARGUMENT).isEmpty());
                assertFalse(graph.incoming(call, Relation.DFG_RETURN).isEmpty());
                assertTrue(graph.property(call, Properties.CONSTANT_VALUE).isEmpty());
                assertTrue(graph.property(addition, Properties.CONSTANT_VALUE).isEmpty());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void canonicalIdentityPreservesOrderingDuplicatesNamesResultAndRedeclarations() throws Exception {
        final String source = "int first(int a,double b); int same(int x,double y){return x;} "
            + "int swapped(double a,int b); int repeated(int a,int b); int repeats(int x,int y); "
            + "double other(int a,double b); int *pointer(int a,double b); "
            + "void empty(); void writtenVoid(void); "
            + "int prototype(int x); int prototype(int y){return y;} "
            + "int run(){first(1,2.0); return prototype(1);}";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, roundTrip(original))) {
                final var first = function(graph, "first");
                final var same = function(graph, "same");
                final var swapped = function(graph, "swapped");
                final var repeated = function(graph, "repeated");
                final var repeats = function(graph, "repeats");
                final var other = function(graph, "other");
                final var pointer = function(graph, "pointer");
                final var empty = function(graph, "empty");
                final var writtenVoid = function(graph, "writtenVoid");
                final var integer = result(graph, first);
                final var real = assertInstanceOf(ComputedType.class, target(graph, first.parameters().getLast(), Relation.HAS_TYPE));
                assertSame(graph.functionType(first).orElseThrow(), graph.functionType(same).orElseThrow());
                assertEquals(List.of(integer, real), signature(graph, first).parameters());
                assertEquals(List.of(real, integer), signature(graph, swapped).parameters());
                assertNotSame(graph.functionType(first).orElseThrow(), graph.functionType(swapped).orElseThrow());
                assertNotSame(graph.functionType(first).orElseThrow(), graph.functionType(other).orElseThrow());
                assertSame(real, signature(graph, other).result());
                assertEquals(ComputedType.Kind.POINTER, signature(graph, pointer).result().kind());
                assertSame(integer, target(graph, signature(graph, pointer).result(), Relation.TYPE_ELEMENT));
                assertNotSame(graph.functionType(first).orElseThrow(), graph.functionType(pointer).orElseThrow());
                final var repeatType = graph.functionType(repeated).orElseThrow();
                assertSame(repeatType, graph.functionType(repeats).orElseThrow());
                assertEquals(List.of(integer, integer), signature(graph, repeated).parameters());
                final var slots = targets(graph, repeatType, Relation.TYPE_PARAMETER).stream().map(FunctionTypeParameter.class::cast)
                    .sorted(java.util.Comparator.comparingInt(FunctionTypeParameter::position)).toList();
                assertEquals(List.of(0, 1), slots.stream().map(FunctionTypeParameter::position).toList());
                assertNotSame(slots.getFirst(), slots.getLast());
                assertSame(integer, target(graph, slots.getFirst(), Relation.TYPE_ELEMENT));
                assertSame(integer, target(graph, slots.getLast(), Relation.TYPE_ELEMENT));
                assertSame(graph.functionType(empty).orElseThrow(), graph.functionType(writtenVoid).orElseThrow());
                assertEquals(List.of(), signature(graph, empty).parameters());
                assertEquals(0, graph.functionType(empty).orElseThrow().functionParameterCount().orElseThrow());
                assertEquals(List.of(), targets(graph, graph.functionType(empty).orElseThrow(), Relation.TYPE_PARAMETER));
                final var prototypes = ((TranslationUnit) graph.root()).functions().stream().filter(n -> n.name().equals("prototype")).toList();
                assertEquals(2, prototypes.size());
                assertNotSame(prototypes.getFirst(), prototypes.getLast());
                assertTrue(prototypes.getFirst().bodyOptional().isEmpty());
                assertTrue(prototypes.getLast().bodyOptional().isPresent());
                assertSame(graph.functionType(prototypes.getFirst()).orElseThrow(), graph.functionType(prototypes.getLast()).orElseThrow());
                final var run = function(graph, "run");
                final var valid = assertInstanceOf(NamedCall.class,
                    assertInstanceOf(ExpressionStatement.class, run.body().statements().getFirst()).expression().orElseThrow());
                assertEquals(List.of(first), targets(graph, valid, Relation.CALLS));
                assertSame(integer, target(graph, valid, Relation.HAS_TYPE));
                final var call = assertInstanceOf(NamedCall.class, returned(run));
                assertEquals("prototype", call.name());
                // Both actual occurrences remain in lookup. Exact selection
                // now uses their proved entity and the visible definition.
                assertEquals(prototypes,graph.callLookup(call).orElseThrow().candidates());
                assertEquals(List.of(prototypes.getLast()),targets(graph,call,Relation.CALLS));
                assertSame(integer,target(graph,call,Relation.HAS_TYPE));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void sharedPoolUsesActualComponentIdentitiesAcrossUnitsAndTargetProfiles() throws Exception {
        final var source = new StringSource("same.cpp", "class C{}; int f(int,int); int *p(int); C same(C);");
        final var models = List.of(CppTargetDataModel.ILP32, CppTargetDataModel.LP64, CppTargetDataModel.ILP32,
            new CppTargetDataModel(8, 16, 16, 32, 32, true));
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03)
            .analysis(AnalysisResult.HAS_TYPE).maxWorkers(2).build())) {
            final var raw = parser.parseProjectUnits(models.stream().map(model -> new Parser.ProjectInput(source,
                TranslationUnitOptions.DEFAULT.withCppDataModel(model))).toList());
            for (final var graph : List.of(raw, roundTrip(raw))) {
                final var units = assertInstanceOf(Project.class, graph.root()).translationUnits();
                final var f = units.stream().map(unit -> graph.functionType(unit.functions().getFirst()).orElseThrow()).toList();
                final var p = units.stream().map(unit -> graph.functionType(unit.functions().get(1)).orElseThrow()).toList();
                final var c = units.stream().map(unit -> graph.functionType(unit.functions().getLast()).orElseThrow()).toList();
                assertSame(f.get(0), f.get(1)); // Identical integer component representations.
                assertSame(f.get(0), f.get(2));
                assertNotSame(f.get(0), f.get(3));
                assertNotSame(p.get(0), p.get(1)); // Pointer representations differ.
                assertSame(p.get(0), p.get(2));
                assertNotSame(p.get(0), p.get(3));
                assertEquals(4, c.stream().distinct().count()); // Same class spelling in different contexts is not identity.
                for (final var type : f) {
                    final var signature = graph.functionSignature(type).orElseThrow();
                    assertEquals(List.of(signature.result(), signature.result()), signature.parameters());
                    assertEquals(2, targets(graph, type, Relation.TYPE_PARAMETER).size());
                }
                assertTrue(graph.edges(units.getFirst().functions().getFirst()).stream().noneMatch(e -> e.relation() == Relation.CALLS));
            }
        }
    }

    @Test
    void unresolvedAndUnadjustedClausesStayUnknownAndMalformedHeaderDoesNotLoseTail() throws Exception {
        final String source = "typedef void V; typedef int T; int variadic(int,...); int unresolved(Unknown); "
            + "int aliasVoid(V); int cv(const int); int pointerCv(int*const p); const int resultCv(); "
            + "int array(int a[3]); int callback(int g(int)); int reference(int&); int ambiguous(int(T)); "
            + "int (*complex())[3]; int known(int* p); int pointeeCv(const int* p); "
            + "class C{int method() const;}; int bad(void x); int tail();";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw, roundTrip(raw))) {
                for (final String name : List.of("variadic","unresolved","aliasVoid","resultCv","reference")) {
                    final var function = function(graph, name);
                    assertTrue(graph.functionType(function).isEmpty(), name);
                    assertTrue(targets(graph, function, Relation.HAS_FUNCTION_TYPE).isEmpty(), name);
                    assertNotNull(result(graph, function), name);
                }
                final var ambiguous = function(graph,"ambiguous");
                final var parameter = ambiguous.parameters().getFirst();
                assertTrue(parameter.name().isEmpty());
                final var adjustedAmbiguous = signature(graph,ambiguous).parameters().getFirst();
                assertEquals(ComputedType.Kind.POINTER,adjustedAmbiguous.kind());
                final var written = assertInstanceOf(ComputedType.class,target(graph,parameter,Relation.HAS_WRITTEN_TYPE));
                assertEquals(ComputedType.Kind.FUNCTION,written.kind());
                assertSame(written,target(graph,adjustedAmbiguous,Relation.TYPE_ELEMENT));
                assertEquals(ComputedType.Kind.INT,graph.functionSignature(written).orElseThrow().parameters().getFirst().kind());
                final var complex = function(graph, "complex");
                final var complexResult = result(graph, complex);
                assertEquals(ComputedType.Kind.POINTER, complexResult.kind());
                assertEquals(ComputedType.Kind.ARRAY, CppParameterAdjustmentTest.element(graph, complexResult).kind());
                assertSame(complexResult, signature(graph, complex).result());
                final var known = function(graph, "known");
                final var qualified = function(graph, "pointeeCv");
                for (final String adjusted : List.of("pointerCv", "array")) {
                    assertSame(graph.functionType(known).orElseThrow(), graph.functionType(function(graph, adjusted)).orElseThrow());
                }
                final var cv = function(graph, "cv");
                assertEquals(CvQualifiers.CONST, assertInstanceOf(ComputedType.class,
                    target(graph, cv.parameters().getFirst(), Relation.HAS_TYPE)).qualifiers());
                assertEquals(CvQualifiers.NONE, signature(graph, cv).parameters().getFirst().qualifiers());
                final var callback = function(graph, "callback");
                assertEquals(ComputedType.Kind.POINTER, signature(graph, callback).parameters().getFirst().kind());
                assertEquals(ComputedType.Kind.FUNCTION, assertInstanceOf(ComputedType.class,
                    target(graph, signature(graph, callback).parameters().getFirst(), Relation.TYPE_ELEMENT)).kind());
                assertNotSame(graph.functionType(known).orElseThrow(), graph.functionType(qualified).orElseThrow());
                assertEquals(ComputedType.Kind.POINTER, signature(graph, known).parameters().getFirst().kind());
                final var element = assertInstanceOf(ComputedType.class,
                    target(graph, signature(graph, qualified).parameters().getFirst(), Relation.TYPE_ELEMENT));
                assertEquals(CvQualifiers.CONST, element.qualifiers());
                final var method = assertInstanceOf(Function.class, ((TranslationUnit) graph.root()).classes().getFirst().members().getFirst());
                assertTrue(graph.functionType(method).isEmpty());
                assertEquals("syntax.invalidVoidParameter", DiagnosticCollector.collect(graph).getFirst().code());
                assertEquals(1, DiagnosticCollector.collect(graph).size());
                assertEquals("void", text(source, DiagnosticCollector.collect(graph).getFirst()));
                assertEquals(List.of(), signature(graph, function(graph, "tail")).parameters());
            }
        }
    }

    @Test
    void legacyResultAndMalformedImportedSignatureAreNotConfusedWithACompleteFunctionType() throws Exception {
        final var function = new Function(null, "old", "int", List.of(), false, null);
        final var integer = new ComputedType(ComputedType.Kind.INT);
        final var other = new ComputedType(ComputedType.Kind.DOUBLE);
        final Graph legacy = Graph.builder().setRoot(function).addEdge(function, integer, Relation.HAS_TYPE).create();
        for (final var graph : List.of(legacy, roundTrip(legacy))) {
            final var old = assertInstanceOf(Function.class, graph.root());
            assertEquals(ComputedType.Kind.INT, result(graph, old).kind());
            assertTrue(graph.functionType(old).isEmpty());
        }
        final var complete = ComputedType.function(2);
        final var first = new FunctionTypeParameter(0);
        final var second = new FunctionTypeParameter(1);
        // Publish in the reverse edge order; the explicit slot position, not
        // insertion order, is the signature's canonical ordered projection.
        final var valid = legacy.edit().addEdge(function, complete, Relation.HAS_FUNCTION_TYPE)
            .addEdge(complete, integer, Relation.TYPE_RESULT)
            .addEdge(complete, second, Relation.TYPE_PARAMETER).addEdge(second, other, Relation.TYPE_ELEMENT)
            .addEdge(complete, first, Relation.TYPE_PARAMETER).addEdge(first, integer, Relation.TYPE_ELEMENT).create();
        assertEquals(List.of(integer, other), signature(valid, function).parameters());
        final var restored = roundTrip(valid);
        assertEquals(List.of(ComputedType.Kind.INT, ComputedType.Kind.DOUBLE),
            signature(restored, assertInstanceOf(Function.class, restored.root())).parameters().stream().map(ComputedType::kind).toList());

        final var duplicate = new FunctionTypeParameter(0);
        final var malformed = legacy.edit().addEdge(function, complete, Relation.HAS_FUNCTION_TYPE)
            .addEdge(complete, integer, Relation.TYPE_RESULT).addEdge(complete, first, Relation.TYPE_PARAMETER)
            .addEdge(first, integer, Relation.TYPE_ELEMENT).addEdge(complete, duplicate, Relation.TYPE_PARAMETER)
            .addEdge(duplicate, integer, Relation.TYPE_ELEMENT).create();
        assertTrue(malformed.functionType(function).isEmpty());
        assertTrue(malformed.functionSignature(complete).isEmpty());
        final var copiedMalformed = roundTrip(malformed);
        assertTrue(copiedMalformed.functionType(copiedMalformed.root()).isEmpty());
        final var missing = legacy.edit().addEdge(function, complete, Relation.HAS_FUNCTION_TYPE)
            .addEdge(complete, integer, Relation.TYPE_RESULT).create();
        assertTrue(missing.functionType(function).isEmpty());
        final var different = legacy.edit().addEdge(function, ComputedType.function(0), Relation.HAS_FUNCTION_TYPE).create();
        assertTrue(different.functionType(function).isEmpty());
        final var conflict = ComputedType.function(0);
        final var inconsistent = legacy.edit().addEdge(function, conflict, Relation.HAS_FUNCTION_TYPE)
            .addEdge(conflict, other, Relation.TYPE_RESULT).create();
        assertTrue(inconsistent.functionSignature(conflict).isPresent());
        assertTrue(inconsistent.functionType(function).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> ComputedType.function(-1));
        assertThrows(IllegalArgumentException.class, () -> new ComputedType(ComputedType.Kind.FUNCTION));
        assertThrows(IllegalArgumentException.class, () -> new FunctionTypeParameter(-1));
    }

    static Function function(final Graph graph, final String name) {
        return ((TranslationUnit) graph.root()).functions().stream().filter(f -> f.name().equals(name)).findFirst().orElseThrow();
    }

    static FunctionSignature signature(final Graph graph, final Function function) {
        return graph.functionSignature(graph.functionType(function).orElseThrow()).orElseThrow();
    }

    static ComputedType result(final Graph graph, final Function function) {
        return assertInstanceOf(ComputedType.class, target(graph, function, Relation.HAS_TYPE));
    }

    static Expression returned(final Function function) {
        return assertInstanceOf(Return.class, function.body().statements().getLast()).expression().orElseThrow();
    }

    static Node target(final Graph graph, final Node node, final Relation relation) {
        final var targets = targets(graph, node, relation);
        assertEquals(1, targets.size(), relation.name());
        return targets.getFirst();
    }

    static List<Node> targets(final Graph graph, final Node node, final Relation relation) {
        return DirectiveLifecycleChecks.targets(graph, node, relation);
    }

    static Graph roundTrip(final Graph graph) throws Exception {
        return GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph));
    }

    static String text(final String source, final Node node) {
        return CppFunctionSuffixTest.text(source, node);
    }
}
