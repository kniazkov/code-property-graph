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
import com.kniazkov.cpg.graph.DeclarationKind;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.parser.SourceProvider;
import com.kniazkov.cpg.parser.TranslationUnitOptions;
import com.kniazkov.cpg.tree.*;
import com.kniazkov.cpg.tree.cpp.AmbiguousStatement;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Exact corpus inputs plus separate witnesses for abstract vectors, not replacements for the corpus. */
class CppFunctionPointerCorpusAcceptanceTest {
    private static final Path TYPEDEF = Path.of("specifications/cpp/03/tests/7-5/t_7_5_001.cpp");
    private static final Path COMPOUND = Path.of("specifications/cpp/03/tests/3.9.2-1/t_3_9_2_1_001.cpp");

    private static Graph exactCorpus(final Path file, final String source) throws Exception {
        // The original main source and its include directive are unchanged.
        // The controlled declaration merely supplies a known preprocessing
        // boundary; it is not a model of the standard assert macro.
        final var config = ParserConfiguration.builder(Language.CPP03)
            .sourceProvider(SourceProvider.inMemory(Map.of("headers/cassert", "void assert(bool);\n")))
            .translationUnit(new TranslationUnitOptions(Path.of(""), List.of(Path.of("headers")), List.of())).build();
        try (var parser = new Parser(config)) {
            return parser.parse(new StringSource(file.toString(), source));
        }
    }

    @Test
    void exactTypedefCorpusT1NamesIntAndUsesTheSameCanonicalType() throws Exception {
        final String source = Files.readString(TYPEDEF);
        final var raw = exactCorpus(TYPEDEF, source);
        for (final var graph : List.of(raw, CppFunctionTypeTest.roundTrip(raw))) {
            final var alias = object(graph, "MyInt");
            final var x = object(graph, "x");
            final var aliasGroup = assertInstanceOf(Declaration.class, graph.parent(alias).orElseThrow());
            final var useGroup = assertInstanceOf(Declaration.class, graph.parent(x).orElseThrow());
            assertEquals("typedef int MyInt;", text(source, aliasGroup));
            assertEquals("MyInt", text(source, alias));
            assertTrue(aliasGroup.isTypedef());
            assertEquals(DeclarationKind.TYPE_ALIAS, graph.declarationKind(alias).orElseThrow());
            assertEquals("MyInt x = 2;", text(source, useGroup));
            assertFalse(useGroup.isTypedef());
            assertEquals(DeclarationKind.DEFINITION, graph.declarationKind(x).orElseThrow());
            final var name = useGroup.typeIdentifier().orElseThrow();
            assertEquals("MyInt", text(source, name));
            assertEquals(List.of(alias), targets(graph, name, Relation.REFERS_TO));
            final var integer = type(graph, alias);
            assertEquals(ComputedType.Kind.INT, integer.kind());
            assertSame(integer, type(graph, x));
            assertSame(integer, type(graph, x.initializer().orElseThrow()));
            assertTrue(targets(graph, x, Relation.HAS_CONVERSION).isEmpty());
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        }
    }

    @Test
    void exactTypedefCorpusT2TypesIndirectCallWithoutInventingDecayOrTarget() throws Exception {
        final String source = Files.readString(TYPEDEF);
        final var raw = exactCorpus(TYPEDEF, source);
        for (final var graph : List.of(raw, CppFunctionTypeTest.roundTrip(raw))) {
            final var f = function(graph, "f");
            final var fp = object(graph, "fp");
            final var group = assertInstanceOf(Declaration.class, graph.parent(fp).orElseThrow());
            assertEquals("int f() { return 1; }", text(source, f));
            assertEquals("int (*fp)() = f;", text(source, group));
            assertEquals("(*fp)() = f", text(source, fp));
            assertFalse(group.isTypedef());
            assertEquals(DeclarationKind.DEFINITION, graph.declarationKind(f).orElseThrow());
            assertEquals(DeclarationKind.DEFINITION, graph.declarationKind(fp).orElseThrow());
            assertEquals(List.of(FunctionSuffix.class, PointerSpecifier.class), fp.modifiers().stream().map(Object::getClass).toList());
            assertTrue(fp.group().orElseThrow().property(Properties.NAME).isEmpty());
            final var pointer = type(graph, fp);
            final var callable = graph.functionType(f).orElseThrow();
            assertEquals(ComputedType.Kind.POINTER, pointer.kind());
            assertSame(callable, element(graph, pointer));
            assertSame(type(graph, f), graph.functionSignature(callable).orElseThrow().result());
            assertEquals(List.of(), graph.functionSignature(callable).orElseThrow().parameters());
            assertTrue(graph.functionType(fp).isEmpty());
            final var bare = assertInstanceOf(Variable.class, fp.initializer().orElseThrow());
            assertEquals("f", text(source, bare));
            assertEquals(List.of(f), targets(graph, bare, Relation.REFERS_TO));
            assertTrue(targets(graph, bare, Relation.HAS_TYPE).isEmpty());
            assertTrue(targets(graph, fp, Relation.HAS_CONVERSION).isEmpty());
            assertTrue(graph.incoming(fp, Relation.DFG_INITIALIZES).isEmpty());
            final var calls = graph.treeNodes().stream().filter(NamedCall.class::isInstance).map(NamedCall.class::cast).toList();
            final var indirect = calls.stream().filter(n -> n.name().equals("fp")).findFirst().orElseThrow();
            assertEquals("fp()", text(source, indirect));
            assertTrue(targets(graph, indirect, Relation.CALLS).isEmpty());
            assertEquals(List.of(fp), targets(graph, indirect, Relation.REFERS_TO));
            assertSame(type(graph, f), type(graph, indirect));
            final var first = calls.stream().filter(n -> text(source, n).equals("assert(x == 2)")).findFirst().orElseThrow();
            assertEquals(List.of(function(graph, "assert")), targets(graph, first, Relation.CALLS));
            final var second = calls.stream().filter(n -> text(source, n).equals("assert(fp() == 1)")).findFirst().orElseThrow();
            // The declared pointer signature is sufficient for typing; the
            // bare-name initializer still has no proved implicit conversion.
            assertEquals(List.of(function(graph, "assert")), targets(graph, second, Relation.CALLS));
            assertSame(type(graph, function(graph, "assert")), type(graph, second));
            assertEquals(ComputedType.Kind.INT, type(graph, function(graph, "main")).kind());
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        }
    }

    @Test
    void compoundT1ArrayTypeAndArrayOfFunctionPointersHaveOrderedElements() throws Exception {
        final String source = "int a[3]; int (*callbacks[2])(int);";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw, CppFunctionTypeTest.roundTrip(raw))) {
                final var a = object(graph, "a");
                final var callbacks = object(graph, "callbacks");
                assertEquals("a[3]", text(source, a));
                assertEquals("(*callbacks[2])(int)", text(source, callbacks));
                final var array = type(graph, a);
                assertEquals(ComputedType.Kind.ARRAY, array.kind());
                assertEquals(BigInteger.valueOf(3), array.arrayBound().orElseThrow());
                final var integer = element(graph, array);
                assertEquals(ComputedType.Kind.INT, integer.kind());
                final var nested = type(graph, callbacks);
                assertEquals(ComputedType.Kind.ARRAY, nested.kind());
                assertEquals(BigInteger.TWO, nested.arrayBound().orElseThrow());
                final var pointer = element(graph, nested);
                assertEquals(ComputedType.Kind.POINTER, pointer.kind());
                final var fixed = graph.functionSignature(element(graph, pointer)).orElseThrow();
                assertSame(integer, fixed.result());
                assertEquals(List.of(integer), fixed.parameters());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void exactCompoundCorpusParsesStructAndPreservesUnprovedMemberAndAddressType() throws Exception {
        final String source = Files.readString(COMPOUND);
        final var raw = exactCorpus(COMPOUND, source);
        for (final var graph : List.of(raw, CppFunctionTypeTest.roundTrip(raw))) {
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            final var unit = assertInstanceOf(TranslationUnit.class, graph.root());
            final var point = unit.classes().getFirst();
            assertEquals(CppClass.Key.STRUCT, point.key());
            assertEquals("struct Point {\n    int x;\n};", text(source, point));
            assertTrue(point.isDefinition());
            assertEquals(com.kniazkov.cpg.tree.cpp.AccessLabel.Visibility.PUBLIC, point.defaultVisibility());
            final var pointType = type(graph, point);
            assertEquals(ComputedType.Kind.CLASS, pointType.kind());
            assertSame(point, target(graph, pointType, Relation.TYPE_DECLARATION));
            assertEquals(ComputedType.Kind.INT, type(graph, object(graph, "x")).kind());
            final var main = function(graph, "main");
            final var p = object(graph, "p");
            final var declaration = assertInstanceOf(Declaration.class, graph.parent(p).orElseThrow());
            assertEquals("Point p;", text(source, declaration));
            assertSame(pointType, type(graph, p));
            assertEquals(List.of(point), targets(graph, declaration.typeIdentifier().orElseThrow(), Relation.REFERS_TO));
            final var body = main.body().statements();
            final var fieldWrite = assertInstanceOf(Assignment.class, assertInstanceOf(ExpressionStatement.class, body.get(1)).expression().orElseThrow());
            final var member = assertInstanceOf(MemberAccess.class, fieldWrite.left());
            assertEquals("p.x", text(source, member));
            assertEquals(List.of(p), targets(graph, member.receiver(), Relation.REFERS_TO));
            assertTrue(targets(graph, member, Relation.HAS_TYPE).isEmpty());
            final var pointer = assertInstanceOf(Declaration.class, body.get(2));
            assertEquals("Point* ptr = &p;", text(source, pointer));
            final var ptr = pointer.declarators().getFirst();
            assertEquals(List.of(point), targets(graph, pointer.typeIdentifier().orElseThrow(), Relation.REFERS_TO));
            final var address = assertInstanceOf(AddressOf.class, ptr.initializer().orElseThrow());
            assertEquals("&p", text(source, address));
            assertEquals(ComputedType.Kind.POINTER, type(graph, ptr).kind());
            assertSame(pointType, element(graph, type(graph, ptr)));
            assertTrue(targets(graph, address, Relation.HAS_TYPE).isEmpty());
            assertEquals(List.of(p), targets(graph, address.operand(), Relation.REFERS_TO));
            assertSame(pointType, type(graph, address.operand()));
            final var stub = assertInstanceOf(NamedCall.class, assertInstanceOf(ExpressionStatement.class, body.get(3)).expression().orElseThrow());
            final var access = assertInstanceOf(MemberAccess.class, assertInstanceOf(EqualTo.class, stub.arguments().getFirst()).left());
            assertEquals("ptr->x", text(source, access));
            assertTrue(targets(graph, access, Relation.HAS_TYPE).isEmpty());
            assertEquals(List.of(ptr), targets(graph, access.receiver(), Relation.REFERS_TO));
            assertSame(type(graph, ptr), type(graph, access.receiver()));
            assertTrue(targets(graph, stub, Relation.CALLS).isEmpty());
            assertTrue(targets(graph, stub, Relation.HAS_TYPE).isEmpty());
            assertEquals("return 0;", text(source, body.getLast()));
            assertEquals(ComputedType.Kind.INT, type(graph, main).kind());
            assertSame(type(graph, main), graph.functionSignature(graph.functionType(main).orElseThrow()).orElseThrow().result());
        }
    }

    @Test
    void compoundT2SupportedClassWitnessHasCanonicalClassAndPointerType() throws Exception {
        final String source = "class Point { public: int x; }; Point p; Point *ptr;";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw, CppFunctionTypeTest.roundTrip(raw))) {
                final var clazz = assertInstanceOf(TranslationUnit.class, graph.root()).classes().getFirst();
                assertEquals("class Point { public: int x; };", text(source, clazz));
                final var type = type(graph, clazz);
                assertEquals(ComputedType.Kind.CLASS, type.kind());
                assertSame(clazz, target(graph, type, Relation.TYPE_DECLARATION));
                final var p = object(graph, "p");
                final var ptr = object(graph, "ptr");
                assertSame(type, type(graph, p));
                assertSame(type, element(graph, type(graph, ptr)));
                final var field = object(graph, "x");
                assertEquals(ComputedType.Kind.INT, type(graph, field).kind());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void compoundT3PointerFunctionAndReferenceRulesAreSeparateTypeRelations() throws Exception {
        final String source = "int value; void *vp; int *ip=&value; int f(int); "
            + "int (*fp)(int)=&f; int &r=value; extern int (&rf)(int); "
            + "int &returns(int); int (*factory())(int); void empty(); int (&refFactory())(int);";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw, CppFunctionTypeTest.roundTrip(raw))) {
                final var integer = type(graph, object(graph, "value"));
                final var vp = type(graph, object(graph, "vp"));
                assertEquals(ComputedType.Kind.POINTER, vp.kind());
                assertEquals(ComputedType.Kind.VOID, element(graph, vp).kind());
                final var ip = object(graph, "ip");
                assertSame(integer, element(graph, type(graph, ip)));
                assertSame(type(graph, ip), type(graph, ip.initializer().orElseThrow()));
                final var f = function(graph, "f");
                final var fixed = graph.functionType(f).orElseThrow();
                assertSame(integer, graph.functionSignature(fixed).orElseThrow().result());
                assertEquals(List.of(integer), graph.functionSignature(fixed).orElseThrow().parameters());
                final var fp = object(graph, "fp");
                assertSame(fixed, element(graph, type(graph, fp)));
                assertSame(type(graph, fp), type(graph, fp.initializer().orElseThrow()));
                final var ref = object(graph, "r");
                assertEquals(ComputedType.Kind.REFERENCE, type(graph, ref).kind());
                assertSame(integer, element(graph, type(graph, ref)));
                assertTrue(graph.incoming(ref, Relation.DFG_INITIALIZES).isEmpty()); // No reference binding proof.
                final var rf = object(graph, "rf");
                assertEquals(ComputedType.Kind.REFERENCE, type(graph, rf).kind());
                assertSame(fixed, element(graph, type(graph, rf)));
                assertSame(type(graph, ref), graph.functionSignature(graph.functionType(function(graph, "returns")).orElseThrow()).orElseThrow().result());
                assertSame(type(graph, fp), graph.functionSignature(graph.functionType(function(graph, "factory")).orElseThrow()).orElseThrow().result());
                assertSame(type(graph, rf), graph.functionSignature(graph.functionType(function(graph, "refFactory")).orElseThrow()).orElseThrow().result());
                assertSame(element(graph, vp), graph.functionSignature(graph.functionType(function(graph, "empty")).orElseThrow()).orElseThrow().result());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void remainingCompoundKindsDoNotMasqueradeAsProvedTypesAndRecoveryKeepsTail() throws Exception {
        final String source = "union U {int x;}; enum E {A}; class C {int x;}; int C::*pm; int tail;";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw, CppFunctionTypeTest.roundTrip(raw))) {
                final var errors = DiagnosticCollector.collect(graph);
                assertEquals(List.of("expectedToken","expectedToken"), errors.stream().map(Diagnostic::code).toList());
                assertEquals(List.of(List.of("type name","ENUM"),List.of("COMMA or SEMICOLON","SCOPE")),
                    errors.stream().map(Diagnostic::parameters).toList());
                assertEquals(List.of("enum","::"), errors.stream().map(n -> text(source,n)).toList());
                final var classes = ((TranslationUnit) graph.root()).classes();
                assertEquals(List.of("U", "C"), classes.stream().map(CppClass::name).toList());
                final var union = classes.getFirst();
                assertEquals(CppClass.Key.UNION, union.key());
                assertEquals("union U {int x;};", text(source, union));
                assertEquals(com.kniazkov.cpg.tree.cpp.AccessLabel.Visibility.PUBLIC, union.defaultVisibility());
                assertEquals(ComputedType.Kind.CLASS, type(graph, union).kind());
                assertSame(union, target(graph, type(graph, union), Relation.TYPE_DECLARATION));
                assertTrue(CppFunctionPointerObjectTest.named(graph, "pm").isEmpty());
                assertEquals(ComputedType.Kind.INT, type(graph, object(graph, "tail")).kind());
            }
        }
    }
}
