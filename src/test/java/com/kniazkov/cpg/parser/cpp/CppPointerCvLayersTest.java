/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.NodeReplacer;
import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.Assignment;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.CvQualifiers;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Dereference;
import com.kniazkov.cpg.tree.ErrorDeclarator;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.PointerSpecifier;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CppPointerCvLayersTest {

    @Test
    void exactIssueFixtureDistinguishesConstPointeeFromConstPointer() throws Exception {
        final String source = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/declarations/pointer-cv-layers.cpp"));
        assertEquals("const int *p; int *const q = 0;\n", source);
        for (final var config : List.of(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build(),
            ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.HAS_TYPE).build(),
            ParserConfiguration.builder(Language.CPP03).build())) {
            try (var parser = new Parser(config)) {
                final var original = parser.parse(source);
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var pGroup = CppGlobalDeclarationsTest.global(graph, 0);
                    final var qGroup = CppGlobalDeclarationsTest.global(graph, 1);
                    final var p = pGroup.declarators().getFirst();
                    final var q = qGroup.declarators().getFirst();
                    assertEquals("p", p.name());
                    assertEquals("q", q.name());
                    assertTrue(pGroup.isConst());
                    assertFalse(qGroup.isConst());
                    assertEquals(CvQualifiers.NONE, p.pointers().getFirst().qualifiers());
                    assertEquals(CvQualifiers.CONST, q.pointers().getFirst().qualifiers());
                    assertEquals("*", CppMacroArgumentCountStatementTest.text(source, p.pointers().getFirst()));
                    assertEquals("*const", CppMacroArgumentCountStatementTest.text(source, q.pointers().getFirst()));
                    assertTrue(p.initializer().isEmpty());
                    assertEquals(0, assertInstanceOf(IntegerLiteral.class, q.initializer().orElseThrow()).value());
                    assertNotSame(p.pointers().getFirst(), q.pointers().getFirst());
                    if (config.analysisMode() == ParserConfiguration.AnalysisMode.SYNTAX_ONLY) {
                        assertTrue(DirectiveLifecycleChecks.targets(graph, p, Relation.HAS_TYPE).isEmpty());
                        assertTrue(DirectiveLifecycleChecks.targets(graph, q, Relation.HAS_TYPE).isEmpty());
                    } else {
                        final var pt = CppCvQualifierTest.type(graph, p);
                        final var qt = CppCvQualifierTest.type(graph, q);
                        assertEquals(ComputedType.Kind.POINTER, pt.kind());
                        assertEquals(ComputedType.Kind.POINTER, qt.kind());
                        assertEquals(CvQualifiers.NONE, pt.qualifiers());
                        assertEquals(CvQualifiers.CONST, qt.qualifiers());
                        final var pElement = CppCvQualifierTest.element(graph, pt);
                        final var qElement = CppCvQualifierTest.element(graph, qt);
                        assertEquals(ComputedType.Kind.INT, pElement.kind());
                        assertEquals(ComputedType.Kind.INT, qElement.kind());
                        assertEquals(CvQualifiers.CONST, pElement.qualifiers());
                        assertEquals(CvQualifiers.NONE, qElement.qualifiers());
                        assertSame(qElement, CppCvQualifierTest.unqualified(graph, pElement));
                        final var qBase = CppCvQualifierTest.unqualified(graph, qt);
                        assertEquals(CvQualifiers.NONE, qBase.qualifiers());
                        assertSame(qElement, CppCvQualifierTest.element(graph, qBase));
                        assertNotSame(pt, qBase);
                        assertTrue(DirectiveLifecycleChecks.targets(graph, pt, Relation.TYPE_UNQUALIFIED).isEmpty());
                    }
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
    }

    @Test
    void nestedPointerLayersKeepOrderAcrossCanonicalSpellingMacrosAndHeaderTypes() throws Exception {
        final String source = "#define CV volatile\nint *const *volatile p; int * const * volatile q; "
            + "int *volatile *const r=0; int *const *CV m; void take(int *const *volatile arg);";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var p = CppGlobalDeclarationsTest.global(graph, 0).declarators().getFirst();
                final var q = CppGlobalDeclarationsTest.global(graph, 1).declarators().getFirst();
                final var r = CppGlobalDeclarationsTest.global(graph, 2).declarators().getFirst();
                final var m = CppGlobalDeclarationsTest.global(graph, 3).declarators().getFirst();
                assertEquals(List.of(CvQualifiers.CONST, CvQualifiers.VOLATILE), p.pointers().stream().map(PointerSpecifier::qualifiers).toList());
                assertEquals(List.of(CvQualifiers.VOLATILE, CvQualifiers.CONST), r.pointers().stream().map(PointerSpecifier::qualifiers).toList());
                assertEquals(List.of("*const", "*volatile"), p.pointers().stream()
                    .map(pointer -> CppMacroArgumentCountStatementTest.text(source, pointer)).toList());
                assertEquals(List.of("* const", "* volatile"), q.pointers().stream()
                    .map(pointer -> CppMacroArgumentCountStatementTest.text(source, pointer)).toList());
                assertEquals("*CV", CppMacroArgumentCountStatementTest.text(source, m.pointers().getLast()));
                assertTrue(p.pointers().getFirst().fragment().orElseThrow().end().offset()
                    <= p.pointers().getLast().fragment().orElseThrow().begin().offset());
                assertNotSame(p.pointers().getFirst(), q.pointers().getFirst());
                assertSame(p, graph.parent(p.pointers().getFirst()).orElseThrow());
                assertSame(q, graph.parent(q.pointers().getLast()).orElseThrow());
                final var outer = CppCvQualifierTest.type(graph, p);
                final var inner = CppCvQualifierTest.element(graph, outer);
                final var base = CppCvQualifierTest.element(graph, inner);
                assertEquals(ComputedType.Kind.POINTER, outer.kind());
                assertEquals(ComputedType.Kind.POINTER, inner.kind());
                assertEquals(ComputedType.Kind.INT, base.kind());
                assertEquals(CvQualifiers.VOLATILE, outer.qualifiers());
                assertEquals(CvQualifiers.CONST, inner.qualifiers());
                assertEquals(CvQualifiers.NONE, base.qualifiers());
                assertSame(inner, CppCvQualifierTest.element(graph, CppCvQualifierTest.unqualified(graph, outer)));
                assertSame(base, CppCvQualifierTest.element(graph, CppCvQualifierTest.unqualified(graph, inner)));
                assertSame(outer, CppCvQualifierTest.type(graph, q));
                assertSame(outer, CppCvQualifierTest.type(graph, m));
                final var swappedOuter = CppCvQualifierTest.type(graph, r);
                final var swappedInner = CppCvQualifierTest.element(graph, swappedOuter);
                assertEquals(CvQualifiers.CONST, swappedOuter.qualifiers());
                assertEquals(CvQualifiers.VOLATILE, swappedInner.qualifiers());
                assertSame(base, CppCvQualifierTest.element(graph, swappedInner));
                assertNotSame(outer, swappedOuter);
                assertNotSame(inner, swappedInner);
                final var parameter = ((TranslationUnit) graph.root()).functions().getFirst().parameters().getFirst();
                assertEquals("int *const *volatile", parameter.typeSpelling());
                assertEquals("int * const * volatile", parameter.normalizedType());
                assertSame(outer, CppCvQualifierTest.type(graph, parameter));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void constPointerDoesNotPreventWritingPotentiallyValidPointeeButConstPointeeRemainsProtected() throws Exception {
        // Parameters avoid constructing a null pointer and pretending it can be dereferenced.
        final String source = "void write(int *const p){ *p=2; } "
            + "void deep(int *const *volatile p){ **p=2; } "
            + "void move(const int *p,const int *q){ p=q; } "
            + "void blocked(const int *p){ *p=2; } "
            + "void blockedPointer(int *const p){ p=p; } "
            + "void blockedInner(int *const *volatile p){ *p=*p; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var functions = ((TranslationUnit) graph.root()).functions();
                final var write = assignment(functions.get(0));
                final var left = assertInstanceOf(Dereference.class, write.left());
                final var pointer = CppCvQualifierTest.type(graph, functions.get(0).parameters().getFirst());
                assertEquals(CvQualifiers.CONST, pointer.qualifiers());
                assertSame(pointer, CppCvQualifierTest.type(graph, left.operand()));
                assertSame(CppCvQualifierTest.element(graph, pointer), CppCvQualifierTest.type(graph, left));
                assertEquals(CvQualifiers.NONE, CppCvQualifierTest.type(graph, write).qualifiers());
                assertEquals(ComputedType.Kind.INT, CppCvQualifierTest.type(graph, write).kind());
                final var deep = assignment(functions.get(1));
                final var dereference = assertInstanceOf(Dereference.class, deep.left());
                final var inner = assertInstanceOf(Dereference.class, dereference.operand());
                assertEquals(CvQualifiers.CONST, CppCvQualifierTest.type(graph, inner).qualifiers());
                assertEquals(CvQualifiers.NONE, CppCvQualifierTest.type(graph, dereference).qualifiers());
                assertSame(CppCvQualifierTest.type(graph, dereference), CppCvQualifierTest.type(graph, deep));
                final var move = assignment(functions.get(2));
                final var moveType = CppCvQualifierTest.type(graph, move);
                assertEquals(CvQualifiers.NONE, moveType.qualifiers());
                assertEquals(CvQualifiers.CONST, CppCvQualifierTest.element(graph, moveType).qualifiers());
                final var blocked = assignment(functions.get(3));
                assertEquals(CvQualifiers.CONST, CppCvQualifierTest.type(graph, blocked.left()).qualifiers());
                assertTrue(DirectiveLifecycleChecks.targets(graph, blocked, Relation.HAS_TYPE).isEmpty());
                final var blockedPointer = assignment(functions.get(4));
                assertEquals(CvQualifiers.CONST, CppCvQualifierTest.type(graph, blockedPointer.left()).qualifiers());
                assertTrue(DirectiveLifecycleChecks.targets(graph, blockedPointer, Relation.HAS_TYPE).isEmpty());
                final var blockedInner = assignment(functions.get(5));
                assertEquals(CvQualifiers.CONST, CppCvQualifierTest.type(graph, blockedInner.left()).qualifiers());
                assertTrue(DirectiveLifecycleChecks.targets(graph, blockedInner, Relation.HAS_TYPE).isEmpty());
                // This is a type-layer check, not full lvalue diagnostics or runtime storage/alias tracking.
            }
        }
    }

    @Test
    void nestedMalformedQualifierSlotPreservesSiblingAndBuilderReplacement() throws Exception {
        final String source = "int *const *volatile volatile bad, *ok; int *const *volatile valid; class C {}; void f();";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var root = (TranslationUnit) graph.root();
                final var group = CppGlobalDeclarationsTest.global(graph, 0);
                final var error = assertInstanceOf(ErrorDeclarator.class, group.initDeclarators().getFirst());
                assertEquals("syntax.invalidTypeSpecifiers", error.code());
                assertEquals(List.of("*volatile volatile", "duplicateQualifier"), error.parameters());
                assertEquals("*volatile volatile", CppMacroArgumentCountStatementTest.text(source, error.children(Identifiers.ERROR_LOCATION).getFirst()));
                assertTrue(DirectiveLifecycleChecks.targets(graph, error, Relation.HAS_TYPE).isEmpty());
                final var ok = group.declarators().getFirst();
                assertEquals("ok", ok.name());
                assertEquals(CvQualifiers.NONE, CppCvQualifierTest.type(graph, ok).qualifiers());
                assertEquals(1, DiagnosticCollector.collect(graph).size());
                final var validGroup = CppGlobalDeclarationsTest.global(graph, 1);
                final var item = validGroup.declarators().getFirst();
                final var role = item.type().children().stream().filter(child -> child.tag().equals(Identifiers.POINTER)).findFirst().orElseThrow();
                assertSame(PointerSpecifier.TYPE, role.type());
                assertEquals(item.pointers(), item.children(role.tag()));
                final var builder = PointerSpecifier.TYPE.builder();
                assertTrue(builder.setProperty(Properties.CONST, true));
                final var replacement = assertInstanceOf(PointerSpecifier.class, builder.create());
                final var changed = assertInstanceOf(TranslationUnit.class,
                    NodeReplacer.replace(root, Map.of(item.pointers().getLast(), replacement)).orElseThrow());
                final var modified = assertInstanceOf(Declaration.class, changed.declarations().get(1)).declarators().getFirst();
                assertSame(item.pointers().getFirst(), modified.pointers().getFirst());
                assertSame(replacement, modified.pointers().getLast());
                assertEquals(CvQualifiers.CONST, modified.pointers().getLast().qualifiers());
                assertEquals(CvQualifiers.VOLATILE, item.pointers().getLast().qualifiers());
                assertSame(root.classes().getFirst(), changed.classes().getFirst());
                assertSame(root.functions().getFirst(), changed.functions().getFirst());
                assertTrue(modified.property(Properties.TYPE_KIND).isEmpty());
            }
        }
    }

    private static Assignment assignment(final Function function) {
        return assertInstanceOf(Assignment.class, assertInstanceOf(ExpressionStatement.class,
            function.body().statements().getFirst()).expression().orElseThrow());
    }
}
