/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.ArraySpecifier;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.PointerSpecifier;
import com.kniazkov.cpg.tree.ReferenceSpecifier;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppRecursiveArrayDeclaratorTest {
    @Test
    void exactFixtureDistinguishesArrayPointerAndReferenceBeforeAndAfterAnalysis() throws Exception {
        final String source = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/declarators/recursive-array.cpp"));
        assertEquals("int *a[3]; int (*b)[3]; int x[3]; int (&r)[3] = x;\n", source);
        for (final var config : List.of(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build(),
            ParserConfiguration.builder(Language.CPP03).build())) {
            try (var parser = new Parser(config)) {
                final var original = parser.parse(source);
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var nodes = ((TranslationUnit) graph.root()).declarations();
                    final var a = item(nodes.get(0));
                    final var b = item(nodes.get(1));
                    final var x = item(nodes.get(2));
                    final var r = item(nodes.get(3));
                    assertEquals(List.of("a", "b", "x", "r"), List.of(a.name(), b.name(), x.name(), r.name()));
                    assertEquals(List.of(PointerSpecifier.class, ArraySpecifier.class),
                        a.modifiers().stream().map(Object::getClass).toList());
                    assertEquals(List.of(ArraySpecifier.class, PointerSpecifier.class),
                        b.modifiers().stream().map(Object::getClass).toList());
                    assertEquals(List.of(ArraySpecifier.class), x.modifiers().stream().map(Object::getClass).toList());
                    assertEquals(List.of(ArraySpecifier.class, ReferenceSpecifier.class),
                        r.modifiers().stream().map(Object::getClass).toList());
                    assertEquals("(*b)", text(source, b.group().orElseThrow()));
                    assertEquals("(&r)", text(source, r.group().orElseThrow()));
                    assertEquals("*a[3]", text(source, a));
                    assertEquals("(*b)[3]", text(source, b));
                    assertEquals("(&r)[3] = x", text(source, r));
                    for (final var declarator : List.of(a, b, x, r)) {
                        final var array = declarator.arrays().getFirst();
                        assertEquals("[3]", text(source, array));
                        assertSame(declarator, graph.parent(array).orElseThrow());
                    }
                    assertSame(b.group().orElseThrow(), graph.parent(b.modifiers().getLast()).orElseThrow());
                    assertSame(r.group().orElseThrow(), graph.parent(r.modifiers().getLast()).orElseThrow());
                    if (config.analysisMode() == ParserConfiguration.AnalysisMode.SYNTAX_ONLY) {
                        for (final var declarator : List.of(a, b, x, r)) {
                            assertTrue(DirectiveLifecycleChecks.targets(graph, declarator, Relation.HAS_TYPE).isEmpty());
                        }
                    } else {
                        final var arrayPointers = type(graph, a);
                        final var pointerArray = type(graph, b);
                        final var arrayInts = type(graph, x);
                        final var referenceArray = type(graph, r);
                        assertArray(arrayPointers, 3);
                        assertArray(arrayInts, 3);
                        assertNotSame(arrayPointers, arrayInts);
                        assertEquals(ComputedType.Kind.POINTER, element(graph, arrayPointers).kind());
                        assertEquals(ComputedType.Kind.INT, element(graph, element(graph, arrayPointers)).kind());
                        assertSame(element(graph, arrayInts), element(graph, element(graph, arrayPointers)));
                        assertEquals(ComputedType.Kind.POINTER, pointerArray.kind());
                        assertSame(arrayInts, element(graph, pointerArray));
                        assertEquals(ComputedType.Kind.REFERENCE, referenceArray.kind());
                        assertSame(arrayInts, element(graph, referenceArray));
                        assertEquals(List.of(x), DirectiveLifecycleChecks.targets(graph, r.initializer().orElseThrow(), Relation.REFERS_TO));
                        assertTrue(DirectiveLifecycleChecks.targets(graph, r.initializer().orElseThrow(), Relation.HAS_TYPE).isEmpty());
                        assertTrue(graph.incoming(r, Relation.DFG_INITIALIZES).isEmpty());
                    }
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
    }

    @Test
    void rejectedReferenceAndVoidArrangementsDoNotPreventValidVoidPointerArrayOrLaterNames() throws Exception {
        final String body = "int &refs[3]; int &*bad; void empty[3]; void *raw[3]; int tail;";
        for (final String source : List.of(body, "void f(){ " + body + " }")) {
            try (var parser = new Parser(Language.CPP03)) {
                final var original = parser.parse(source);
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var unit = (TranslationUnit) graph.root();
                    final var nodes = unit.functions().isEmpty() ? unit.declarations() : unit.functions().getFirst().body().statements();
                    assertEquals(5, nodes.size());
                    for (int index = 0; index < 3; index++) {
                        assertFalse(item(nodes.get(index)).modifiers().isEmpty());
                        assertTrue(DirectiveLifecycleChecks.targets(graph, item(nodes.get(index)), Relation.HAS_TYPE).isEmpty());
                    }
                    final var diagnostics = DiagnosticCollector.collect(graph);
                    assertEquals(List.of("type.invalidArrayElement", "type.invalidReferenceDeclarator", "type.invalidArrayElement"),
                        diagnostics.stream().map(Diagnostic::code).toList());
                    assertEquals(List.of("REFERENCE_ELEMENT", "POINTER_TO_REFERENCE", "VOID_ELEMENT"),
                        diagnostics.stream().map(diagnostic -> diagnostic.parameters().getFirst()).toList());
                    assertEquals(List.of("[3]", "*", "[3]"), diagnostics.stream().map(diagnostic -> text(source, diagnostic)).toList());
                    final var raw = type(graph, item(nodes.get(3)));
                    assertArray(raw, 3);
                    assertEquals(ComputedType.Kind.POINTER, element(graph, raw).kind());
                    assertEquals(ComputedType.Kind.VOID, element(graph, element(graph, raw)).kind());
                    assertEquals("tail", item(nodes.getLast()).name());
                    assertEquals(ComputedType.Kind.INT, type(graph, item(nodes.getLast())).kind());
                }
            }
        }
    }

    @Test
    void recursivelyNestedPointersAndArraysRetainExactElementLayers() throws Exception {
        final String source = "int i; int *p=&i; int **pp=&p; int *a[2]; int arr[2][3]; class C {}; C objects[2];";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var nodes = ((TranslationUnit) graph.root()).declarations();
                final var i = type(graph, item(nodes.get(0)));
                final var p = type(graph, item(nodes.get(1)));
                final var pp = type(graph, item(nodes.get(2)));
                final var a = type(graph, item(nodes.get(3)));
                final var arr = type(graph, item(nodes.get(4)));
                assertSame(i, element(graph, p));
                assertSame(p, element(graph, pp));
                assertArray(a, 2);
                assertSame(p, element(graph, a));
                assertArray(arr, 2);
                assertArray(element(graph, arr), 3);
                assertSame(i, element(graph, element(graph, arr)));
                final var objects = type(graph, item(nodes.getLast()));
                assertArray(objects, 2);
                assertEquals(ComputedType.Kind.CLASS, element(graph, objects).kind());
                assertSame(type(graph, nodes.get(5)), element(graph, objects));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    private static Declarator item(final Node node) { return assertInstanceOf(Declaration.class, node).declarators().getFirst(); }
    private static ComputedType type(final Graph graph, final Node node) { return CppCvQualifierTest.type(graph, node); }
    private static ComputedType element(final Graph graph, final ComputedType type) { return CppCvQualifierTest.element(graph, type); }
    private static String text(final String source, final Node node) { return CppMacroArgumentCountStatementTest.text(source, node); }
    private static void assertArray(final ComputedType type, final int bound) {
        assertEquals(ComputedType.Kind.ARRAY, type.kind());
        assertEquals(BigInteger.valueOf(bound), type.arrayBound().orElseThrow());
    }
}
