/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;
import static com.kniazkov.cpg.parser.cpp.CppParameterAdjustmentTest.*;
import static com.kniazkov.cpg.parser.cpp.CppFunctionPointerObjectTest.*;

import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.analysis.ClassNameIndex;
import com.kniazkov.cpg.analysis.DiagnosticCodes;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.analysis.dataflow.ReceiverCallFlow;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.*;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CppCanonicalClassPrefixTest {
    @Test
    void exactGoatAnchorsEarlyIdentityAndAllCvVariantsWithoutLateVisibility() throws Exception {
        final String source = Files.readString(Path.of(
            "src/test/resources/fixtures/cpp/03/declarations/canonical-class-prefix.cpp"));
        assertEquals("struct S; S* before; class S { public: int x; }; S obj; const S* a; volatile S* b; const volatile S* c; union S; int tail;\n", source);
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                final var classes = ((TranslationUnit) graph.root()).classes();
                final CppClass forward = classes.getFirst(), definition = classes.get(1), conflict = classes.getLast();
                assertEquals(List.of(CppClass.Key.STRUCT, CppClass.Key.CLASS, CppClass.Key.UNION),
                    classes.stream().map(CppClass::key).toList());
                assertFalse(forward.isDefinition());
                assertTrue(definition.isDefinition());
                assertFalse(conflict.isDefinition());
                final var canonical = type(graph, forward);
                assertEquals(ComputedType.Kind.CLASS, canonical.kind());
                assertSame(canonical, type(graph, definition));
                assertSame(forward, target(graph, canonical, Relation.TYPE_DECLARATION));
                assertTrue(targets(graph, conflict, Relation.HAS_TYPE).isEmpty());
                final var before = object(graph, "before");
                final var obj = object(graph, "obj");
                assertSame(canonical, element(graph, type(graph, before)));
                assertSame(canonical, type(graph, obj));
                assertReference(graph, before, forward);
                assertReference(graph, obj, definition);
                assertTrue(ClassNameIndex.visibleDefinition(graph, canonical, before).isEmpty());
                assertEquals(definition, ClassNameIndex.visibleDefinition(graph, canonical, obj).orElseThrow());
                final var qualified = List.of(element(graph, type(graph, object(graph, "a"))),
                    element(graph, type(graph, object(graph, "b"))), element(graph, type(graph, object(graph, "c"))));
                assertEquals(List.of(CvQualifiers.CONST, CvQualifiers.VOLATILE, CvQualifiers.CONST_VOLATILE),
                    qualified.stream().map(ComputedType::qualifiers).toList());
                assertEquals(4, Set.of(canonical, qualified.get(0), qualified.get(1), qualified.get(2)).size());
                for (final var q : qualified) {
                    assertSame(canonical, target(graph, q, Relation.TYPE_UNQUALIFIED));
                    assertSame(forward, target(graph, q, Relation.TYPE_DECLARATION));
                }
                for (final String name : List.of("a", "b", "c")) assertReference(graph, object(graph, name), definition);
                assertEquals(ComputedType.Kind.INT, type(graph, object(graph, "tail")).kind());
                assertDiagnostic(graph, source, DiagnosticCodes.CONFLICTING_CLASS_KEY, "S", source.indexOf("union S") + 6);
            }
        }
    }

    @Test
    void repeatsAliasAndDuplicateBodyKeepEarlierProofAndRejectLaterPrefix() throws Exception {
        final String source = "class T; struct T; typedef T Alias; T* first; struct T {}; class T;"
            + " Alias a; const Alias* p; T* latest; struct T {}; T* bad; int tail;";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                final var classes = ((TranslationUnit) graph.root()).classes();
                assertEquals(5, classes.size());
                final var canonical = type(graph, classes.getFirst());
                for (final var clazz : classes.subList(0, 4)) assertSame(canonical, type(graph, clazz));
                assertSame(classes.getFirst(), target(graph, canonical, Relation.TYPE_DECLARATION));
                final var alias = object(graph, "Alias");
                assertSame(canonical, type(graph, alias));
                assertReference(graph, alias, classes.get(1));
                assertReference(graph, object(graph, "first"), classes.get(1));
                assertReference(graph, object(graph, "latest"), classes.get(3));
                assertSame(type(graph, object(graph, "first")), type(graph, object(graph, "latest")));
                assertReference(graph, object(graph, "a"), alias);
                assertSame(canonical, type(graph, object(graph, "a")));
                final var qualified = element(graph, type(graph, object(graph, "p")));
                assertSame(canonical, target(graph, qualified, Relation.TYPE_UNQUALIFIED));
                assertSame(classes.getFirst(), target(graph, qualified, Relation.TYPE_DECLARATION));
                assertEquals(classes.get(2), ClassNameIndex.visibleDefinition(graph, canonical, object(graph, "latest")).orElseThrow());
                final var bad = object(graph, "bad");
                assertTrue(targets(graph, bad, Relation.HAS_TYPE).isEmpty());
                assertTrue(targets(graph, typeName(graph, bad), Relation.REFERS_TO).isEmpty());
                assertTrue(targets(graph, classes.getLast(), Relation.HAS_TYPE).isEmpty());
                assertTrue(ClassNameIndex.visibleDefinition(graph, canonical, bad).isEmpty());
                assertEquals(ComputedType.Kind.INT, type(graph, object(graph, "tail")).kind());
                assertDiagnostic(graph, source, DiagnosticCodes.DUPLICATE_CLASS_DEFINITION, "T", source.lastIndexOf("struct T") + 7);
            }
        }
    }

    @Test
    void visibleDefinitionGatesOnlyExistingMemberCallsAndFieldFlow() throws Exception {
        final String source = "struct S; int early(S* p){return p->get();} "
            + "class S { int n; public: S():n(1){} int get()const{return n;} void set(int x){n=x;} }; "
            + "int late(S* p){return p->get();} int flow(){S a; a.set(3); return a.get();}";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                final var unit = (TranslationUnit) graph.root();
                final var forward = unit.classes().getFirst();
                final var clazz = unit.classes().getLast();
                final var canonical = type(graph, forward);
                assertSame(canonical, type(graph, clazz));
                final var early = unit.functions().getFirst();
                final var late = unit.functions().get(1);
                final var flow = unit.functions().getLast();
                final var e = assertInstanceOf(MemberCall.class, CppFunctionTypeTest.returned(early));
                final var l = assertInstanceOf(MemberCall.class, CppFunctionTypeTest.returned(late));
                final var set = assertInstanceOf(MemberCall.class,
                    ((ExpressionStatement) flow.body().statements().get(1)).expression().orElseThrow());
                final var get = assertInstanceOf(MemberCall.class, CppFunctionTypeTest.returned(flow));
                final var methods = clazz.members().stream().filter(Function.class::isInstance).map(Function.class::cast).toList();
                assertTrue(targets(graph, e, Relation.CALLS).isEmpty());
                assertTrue(targets(graph, e, Relation.HAS_TYPE).isEmpty());
                assertTrue(graph.incoming(e, Relation.DFG_RETURN).isEmpty());
                assertTrue(ClassNameIndex.visibleDefinition(graph, canonical, e).isEmpty());
                assertEquals(List.of(methods.getFirst()), targets(graph, l, Relation.CALLS));
                assertEquals(List.of(methods.getLast()), targets(graph, set, Relation.CALLS));
                assertEquals(List.of(methods.getFirst()), targets(graph, get, Relation.CALLS));
                assertSame(clazz, ClassNameIndex.visibleDefinition(graph, canonical, l).orElseThrow());
                final var effects = ReceiverCallFlow.analyze(graph, flow);
                assertEquals(Set.of(set), effects.get(get).returnSources());
                assertTrue(effects.containsKey(set));
                assertFalse(graph.incoming(get, Relation.DFG_RETURN).isEmpty());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void independentTranslationUnitsAndBlockAliasShadowsKeepTypeIdentityLocal() throws Exception {
        final String first = "struct S; class S{}; typedef S Alias; Alias a; void f(){typedef int S; S local;}";
        final String second = "union S; union S {}; S b;";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parseProject(List.of(new StringSource("a.cpp", first),
                new StringSource("b.cpp", second))))) {
                final var units = ((Project) graph.root()).translationUnits();
                final var a = units.getFirst().classes();
                final var b = units.getLast().classes();
                assertSame(type(graph, a.getFirst()), type(graph, a.getLast()));
                assertSame(type(graph, b.getFirst()), type(graph, b.getLast()));
                assertNotSame(type(graph, a.getFirst()), type(graph, b.getFirst()));
                assertSame(a.getFirst(), target(graph, type(graph, a.getFirst()), Relation.TYPE_DECLARATION));
                assertSame(b.getFirst(), target(graph, type(graph, b.getFirst()), Relation.TYPE_DECLARATION));
                assertSame(type(graph, a.getFirst()), type(graph, object(graph, "a")));
                assertSame(type(graph, b.getFirst()), type(graph, object(graph, "b")));
                assertEquals(ComputedType.Kind.INT, type(graph, object(graph, "local")).kind());
                assertTrue(ClassNameIndex.visibleDefinition(graph, type(graph, a.getFirst()), object(graph, "b")).isEmpty());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void independentlySelectedReferenceAndTypeProductsUseTheSameVisiblePrefix() throws Exception {
        final String source = "struct S; S* before; class S {}; S after; union S; S* blocked; int tail;";
        for (final AnalysisResult result : List.of(AnalysisResult.REFERS_TO, AnalysisResult.HAS_TYPE)) {
            try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).analysis(result).build())) {
                for (final var graph : variants(parser.parse(source))) {
                    final var classes = ((TranslationUnit) graph.root()).classes();
                    if (result == AnalysisResult.REFERS_TO) {
                        assertReference(graph, object(graph, "before"), classes.getFirst());
                        assertReference(graph, object(graph, "after"), classes.get(1));
                        assertTrue(targets(graph, typeName(graph, object(graph, "blocked")), Relation.REFERS_TO).isEmpty());
                        assertTrue(targets(graph, classes.getFirst(), Relation.HAS_TYPE).isEmpty());
                    } else {
                        final var canonical = type(graph, classes.getFirst());
                        assertSame(canonical, type(graph, classes.get(1)));
                        assertSame(canonical, type(graph, object(graph, "after")));
                        assertTrue(targets(graph, object(graph, "blocked"), Relation.HAS_TYPE).isEmpty());
                        assertReference(graph, object(graph, "after"), classes.get(1));
                        assertTrue(targets(graph, typeName(graph, object(graph, "blocked")), Relation.REFERS_TO).isEmpty());
                    }
                }
            }
        }
    }

    @Test
    void duplicateDefinitionDoesNotInvalidateEarlierActualCallOrChooseLaterBody() throws Exception {
        final String source = "struct D; struct D {int get(){return 1;}}; int ok(D* p){return p->get();}"
            + " class D {public: int get(){return 2;}}; int bad(D* p){return p->get();} int tail;";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                final var unit = (TranslationUnit) graph.root();
                final var canonical = type(graph, unit.classes().getFirst());
                final var actual = unit.classes().get(1);
                final var first = assertInstanceOf(MemberCall.class, CppFunctionTypeTest.returned(unit.functions().getFirst()));
                final var second = assertInstanceOf(MemberCall.class, CppFunctionTypeTest.returned(unit.functions().getLast()));
                assertSame(actual, ClassNameIndex.visibleDefinition(graph, canonical, first).orElseThrow());
                assertEquals(List.of(actual.members().getFirst()), targets(graph, first, Relation.CALLS));
                assertTrue(ClassNameIndex.visibleDefinition(graph, canonical, second).isEmpty());
                assertTrue(targets(graph, second, Relation.CALLS).isEmpty());
                assertTrue(targets(graph, second, Relation.HAS_TYPE).isEmpty());
                assertTrue(graph.incoming(second, Relation.DFG_RETURN).isEmpty());
                assertEquals(ComputedType.Kind.INT, type(graph, object(graph, "tail")).kind());
                assertDiagnostic(graph, source, DiagnosticCodes.DUPLICATE_CLASS_DEFINITION, "D", source.indexOf("class D") + 6);
            }
        }
    }

    private static List<Graph> variants(final Graph graph) throws Exception {
        return List.of(graph, CppFunctionTypeTest.roundTrip(graph));
    }

    private static Identifier typeName(final Graph graph, final Declarator node) {
        return assertInstanceOf(Declaration.class, graph.parent(node).orElseThrow()).typeIdentifier().orElseThrow();
    }

    private static void assertReference(final Graph graph, final Declarator use, final Node expected) {
        assertEquals(List.of(expected), targets(graph, typeName(graph, use), Relation.REFERS_TO));
    }

    private static void assertDiagnostic(final Graph graph, final String source, final String code,
                                          final String name, final int offset) {
        final var errors = DiagnosticCollector.collect(graph);
        assertEquals(1, errors.size());
        final var error = errors.getFirst();
        assertEquals(code, error.code());
        assertEquals(List.of(name), error.parameters());
        assertEquals(Diagnostic.Phase.SEMANTIC, error.phase());
        assertEquals(name, CppMacroArgumentCountStatementTest.text(source, error));
        assertEquals(offset, error.fragment().orElseThrow().begin().offset());
    }
}
