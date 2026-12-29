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
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.tree.*;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppComplexFunctionResultTest {
    @Test
    void exactIssueSeparatesReferenceObjectReferenceResultAndNestedFunctionPointer() throws Exception {
        final String source = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/functions/complex-function-results.cpp"));
        assertEquals("int (&ref)(int); int &returns(int); int (*factory())(int);\n", source);
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw, CppFunctionTypeTest.roundTrip(raw))) {
                final var ref = object(graph, "ref");
                final var returns = function(graph, "returns");
                final var factory = function(graph, "factory");
                final var refType = type(graph, ref);
                assertEquals(ComputedType.Kind.REFERENCE, refType.kind());
                final var inner = element(graph, refType);
                final var innerSig = graph.functionSignature(inner).orElseThrow();
                final var integer = innerSig.result();
                assertEquals(ComputedType.Kind.INT, integer.kind());
                assertEquals(List.of(integer), innerSig.parameters());
                assertTrue(graph.functionType(ref).isEmpty());
                final var resultRef = type(graph, returns);
                assertEquals(ComputedType.Kind.REFERENCE, resultRef.kind());
                assertSame(integer, element(graph, resultRef));
                assertNotSame(refType, resultRef);
                final var returnsSig = graph.functionSignature(graph.functionType(returns).orElseThrow()).orElseThrow();
                assertSame(resultRef, returnsSig.result());
                assertEquals(List.of(integer), returnsSig.parameters());
                final var pointer = type(graph, factory);
                assertEquals(ComputedType.Kind.POINTER, pointer.kind());
                assertSame(inner, element(graph, pointer));
                final var factorySig = graph.functionSignature(graph.functionType(factory).orElseThrow()).orElseThrow();
                assertSame(pointer, factorySig.result());
                assertTrue(factorySig.parameters().isEmpty());
                assertNull(returns.returnTypeName());
                assertNull(factory.normalizedReturnType());
                assertEquals("(&ref)(int)", text(source, ref));
                assertEquals("&returns(int)", text(source, returns.declarator().orElseThrow()));
                assertEquals("(*factory())(int)", text(source, factory.declarator().orElseThrow()));
                final var mods = factory.declarator().orElseThrow().modifiers();
                assertEquals(List.of(FunctionSuffix.class, PointerSpecifier.class, FunctionSuffix.class),
                    mods.stream().map(Object::getClass).toList());
                assertSame(factory.suffix().orElseThrow(), mods.getLast());
                assertNotSame(mods.getFirst(), mods.getLast());
                assertEquals(CvQualifiers.NONE, factory.baseQualifiers().orElseThrow());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void aliasesNestedParametersComplexPrototypesAndIndependentModifiersStayCanonical() throws Exception {
        final String source = "int target(int n){return n;} typedef int (&Ref)(int); Ref rf(); "
            + "int (&refFactory())(int); int (&refFactory())(int){return target;} "
            + "int (*factory(int x))(int); int (*factory(int x))(int){return 0;} "
            + "extern int (&r)(int), (*p)(int), *plain; void consume(int (&cb)(int)){cb;} "
            + "void adjusted(int &cb(int)); int (*arrayResult())[3]; "
            + "int read(){r;return 0;} int invoke(){consume(target);return 0;}";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw, CppFunctionTypeTest.roundTrip(raw))) {
                final var target = function(graph, "target");
                final var common = graph.functionType(target).orElseThrow();
                final var ref = type(graph, object(graph, "r"));
                final var pointer = type(graph, object(graph, "p"));
                assertSame(common, element(graph, ref));
                assertSame(common, element(graph, pointer));
                assertSame(ref, type(graph, object(graph, "Ref")));
                assertSame(ref, type(graph, function(graph, "rf")));
                assertNotSame(pointer, type(graph, object(graph, "plain")));
                assertEquals(ComputedType.Kind.INT, element(graph, type(graph, object(graph, "plain"))).kind());
                for (final String name : List.of("factory", "refFactory")) {
                    final var functions = ((TranslationUnit) graph.root()).functions().stream().filter(f -> f.name().equals(name)).toList();
                    assertEquals(2, functions.size());
                    assertNotSame(functions.getFirst(), functions.getLast());
                    assertTrue(functions.getFirst().bodyOptional().isEmpty());
                    assertTrue(functions.getLast().bodyOptional().isPresent());
                    assertSame(graph.functionType(functions.getFirst()).orElseThrow(), graph.functionType(functions.getLast()).orElseThrow());
                    assertSame(name.equals("factory") ? pointer : ref, type(graph, functions.getFirst()));
                }
                final var consume = function(graph, "consume");
                assertSame(ref, type(graph, consume.parameters().getFirst()));
                assertEquals(List.of(ref), graph.functionSignature(graph.functionType(consume).orElseThrow()).orElseThrow().parameters());
                final var refRead = graph.treeNodes().stream().filter(Variable.class::isInstance).map(Variable.class::cast)
                    .filter(v -> v.name().equals("cb")).findFirst().orElseThrow();
                assertEquals(List.of(consume.parameters().getFirst()), targets(graph, refRead, Relation.REFERS_TO));
                assertTrue(targets(graph, refRead, Relation.HAS_TYPE).isEmpty());
                assertTrue(graph.incoming(refRead, Relation.DFG_READ).isEmpty());
                final var call = graph.treeNodes().stream().filter(NamedCall.class::isInstance).map(NamedCall.class::cast)
                    .filter(n -> n.name().equals("consume")).findFirst().orElseThrow();
                assertTrue(targets(graph, call, Relation.CALLS).isEmpty());
                final var adjusted = function(graph, "adjusted");
                final var adjustedType = type(graph, adjusted.parameters().getFirst());
                assertEquals(ComputedType.Kind.POINTER, adjustedType.kind());
                final var adjustedFn = element(graph, adjustedType);
                final var adjustedSig = graph.functionSignature(adjustedFn).orElseThrow();
                assertEquals(ComputedType.Kind.REFERENCE, adjustedSig.result().kind());
                assertEquals(List.of(element(graph, adjustedSig.result())), adjustedSig.parameters());
                assertSame(adjustedFn, graph.parameterWrittenType(adjusted.parameters().getFirst()).orElseThrow());
                final var arrayPointer = type(graph, function(graph, "arrayResult"));
                final var array = element(graph, arrayPointer);
                assertEquals(ComputedType.Kind.POINTER, arrayPointer.kind());
                assertEquals(ComputedType.Kind.ARRAY, array.kind());
                assertEquals(BigInteger.valueOf(3), array.arrayBound().orElseThrow());
                final var use = graph.treeNodes().stream().filter(Variable.class::isInstance).map(Variable.class::cast)
                    .filter(v -> v.name().equals("r")).findFirst().orElseThrow();
                assertEquals(List.of(object(graph, "r")), targets(graph, use, Relation.REFERS_TO));
                assertTrue(targets(graph, use, Relation.HAS_TYPE).isEmpty()); // No reference binding.
                assertTrue(graph.incoming(use, Relation.DFG_READ).isEmpty());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void expandedBaseCvIsNotLostAndReferenceReturningCallDoesNotClaimBinding() throws Exception {
        final String source = "#define BASE const int\nBASE &macro(int); const int &direct(int); "
            + "typedef int I; const I &alias(int); int &mutableResult(int); "
            + "int f(){macro(1);return 0;}";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw, CppFunctionTypeTest.roundTrip(raw))) {
                final var macro = function(graph, "macro");
                final var type = type(graph, macro);
                assertEquals(CvQualifiers.CONST, macro.baseQualifiers().orElseThrow());
                assertEquals(ComputedType.Kind.REFERENCE, type.kind());
                assertEquals(CvQualifiers.CONST, element(graph, type).qualifiers());
                assertSame(type, type(graph, function(graph, "direct")));
                assertSame(type, type(graph, function(graph, "alias")));
                assertNotSame(type, type(graph, function(graph, "mutableResult")));
                assertSame(graph.functionType(macro).orElseThrow(), graph.functionType(function(graph, "direct")).orElseThrow());
                final var call = graph.treeNodes().stream().filter(NamedCall.class::isInstance).map(NamedCall.class::cast)
                    .filter(n -> n.name().equals("macro")).findFirst().orElseThrow();
                assertEquals(List.of(macro), targets(graph, call, Relation.CALLS));
                assertTrue(targets(graph, call, Relation.HAS_TYPE).isEmpty());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void historicalRecursiveJsonWithoutExpandedBaseMetadataRemainsReadableButDoesNotGuessCv() throws Exception {
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var parsed = ((TranslationUnit) parser.parse("int (*factory())(int);").root()).functions().getFirst();
            final var legacy = new Function(null, "factory", null, parsed.declarator().orElseThrow(),
                "int", "int", false, null, NameOrder.ABSENT, null, null, null, null);
            final var graph = CppFunctionTypeTest.roundTrip(com.kniazkov.cpg.graph.Graph.builder().setRoot(legacy).create());
            final var old = assertInstanceOf(Function.class, graph.root());
            assertTrue(old.baseQualifiers().isEmpty());
            assertNull(old.normalizedReturnType());
            final var modifiers = old.declarator().orElseThrow().modifiers();
            assertEquals(List.of(FunctionSuffix.class, PointerSpecifier.class, FunctionSuffix.class),
                modifiers.stream().map(Object::getClass).toList());
            assertSame(old.suffix().orElseThrow(), modifiers.getLast());
            final var builder = (Function.FunctionBuilder) Function.TYPE.builder();
            builder.setName("factory");
            assertTrue(builder.setProperty(Properties.TYPE_NAME, "int"));
            assertTrue(builder.setProperty(Properties.TYPE_SPELLING, "int"));
            assertTrue(builder.setChildren(Identifiers.DECLARATOR, List.of(parsed.declarator().orElseThrow())));
            assertTrue(builder.setProperty(Properties.BASE_CONST, true));
            assertFalse(builder.valid()); // A single flag is not complete expanded base metadata.
            assertTrue(builder.setProperty(Properties.BASE_VOLATILE, false));
            assertTrue(builder.valid());
            try (var workers = java.util.concurrent.Executors.newSingleThreadExecutor()) {
                final var reanalyzed = com.kniazkov.cpg.analysis.GraphPassGroup.run(graph,
                    List.of(new com.kniazkov.cpg.analysis.DeclarationTypePass()), workers);
                assertTrue(targets(reanalyzed, old, Relation.HAS_TYPE).isEmpty());
                assertTrue(reanalyzed.functionType(old).isEmpty());
            }
        }
    }

    @Test
    void importedReferenceSignatureNeedsAnActualReferentEdge() throws Exception {
        final var root = new Function(null, "old", "int", List.of(), false, null);
        final var reference = new ComputedType(ComputedType.Kind.REFERENCE);
        final var integer = new ComputedType(ComputedType.Kind.INT);
        final var functionType = ComputedType.function(0);
        final var incomplete = com.kniazkov.cpg.graph.Graph.builder().setRoot(root)
            .addEdge(root, reference, Relation.HAS_TYPE).addEdge(root, functionType, Relation.HAS_FUNCTION_TYPE)
            .addEdge(functionType, reference, Relation.TYPE_RESULT).create();
        assertTrue(incomplete.functionType(root).isEmpty());
        final var complete = incomplete.edit().addEdge(reference, integer, Relation.TYPE_ELEMENT).create();
        assertSame(reference, complete.functionSignature(complete.functionType(root).orElseThrow()).orElseThrow().result());
        final var copied = CppFunctionTypeTest.roundTrip(complete);
        assertTrue(copied.functionType(copied.root()).isPresent());
        final var corrupt = complete.edit().addEdge(reference, new ComputedType(ComputedType.Kind.VOID), Relation.TYPE_ELEMENT).create();
        assertTrue(corrupt.functionType(root).isEmpty());
    }

    @Test
    void invalidDirectFunctionArrayOrReferenceToVoidLeavesFollowingResultAvailable() throws Exception {
        final String source = "int badArray(int)[2]; int badFunction()(int); void &badVoid(); "
            + "int (*unknown())(Missing); int (&badRefs[2])(int); int (*tail())(int);";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw, CppFunctionTypeTest.roundTrip(raw))) {
                for (final String name : List.of("badArray", "badFunction", "badVoid", "unknown")) {
                    final var function = function(graph, name);
                    assertTrue(graph.functionType(function).isEmpty(), name);
                    assertTrue(targets(graph, function, Relation.HAS_TYPE).isEmpty(), name);
                }
                assertTrue(targets(graph, object(graph, "badRefs"), Relation.HAS_TYPE).isEmpty());
                final var result = type(graph, function(graph, "tail"));
                assertEquals(ComputedType.Kind.FUNCTION, element(graph, result).kind());
                final var errors = DiagnosticCollector.collect(graph);
                assertEquals(List.of("type.invalidFunctionResult", "type.invalidFunctionResult", "type.invalidReferenceDeclarator", "type.invalidArrayElement"),
                    errors.stream().map(Diagnostic::code).toList());
                assertEquals(List.of(List.of("ARRAY_RESULT"), List.of("FUNCTION_RESULT"), List.of("REFERENCE_TO_VOID"), List.of("REFERENCE_ELEMENT")),
                    errors.stream().map(Diagnostic::parameters).toList());
                assertEquals(List.of("[2]", "(int)", "&", "[2]"), errors.stream().map(n -> text(source, n)).toList());
            }
        }
    }
}
