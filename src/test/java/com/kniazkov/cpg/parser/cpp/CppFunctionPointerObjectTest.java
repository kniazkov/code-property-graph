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
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.*;
import com.kniazkov.cpg.tree.cpp.CppTypeId;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppFunctionPointerObjectTest {
    @Test
    void exactIssueDistinguishesFunctionObjectArrayAndQualifiedPointer() throws Exception {
        final String source = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/functions/function-pointer-objects.cpp"));
        assertEquals("int f(int x); int (*fp)(int); int *g(int); int (*arr[2])(int); int (*const volatile cv)();\n", source);
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, CppFunctionTypeTest.roundTrip(original))) {
                final var f = function(graph, "f");
                final var g = function(graph, "g");
                final var fp = object(graph, "fp");
                final var array = object(graph, "arr");
                final var cv = object(graph, "cv");
                final var pointer = type(graph, fp);
                final var callable = element(graph, pointer);
                assertEquals(ComputedType.Kind.POINTER, pointer.kind());
                assertSame(graph.functionType(f).orElseThrow(), callable);
                assertTrue(graph.functionType(fp).isEmpty());
                final var signature = graph.functionSignature(callable).orElseThrow();
                assertSame(type(graph, f), signature.result());
                assertEquals(List.of(type(graph, f.parameters().getFirst())), signature.parameters());
                assertEquals(ComputedType.Kind.POINTER, type(graph, g).kind());
                assertSame(type(graph, g), graph.functionSignature(graph.functionType(g).orElseThrow()).orElseThrow().result());
                assertSame(signature.result(), element(graph, type(graph, g)));
                assertEquals(ComputedType.Kind.ARRAY, type(graph, array).kind());
                assertEquals(BigInteger.TWO, type(graph, array).arrayBound().orElseThrow());
                assertSame(pointer, element(graph, type(graph, array)));
                final var qualified = type(graph, cv);
                assertEquals(CvQualifiers.CONST_VOLATILE, qualified.qualifiers());
                final var empty = element(graph, qualified);
                assertEquals(CvQualifiers.NONE, empty.qualifiers());
                assertEquals(List.of(), graph.functionSignature(empty).orElseThrow().parameters());
                assertSame(signature.result(), graph.functionSignature(empty).orElseThrow().result());
                assertEquals("(*fp)(int)", text(source, fp));
                assertEquals("(*arr[2])(int)", text(source, array));
                assertEquals("(*const volatile cv)()", text(source, cv));
                for (final var declaration : List.of(fp, array, cv)) {
                    assertTrue(declaration.group().orElseThrow().property(Properties.NAME).isEmpty());
                }
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void aliasesAndNestedParametersShareCanonicalTypesEvenInReferencesOnlyMode() throws Exception {
        final String source = "typedef int I; typedef int (*P)(I); typedef int (*P)(int); "
            + "typedef int (*Higher)(P); P fp; Higher higher; int (*direct)(int), *plain, value; "
            + "int use(P p); int use(int (*p)(I)); P result(); "
            + "int bytes(){return sizeof(int (*)(I));} int same(I x); int same(int x){return x;}";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw, CppFunctionTypeTest.roundTrip(raw))) {
                final var aliases = named(graph, "P");
                assertEquals(2, aliases.size());
                final var p = type(graph, aliases.getFirst());
                assertSame(p, type(graph, aliases.getLast()));
                assertSame(p, type(graph, object(graph, "fp")));
                assertSame(p, type(graph, object(graph, "direct")));
                final var higher = type(graph, object(graph, "higher"));
                assertSame(higher, type(graph, object(graph, "Higher")));
                assertEquals(List.of(p), graph.functionSignature(element(graph, higher)).orElseThrow().parameters());
                assertEquals(ComputedType.Kind.POINTER, type(graph, object(graph, "plain")).kind());
                assertEquals(ComputedType.Kind.INT, type(graph, object(graph, "value")).kind());
                assertSame(type(graph, object(graph, "value")), element(graph, type(graph, object(graph, "plain"))));
                final var uses = ((TranslationUnit) graph.root()).functions().stream().filter(f -> f.name().equals("use")).toList();
                assertEquals(2, uses.size());
                assertSame(graph.functionType(uses.getFirst()).orElseThrow(), graph.functionType(uses.getLast()).orElseThrow());
                assertSame(p, type(graph, function(graph, "result")));
                final var same = ((TranslationUnit) graph.root()).functions().stream().filter(f -> f.name().equals("same")).toList();
                assertEquals(2, same.size());
                assertTrue(same.getFirst().bodyOptional().isEmpty());
                assertTrue(same.getLast().bodyOptional().isPresent());
                assertNotSame(same.getFirst(), same.getLast());
                assertSame(element(graph, p), graph.functionType(same.getFirst()).orElseThrow());
                assertSame(element(graph, p), graph.functionType(same.getLast()).orElseThrow());
                final var typeId = graph.treeNodes().stream().filter(CppTypeId.class::isInstance).map(CppTypeId.class::cast).findFirst().orElseThrow();
                assertSame(p, type(graph, typeId));
                assertEquals("int (*)(I)", text(source, typeId));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.REFERS_TO).build())) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw, CppFunctionTypeTest.roundTrip(raw))) {
                final var aliases = named(graph, "P");
                final var identifiers = graph.treeNodes().stream().filter(Identifier.class::isInstance).map(Identifier.class::cast)
                    .filter(id -> id.name().equals("P")).toList();
                assertTrue(identifiers.size() >= 3);
                for (final var id : identifiers) assertEquals(List.of(aliases.getFirst()), targets(graph, id, Relation.REFERS_TO));
                assertTrue(graph.treeNodes().stream().allMatch(n -> targets(graph, n, Relation.HAS_TYPE).isEmpty()));
                assertTrue(graph.treeNodes().stream().allMatch(n -> targets(graph, n, Relation.HAS_FUNCTION_TYPE).isEmpty()));
            }
        }
    }

    @Test
    void incompleteSignaturesInvalidArrayAndBadBoundDoNotInventTypes() throws Exception {
        final String source = "int (*variadic)(...); int (*unknown)(Missing); int bad[2](int); "
            + "int (*badBound[0])(int); int (*next)(int);";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw, CppFunctionTypeTest.roundTrip(raw))) {
                for (final String name : List.of("variadic", "unknown", "bad", "badBound")) {
                    assertTrue(targets(graph, object(graph, name), Relation.HAS_TYPE).isEmpty(), name);
                }
                final var next = type(graph, object(graph, "next"));
                assertEquals(ComputedType.Kind.FUNCTION, element(graph, next).kind());
                final var errors = DiagnosticCollector.collect(graph);
                assertEquals(List.of("type.invalidArrayElement", "type.invalidArrayBound"), errors.stream().map(Diagnostic::code).toList());
                assertEquals(List.of(List.of("FUNCTION_ELEMENT"), List.of("ZERO")), errors.stream().map(Diagnostic::parameters).toList());
                assertEquals(List.of("[2]", "0"), errors.stream().map(n -> text(source, n)).toList());
            }
        }
    }

    @Test
    void unequalAliasSignaturesAreNotEquivalentAndLaterIndependentTypeSurvives() throws Exception {
        final String source = "typedef int (*P)(int); typedef int (*P)(double); P ambiguous; int (*next)(int);";
        for (final var config : List.of(ParserConfiguration.builder(Language.CPP03).build(),
            ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.REFERS_TO).build())) {
            try (var parser = new Parser(config)) {
                final var raw = parser.parse(source);
                for (final var graph : List.of(raw, CppFunctionTypeTest.roundTrip(raw))) {
                    final var aliases = named(graph, "P");
                    assertEquals(2, aliases.size());
                    final var usage = graph.treeNodes().stream().filter(Identifier.class::isInstance)
                        .map(Identifier.class::cast).filter(id -> id.name().equals("P")).findFirst().orElseThrow();
                    assertTrue(targets(graph, usage, Relation.REFERS_TO).isEmpty());
                    assertTrue(targets(graph, object(graph, "ambiguous"), Relation.HAS_TYPE).isEmpty());
                    if (config.analysisMode() == ParserConfiguration.AnalysisMode.FULL) {
                        assertNotSame(type(graph, aliases.getFirst()), type(graph, aliases.getLast()));
                        assertSame(type(graph, aliases.getFirst()), type(graph, object(graph, "next")));
                        final var diagnostics = DiagnosticCollector.collect(graph);
                        assertEquals(List.of("type.conflictingTypedef"), diagnostics.stream().map(Diagnostic::code).toList());
                        assertEquals("(*P)(double)", text(source, diagnostics.getFirst()));
                    }
                }
            }
        }
    }

    static List<Declarator> named(final Graph graph, final String name) {
        return graph.treeNodes().stream().filter(Declarator.class::isInstance).map(Declarator.class::cast)
            .filter(node -> node.name().equals(name))
            .sorted(java.util.Comparator.comparingInt(node -> node.fragment().orElseThrow().begin().offset())).toList();
    }

    static Declarator object(final Graph graph, final String name) {
        final var nodes = named(graph, name);
        assertEquals(1, nodes.size(), name);
        return nodes.getFirst();
    }
}
