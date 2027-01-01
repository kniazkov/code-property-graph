/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;
import static com.kniazkov.cpg.parser.cpp.CppParameterAdjustmentTest.*;

import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.*;
import com.kniazkov.cpg.tree.*;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppHeaderTypeDefinitionTest {
    private static final String CODE = "syntax.typeDefinitionInFunctionHeader";

    @Test
    void exactIssueKeepsOnePreciseErrorAndTail() throws Exception {
        final String source = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/functions/type-definition-in-header.cpp"));
        assertEquals("void bad(class Local {} x); int tail();\n",source);
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var unit = assertInstanceOf(TranslationUnit.class,graph.root());
                assertEquals(2,unit.declarations().size());
                assertError(graph,assertInstanceOf(ErrorDeclaration.class,unit.declarations().getFirst()),source,
                    "void bad(class Local {} x);","class Local {}","PARAMETER","CLASS");
                assertEquals(List.of("tail"),unit.functions().stream().map(Function::name).toList());
                assertEquals(ComputedType.Kind.INT,type(graph,function(graph,"tail")).kind());
                assertTrue(graph.functionType(function(graph,"tail")).isPresent());
                assertTrue(graph.treeNodes().stream().noneMatch(CppClass.class::isInstance));
                assertEquals(1,DiagnosticCollector.collect(graph).size());
            }
        }
    }

    @Test
    void actualReturnDeclaratorAndNestedParameterProofDoesNotConstructTypesOrTargets() throws Exception {
        final String source = "class Existing {}; Existing ok(Existing p); "
            + "class Bad {int member;} bad(); struct {int x;} (*factory())(int); "
            + "void forbidden(union U {int x; double y;} u); "
            + "void nested(int (*cb)(class Local {} x)); "
            + "struct Child : Existing {} derived(); int tail(); "
            + "int run(){bad(); factory(); forbidden(0); nested(0); derived(); return tail();}";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var unit = assertInstanceOf(TranslationUnit.class,graph.root());
                final var clazz = assertInstanceOf(CppClass.class,unit.declarations().getFirst());
                assertEquals("Existing",clazz.name());
                final var ok = function(graph,"ok");
                assertSame(type(graph,clazz),type(graph,ok));
                assertEquals(List.of(type(graph,clazz)),CppFunctionTypeTest.signature(graph,ok).parameters());
                final var errors = unit.declarations().stream().filter(ErrorDeclaration.class::isInstance)
                    .map(ErrorDeclaration.class::cast).toList();
                assertEquals(5,errors.size());
                assertError(graph,errors.get(0),source,"class Bad {int member;} bad();","class Bad {int member;}","RETURN","CLASS");
                assertError(graph,errors.get(1),source,"struct {int x;} (*factory())(int);","struct {int x;}","RETURN","STRUCT");
                assertError(graph,errors.get(2),source,"void forbidden(union U {int x; double y;} u);","union U {int x; double y;}","PARAMETER","UNION");
                assertError(graph,errors.get(3),source,"void nested(int (*cb)(class Local {} x));","class Local {}","PARAMETER","CLASS");
                assertError(graph,errors.get(4),source,"struct Child : Existing {} derived();","struct Child : Existing {}","RETURN","STRUCT");
                assertEquals(List.of("ok","tail","run"),unit.functions().stream().map(Function::name).toList());
                assertEquals(List.of(clazz),graph.treeNodes().stream().filter(CppClass.class::isInstance).toList());
                assertEquals(5,DiagnosticCollector.collect(graph).size());
                final var calls = unit.functions().getLast().body().statements().stream().filter(ExpressionStatement.class::isInstance)
                    .map(ExpressionStatement.class::cast).map(s -> assertInstanceOf(NamedCall.class,s.expression().orElseThrow())).toList();
                assertEquals(List.of("bad","factory","forbidden","nested","derived"),calls.stream().map(NamedCall::name).toList());
                for (final var call : calls) {
                    assertTrue(targets(graph,call,Relation.CALLS).isEmpty(),call.name());
                    assertTrue(targets(graph,call,Relation.HAS_TYPE).isEmpty(),call.name());
                }
                final var tail = assertInstanceOf(NamedCall.class,CppFunctionTypeTest.returned(unit.functions().getLast()));
                assertEquals(List.of(function(graph,"tail")),targets(graph,tail,Relation.CALLS));
                assertSame(type(graph,function(graph,"tail")),type(graph,tail));
            }
        }
    }

    @Test
    void memberAndBlockErrorsRetainTheirFollowingDeclarations() throws Exception {
        final String source = "class C { public: void bad(class Inner { int member; } x){return;} int good(); }; "
            + "int block(){ void bad(class Local{} x); int keep(); return keep(); } int tail();";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var clazz = assertInstanceOf(CppClass.class,((TranslationUnit)graph.root()).declarations().getFirst());
                assertEquals(3,clazz.members().size());
                assertError(graph,assertInstanceOf(ErrorDeclaration.class,clazz.members().get(1)),source,
                    "void bad(class Inner { int member; } x){return;}","class Inner { int member; }","PARAMETER","CLASS");
                final var good = assertInstanceOf(Function.class,clazz.members().getLast());
                assertEquals("good",good.name());
                assertTrue(graph.functionType(good).isPresent());
                final var block = function(graph,"block");
                assertError(graph,assertInstanceOf(ErrorStatement.class,block.body().statements().getFirst()),source,
                    "void bad(class Local{} x);","class Local{}","PARAMETER","CLASS");
                final var keep = assertInstanceOf(Function.class,block.body().statements().get(1));
                assertEquals("keep",keep.name());
                final var call = assertInstanceOf(NamedCall.class,CppFunctionTypeTest.returned(block));
                assertEquals(List.of(keep),targets(graph,call,Relation.CALLS));
                assertEquals(ComputedType.Kind.INT,type(graph,function(graph,"tail")).kind());
                assertEquals(2,DiagnosticCollector.collect(graph).size());
            }
        }
    }

    @Test
    void macroDefinitionLocationAndPointerObjectClauseAreNotLost() throws Exception {
        final String source = "#define DEFINITION class Hidden {}\n"
            + "void bad(DEFINITION x); int (*ptr)(class Nested {} x); int tail();";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var unit = assertInstanceOf(TranslationUnit.class,graph.root());
                final var errors = unit.declarations().stream().filter(ErrorDeclaration.class::isInstance)
                    .map(ErrorDeclaration.class::cast).toList();
                assertEquals(2,errors.size());
                assertError(graph,errors.getFirst(),source,"void bad(DEFINITION x);","DEFINITION","PARAMETER","CLASS");
                assertError(graph,errors.getLast(),source,"int (*ptr)(class Nested {} x);","class Nested {}","PARAMETER","CLASS");
                assertEquals(List.of("tail"),unit.functions().stream().map(Function::name).toList());
                assertTrue(graph.treeNodes().stream().noneMatch(CppClass.class::isInstance));
                assertTrue(graph.treeNodes().stream().filter(Declarator.class::isInstance).map(Declarator.class::cast)
                    .noneMatch(d -> d.name().equals("ptr")));
                assertEquals(2,DiagnosticCollector.collect(graph).size());
            }
        }
    }

    @Test
    void returnDefinitionBodyAndFollowingFunctionAreSeparateEvenWithoutDiagnostics() throws Exception {
        final String source = "class Result {int x;} bad(){int hidden;return hidden;} int tail(){return 0;} "
            + "int run(){bad();return tail();}";
        for (final var level : List.of(DiagnosticLevel.INFO,DiagnosticLevel.OFF)) {
            try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).diagnosticLevel(level).build())) {
                final var raw = parser.parse(source);
                for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                    final var unit = assertInstanceOf(TranslationUnit.class,graph.root());
                    assertEquals(3,unit.declarations().size());
                    final var error = assertInstanceOf(ErrorDeclaration.class,unit.declarations().getFirst());
                    assertEquals("class Result {int x;} bad(){int hidden;return hidden;}",text(source,error));
                    assertEquals(CODE,error.code());
                    assertEquals(List.of("RETURN","CLASS"),error.parameters());
                    assertEquals(List.of("tail","run"),unit.functions().stream().map(Function::name).toList());
                    assertTrue(graph.treeNodes().stream().noneMatch(CppClass.class::isInstance));
                    final var run = function(graph,"run");
                    final var bad = assertInstanceOf(NamedCall.class,assertInstanceOf(ExpressionStatement.class,
                        run.body().statements().getFirst()).expression().orElseThrow());
                    assertTrue(targets(graph,bad,Relation.CALLS).isEmpty());
                    assertTrue(targets(graph,bad,Relation.HAS_TYPE).isEmpty());
                    final var tail = assertInstanceOf(NamedCall.class,CppFunctionTypeTest.returned(run));
                    assertEquals(List.of(function(graph,"tail")),targets(graph,tail,Relation.CALLS));
                    // OFF suppresses presentation, not the mandatory syntax
                    // error retained in the graph's committed recovery node.
                    assertError(graph,error,source,text(source,error),"class Result {int x;}","RETURN","CLASS");
                    if (level == DiagnosticLevel.OFF) assertTrue(DiagnosticCollector.collect(graph,level).isEmpty());
                }
            }
        }
    }

    @Test
    void elaboratedTypeAndStandaloneClassAreNotMisdiagnosedAsHeaderDefinitions() throws Exception {
        final String source = "class Known {}; Known use(Known x); void old(class Known *p); int tail();";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var unit = assertInstanceOf(TranslationUnit.class,graph.root());
                assertEquals("Known",assertInstanceOf(CppClass.class,unit.declarations().getFirst()).name());
                assertTrue(graph.functionType(function(graph,"use")).isPresent());
                assertTrue(graph.functionType(function(graph,"tail")).isPresent());
                final var errors = DiagnosticCollector.collect(graph);
                assertTrue(errors.isEmpty());
                assertTrue(errors.stream().noneMatch(d -> d.code().equals(CODE)));
                final var old = function(graph,"old");
                final var parameter = old.parameters().getFirst();
                final var token = parameter.typeIdentifier().orElseThrow();
                assertEquals("class",parameter.elaboratedClassKey().orElseThrow());
                assertEquals("Known",token.name());
                assertEquals(source.lastIndexOf("Known"),token.fragment().orElseThrow().begin().offset());
                assertEquals("Known",text(source,token));
                assertEquals(16,token.property(Properties.TOKEN_ORDINAL).orElseThrow());
                final var known=assertInstanceOf(CppClass.class,unit.declarations().getFirst());
                assertEquals(List.of(known),targets(graph,token,Relation.REFERS_TO));
                assertTrue(targets(graph,token,Relation.HAS_TYPE).isEmpty());
                final var pointer=type(graph,parameter);
                assertEquals(ComputedType.Kind.POINTER,pointer.kind());
                assertEquals(List.of(type(graph,known)),targets(graph,pointer,Relation.TYPE_ELEMENT));
                assertTrue(graph.functionType(old).isPresent());
                assertEquals(ComputedType.Kind.VOID,type(graph,old).kind());
                assertTrue(graph.identifierDeclarationClaims().isEmpty());
            }
        }
        for (final String header : List.of("void bad(class Local {} x)","class R {int x;} bad()")) {
            final var failure = assertThrows(CppParser.SyntaxException.class,
                () -> CppParser.parseFunctionHeader(CppLexer.lex(new StringSource(header))));
            final var spot = failure.fragment();
            assertEquals(header.startsWith("void") ? "class Local {}" : "class R {int x;}",
                header.substring(spot.begin().offset(),spot.end().offset()));
        }
    }

    private static void assertError(final Graph graph, final SyntaxError error, final String source,
                                    final String extent, final String locus, final String context, final String key) {
        assertEquals(extent,text(source,error));
        final var fragment = error.diagnosticFragment().orElseThrow();
        assertEquals(locus,source.substring(fragment.begin().offset(),fragment.end().offset()));
        assertEquals(CODE,error.code());
        assertEquals(List.of(context,key),error.parameters());
        assertTrue(targets(graph,error,Relation.HAS_TYPE).isEmpty());
        assertTrue(targets(graph,error,Relation.HAS_FUNCTION_TYPE).isEmpty());
        final var finding = DiagnosticCollector.findings(graph).stream().filter(item -> item.anchors().contains(error)).toList();
        assertEquals(1,finding.size());
        assertEquals(CODE,finding.getFirst().diagnostic().code());
        assertEquals(locus,text(source,finding.getFirst().diagnostic()));
    }
}
