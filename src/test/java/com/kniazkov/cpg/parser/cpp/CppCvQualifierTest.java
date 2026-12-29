/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.NodeReplacer;
import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.analysis.CppIntegralType;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.parser.TranslationUnitOptions;
import com.kniazkov.cpg.tree.Assignment;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.CvQualifiers;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.ErrorDeclaration;
import com.kniazkov.cpg.tree.ErrorDeclarator;
import com.kniazkov.cpg.tree.ErrorStatement;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.PointerSpecifier;
import com.kniazkov.cpg.tree.PreIncrement;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CppCvQualifierTest {

    @Test
    void exactIssueExampleCanonicalizesConstAndVolatileWithoutChangingRepresentation() throws Exception {
        final String source = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/declarations/cv-qualifiers.cpp"));
        assertEquals("int f() { const int x = 1; volatile int v; int const y = 2; return x; }\n", source);
        for (final var cfg : List.of(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build(),
            ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.HAS_TYPE).build(),
            ParserConfiguration.builder(Language.CPP03).build())) {
            try (var parser = new Parser(cfg)) {
                final var original = parser.parse(source);
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var function = ((TranslationUnit) graph.root()).functions().getFirst();
                    final var groups = function.body().statements().stream().filter(Declaration.class::isInstance)
                        .map(Declaration.class::cast).toList();
                    assertEquals(List.of("const int", "volatile int", "int const"), groups.stream().map(Declaration::typeSpelling).toList());
                    assertEquals(List.of("int", "int", "int"), groups.stream().map(Declaration::typeName).toList());
                    final var x = groups.get(0).declarators().getFirst();
                    final var v = groups.get(1).declarators().getFirst();
                    final var y = groups.get(2).declarators().getFirst();
                    assertEquals(List.of("x", "v", "y"), List.of(x.name(), v.name(), y.name()));
                    assertTrue(groups.get(0).isConst());
                    assertTrue(groups.get(1).isVolatile());
                    assertTrue(groups.get(2).isConst());
                    final var use = assertInstanceOf(Variable.class, assertInstanceOf(Return.class,
                        function.body().statements().getLast()).expression().orElseThrow());
                    if (cfg.analysisMode() == ParserConfiguration.AnalysisMode.SYNTAX_ONLY) {
                        assertTrue(DirectiveLifecycleChecks.targets(graph, x, Relation.HAS_TYPE).isEmpty());
                    } else {
                        final var base = type(graph, function);
                        final var cx = type(graph, x);
                        final var vv = type(graph, v);
                        assertEquals(CvQualifiers.NONE, base.qualifiers());
                        assertEquals(CvQualifiers.CONST, cx.qualifiers());
                        assertEquals(CvQualifiers.VOLATILE, vv.qualifiers());
                        assertSame(cx, type(graph, y));
                        assertNotSame(cx, vv);
                        assertNotSame(base, cx);
                        assertSame(base, unqualified(graph, cx));
                        assertSame(base, unqualified(graph, vv));
                        assertEquals(ComputedType.Kind.INT, cx.kind());
                        assertEquals(ComputedType.Kind.INT, vv.kind());
                        assertSame(base, type(graph, x.initializer().orElseThrow()));
                        assertEquals(CppIntegralType.layoutForNode(graph, function), CppIntegralType.layoutForNode(graph, x));
                        assertEquals(CppIntegralType.layoutForNode(graph, x), CppIntegralType.layoutForNode(graph, v));
                        assertSame(cx, type(graph, use));
                        assertSame(x, CppFunctionMacroExpansionStatementTest.only(graph, use, Relation.REFERS_TO));
                    }
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
    }

    @Test
    void allQualifierSetsHavePartialOrderingAndCanonicalUnionAtTheSameLevel() {
        final List<CvQualifiers> sets = List.of(CvQualifiers.NONE, CvQualifiers.CONST,
            CvQualifiers.VOLATILE, CvQualifiers.CONST_VOLATILE);
        final boolean[][] expected = {{true, false, false, false}, {true, true, false, false},
            {true, false, true, false}, {true, true, true, true}};
        for (int i = 0; i < sets.size(); i++) {
            for (int j = 0; j < sets.size(); j++) {
                assertEquals(expected[i][j], sets.get(i).includes(sets.get(j)));
                assertSame(sets.get(i).union(sets.get(j)), sets.get(j).union(sets.get(i)));
            }
            assertSame(sets.get(i), sets.get(i).union(sets.get(i)));
        }
        assertSame(CvQualifiers.CONST_VOLATILE, CvQualifiers.CONST.union(CvQualifiers.VOLATILE));
        assertFalse(CvQualifiers.CONST.includes(CvQualifiers.VOLATILE));
        assertFalse(CvQualifiers.VOLATILE.includes(CvQualifiers.CONST));
    }

    @Test
    void actualPointerTargetQualifierOrderingIsNotAnInventedConversion() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse("int *plain; const int *cp; volatile int *vp; const volatile int *both;");
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var plain = element(graph, type(graph, CppGlobalDeclarationsTest.global(graph, 0).declarators().getFirst()));
                final var cc = element(graph, type(graph, CppGlobalDeclarationsTest.global(graph, 1).declarators().getFirst()));
                final var vv = element(graph, type(graph, CppGlobalDeclarationsTest.global(graph, 2).declarators().getFirst()));
                final var cv = element(graph, type(graph, CppGlobalDeclarationsTest.global(graph, 3).declarators().getFirst()));
                assertSame(plain, unqualified(graph, cc));
                assertSame(plain, unqualified(graph, vv));
                assertSame(plain, unqualified(graph, cv));
                assertTrue(cc.qualifiers().includes(plain.qualifiers()));
                assertTrue(vv.qualifiers().includes(plain.qualifiers()));
                assertTrue(cv.qualifiers().includes(cc.qualifiers()));
                assertTrue(cv.qualifiers().includes(vv.qualifiers()));
                assertFalse(cc.qualifiers().includes(vv.qualifiers()));
                assertFalse(vv.qualifiers().includes(cc.qualifiers()));
                assertFalse(plain.qualifiers().includes(cc.qualifiers()));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void qualifiedIntegralRepresentationFollowsBothExplicitTargetProfiles() throws Exception {
        for (final var model : List.of(CppTargetDataModel.ILP32, CppTargetDataModel.LP64.withPlainCharSigned(false))) {
            final var config = ParserConfiguration.builder(Language.CPP03)
                .translationUnit(TranslationUnitOptions.DEFAULT.withCppDataModel(model)).build();
            try (var parser = new Parser(config)) {
                final var original = parser.parse("long plain; const long q=1; char ch; volatile char cq;");
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var plain = CppGlobalDeclarationsTest.global(graph, 0).declarators().getFirst();
                    final var q = CppGlobalDeclarationsTest.global(graph, 1).declarators().getFirst();
                    final var ch = CppGlobalDeclarationsTest.global(graph, 2).declarators().getFirst();
                    final var cq = CppGlobalDeclarationsTest.global(graph, 3).declarators().getFirst();
                    assertSame(type(graph, plain), unqualified(graph, type(graph, q)));
                    assertSame(type(graph, ch), unqualified(graph, type(graph, cq)));
                    assertEquals(model.longBits(), CppIntegralType.layoutForNode(graph, q).orElseThrow().bits());
                    assertEquals(CppIntegralType.layoutForNode(graph, plain), CppIntegralType.layoutForNode(graph, q));
                    assertEquals(CppIntegralType.layoutForNode(graph, ch), CppIntegralType.layoutForNode(graph, cq));
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
    }

    @Test
    void perStarQualifiersRetainRawOrderAndCanonicalPointerShapeAcrossGroupsAndHeaders() throws Exception {
        final String source = "#define CV volatile const\n"
            + "int plain; const int cv1=1; volatile const int cv2=2; const volatile int cv3=3; "
            + "const int *a, *volatile b, *const volatile c=0, **d; int *const p=0, *volatile q, *r; "
            + "int *volatile const z=0; int *CV m=0; int *const volatile n=0; "
            + "const int *volatile f(int *volatile const parameter);";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var base = type(graph, CppGlobalDeclarationsTest.global(graph, 0).declarators().getFirst());
                final var constInt = type(graph, CppGlobalDeclarationsTest.global(graph, 1).declarators().getFirst());
                final var cv2 = type(graph, CppGlobalDeclarationsTest.global(graph, 2).declarators().getFirst());
                final var cv3 = type(graph, CppGlobalDeclarationsTest.global(graph, 3).declarators().getFirst());
                assertSame(cv2, cv3);
                assertEquals(CvQualifiers.CONST_VOLATILE, cv2.qualifiers());
                assertSame(base, unqualified(graph, cv2));
                final var group = CppGlobalDeclarationsTest.global(graph, 4);
                final var a = group.declarators().get(0);
                final var b = group.declarators().get(1);
                final var c = group.declarators().get(2);
                final var d = group.declarators().get(3);
                assertTrue(group.isConst());
                assertEquals(List.of(CvQualifiers.NONE, CvQualifiers.VOLATILE, CvQualifiers.CONST_VOLATILE),
                    List.of(a, b, c).stream().map(item -> item.pointers().getFirst().qualifiers()).toList());
                assertEquals("*const volatile", CppMacroArgumentCountStatementTest.text(source, c.pointers().getFirst()));
                final var pa = type(graph, a);
                final var pb = type(graph, b);
                final var pc = type(graph, c);
                assertSame(constInt, element(graph, pa));
                assertSame(constInt, element(graph, pb));
                assertSame(constInt, element(graph, pc));
                assertSame(pa, unqualified(graph, pb));
                assertSame(pa, unqualified(graph, pc));
                assertSame(pa, element(graph, type(graph, d)));
                assertNotSame(a.pointers().getFirst(), d.pointers().getFirst());
                final var next = CppGlobalDeclarationsTest.global(graph, 5).declarators();
                final var p = type(graph, next.get(0));
                final var q = type(graph, next.get(1));
                final var r = type(graph, next.get(2));
                assertEquals(CvQualifiers.CONST, p.qualifiers());
                assertEquals(CvQualifiers.VOLATILE, q.qualifiers());
                assertEquals(CvQualifiers.NONE, r.qualifiers());
                assertSame(r, unqualified(graph, p));
                assertSame(r, unqualified(graph, q));
                assertSame(base, element(graph, r));
                assertNotSame(pa, r);
                assertTrue(element(graph, pa).qualifiers().includes(element(graph, r).qualifiers()));
                assertFalse(element(graph, pa).qualifiers().equals(element(graph, r).qualifiers()));
                final var z = CppGlobalDeclarationsTest.global(graph, 6).declarators().getFirst();
                final var m = CppGlobalDeclarationsTest.global(graph, 7).declarators().getFirst();
                final var n = CppGlobalDeclarationsTest.global(graph, 8).declarators().getFirst();
                assertEquals("*volatile const", CppMacroArgumentCountStatementTest.text(source, z.pointers().getFirst()));
                assertEquals("*CV", CppMacroArgumentCountStatementTest.text(source, m.pointers().getFirst()));
                assertEquals("*const volatile", CppMacroArgumentCountStatementTest.text(source, n.pointers().getFirst()));
                assertSame(type(graph, z), type(graph, m));
                assertSame(type(graph, z), type(graph, n));
                final var f = ((TranslationUnit) graph.root()).functions().getFirst();
                assertEquals("const int *volatile", f.returnTypeName());
                assertEquals("int const * volatile", f.normalizedReturnType());
                assertSame(pb, type(graph, f));
                assertEquals("int *volatile const", f.parameters().getFirst().typeSpelling());
                assertEquals("int * const volatile", f.parameters().getFirst().normalizedType());
                assertSame(type(graph, z), type(graph, f.parameters().getFirst()));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void qualifiedClassAndVoidElementsPreserveShapeAndDeclarationIdentity() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse("class C {}; C *p; const C *cp; volatile C *vp; const volatile void *v;");
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var clazz = ((TranslationUnit) graph.root()).classes().getFirst();
                final var c = type(graph, clazz);
                final var plain = element(graph, type(graph, CppGlobalDeclarationsTest.global(graph, 1).declarators().getFirst()));
                final var qualified = element(graph, type(graph, CppGlobalDeclarationsTest.global(graph, 2).declarators().getFirst()));
                final var volatileType = element(graph, type(graph, CppGlobalDeclarationsTest.global(graph, 3).declarators().getFirst()));
                assertSame(c, plain);
                assertEquals(CvQualifiers.CONST, qualified.qualifiers());
                assertEquals(CvQualifiers.VOLATILE, volatileType.qualifiers());
                assertSame(c, unqualified(graph, qualified));
                assertSame(c, unqualified(graph, volatileType));
                assertSame(clazz, CppFunctionMacroExpansionStatementTest.only(graph, qualified, Relation.TYPE_DECLARATION));
                final var v = element(graph, type(graph, CppGlobalDeclarationsTest.global(graph, 4).declarators().getFirst()));
                assertEquals(ComputedType.Kind.VOID, v.kind());
                assertEquals(CvQualifiers.CONST_VOLATILE, v.qualifiers());
                assertEquals(ComputedType.Kind.VOID, unqualified(graph, v).kind());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void duplicateQualifiersAndEmptyCvInitListAreDiagnosedWithoutInventedNames() throws Exception {
        final String source = "const const int bad; int *volatile volatile wrong, *good; const int; "
            + "int f(){ volatile int; return 0; } int next;";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var unit = (TranslationUnit) graph.root();
                final var bad = assertInstanceOf(ErrorDeclaration.class, unit.declarations().getFirst());
                assertEquals("syntax.invalidTypeSpecifiers", bad.code());
                assertEquals(List.of("const const int", "duplicateQualifier"), bad.parameters());
                assertEquals("const const int", CppMacroArgumentCountStatementTest.text(source, bad.children(Identifiers.ERROR_LOCATION).getFirst()));
                final var group = CppGlobalDeclarationsTest.global(graph, 1);
                final var repeated = assertInstanceOf(ErrorDeclarator.class, group.initDeclarators().getFirst());
                assertEquals("syntax.invalidTypeSpecifiers", repeated.code());
                assertEquals(List.of("*volatile volatile", "duplicateQualifier"), repeated.parameters());
                assertEquals("*volatile volatile", CppMacroArgumentCountStatementTest.text(source, repeated.children(Identifiers.ERROR_LOCATION).getFirst()));
                assertEquals("good", group.declarators().getFirst().name());
                assertEquals(CvQualifiers.NONE, type(graph, group.declarators().getFirst()).qualifiers());
                assertTrue(DirectiveLifecycleChecks.targets(graph, repeated, Relation.HAS_TYPE).isEmpty());
                final var empty = assertInstanceOf(ErrorDeclaration.class, unit.declarations().get(2));
                assertEquals("expectedToken", empty.code());
                final var local = assertInstanceOf(ErrorStatement.class, unit.functions().getFirst().body().statements().getFirst());
                assertEquals("expectedToken", local.code());
                assertTrue(DirectiveLifecycleChecks.targets(graph, empty, Relation.HAS_TYPE).isEmpty());
                assertEquals("next", CppGlobalDeclarationsTest.global(graph, 4).declarators().getFirst().name());
                assertEquals(4, DiagnosticCollector.collect(graph).size());
            }
        }
    }

    @Test
    void allCvCombinationsRequireAnInitDeclaratorButUnnamedParametersRemainValid() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse("const int; volatile int; const volatile int; int f(const int); int next;");
            for (final var result : List.of(graph, DirectiveLifecycleChecks.roundTrip(graph))) {
                final var unit = (TranslationUnit) result.root();
                for (int index = 0; index < 3; index++) {
                    final var error = assertInstanceOf(ErrorDeclaration.class, unit.declarations().get(index));
                    assertEquals("expectedToken", error.code());
                    assertTrue(DirectiveLifecycleChecks.targets(result, error, Relation.HAS_TYPE).isEmpty());
                }
                final var unnamed = unit.functions().getFirst().parameters().getFirst();
                assertTrue(unnamed.name().isEmpty());
                assertEquals(CvQualifiers.CONST, type(result, unnamed).qualifiers());
                assertEquals("next", CppGlobalDeclarationsTest.global(result, 4).declarators().getFirst().name());
                assertEquals(3, DiagnosticCollector.collect(result).size());
            }
        }
    }

    @Test
    void computedAndSyntaxBuildersPreserveCvWithoutSharedChildrenAndConsumersStayConservative() throws Exception {
        final String source = "int f(); int constParam(const int p); int constParam(int p); "
            + "int g(){ const int x=1; x=2; ++x; int *volatile const q=0; return constParam(1); }";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            final var unit = (TranslationUnit) graph.root();
            final var g = unit.functions().getLast();
            final var qualified = assertInstanceOf(Declaration.class, g.body().statements().get(3)).declarators().getFirst();
            final var pointer = qualified.pointers().getFirst();
            final var builder = pointer.type().builder();
            assertTrue(builder.setProperty(Properties.CONST, true));
            assertTrue(builder.setProperty(Properties.VOLATILE, true));
            final var copied = assertInstanceOf(PointerSpecifier.class, builder.create());
            assertEquals(CvQualifiers.CONST_VOLATILE, copied.qualifiers());
            final var changed = assertInstanceOf(com.kniazkov.cpg.tree.Declarator.class,
                NodeReplacer.replace(qualified, Map.of(pointer, copied)).orElseThrow());
            assertSame(copied, changed.pointers().getFirst());
            assertSame(pointer, qualified.pointers().getFirst());
            final var type = type(graph, qualified);
            final var typeBuilder = ComputedType.TYPE.builder();
            assertTrue(typeBuilder.setProperty(Properties.TYPE_KIND, type.kind().name()));
            assertTrue(typeBuilder.setProperty(Properties.CONST, true));
            assertTrue(typeBuilder.setProperty(Properties.VOLATILE, true));
            assertEquals(CvQualifiers.CONST_VOLATILE, assertInstanceOf(ComputedType.class, typeBuilder.create()).qualifiers());
            assertEquals(Map.of(Properties.TYPE_KIND, "INT"), new ComputedType(ComputedType.Kind.INT).properties());
            final var assignments = graph.nodes().stream().filter(Assignment.class::isInstance).toList();
            final var increments = graph.nodes().stream().filter(PreIncrement.class::isInstance).toList();
            assertEquals(1, assignments.size());
            assertEquals(1, increments.size());
            assertTrue(DirectiveLifecycleChecks.targets(graph, assignments.getFirst(), Relation.HAS_TYPE).isEmpty());
            assertTrue(DirectiveLifecycleChecks.targets(graph, increments.getFirst(), Relation.HAS_TYPE).isEmpty());
            final var call = assertInstanceOf(Return.class, g.body().statements().getLast()).expression().orElseThrow();
            final var redeclarations = unit.functions().stream().filter(fn -> fn.name().equals("constParam")).toList();
            assertEquals(2,redeclarations.size());
            assertEquals(redeclarations,graph.callLookup(assertInstanceOf(com.kniazkov.cpg.tree.NamedCall.class,call)).orElseThrow().candidates());
            assertEquals(List.of(redeclarations.getFirst()),DirectiveLifecycleChecks.targets(graph,call,Relation.CALLS));
            assertSame(type(graph,redeclarations.getFirst()),type(graph,call));
        }
    }

    static ComputedType type(final Graph graph, final Node anchor) {
        return CppGlobalDeclarationsTest.type(graph, anchor);
    }

    static ComputedType element(final Graph graph, final ComputedType type) {
        return assertInstanceOf(ComputedType.class, CppFunctionMacroExpansionStatementTest.only(graph, type, Relation.TYPE_ELEMENT));
    }

    static ComputedType unqualified(final Graph graph, final ComputedType type) {
        return assertInstanceOf(ComputedType.class, CppFunctionMacroExpansionStatementTest.only(graph, type, Relation.TYPE_UNQUALIFIED));
    }
}
