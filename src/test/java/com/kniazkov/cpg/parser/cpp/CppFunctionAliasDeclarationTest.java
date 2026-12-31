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
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.CppTargetModels;
import com.kniazkov.cpg.graph.DeclarationKind;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.*;
import com.kniazkov.cpg.tree.*;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CppFunctionAliasDeclarationTest {
    @Test
    void exactIssueKeepsAliasFunctionAndStructMember() throws Exception {
        final String source = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/functions/function-alias-declaration.cpp"));
        assertEquals("typedef int F(int); F f; void outer(){ F local; } struct C { F member; }; F *p;\n",source);
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var alias = object(graph,"F");
                final var f = function(graph,"f");
                final var local = assertInstanceOf(Function.class,function(graph,"outer").body().statements().getFirst());
                assertAlias(graph,alias,f,source,"F f;","F","f");
                assertAlias(graph,alias,local,source,"F local;","F","local");
                final var p = object(graph,"p");
                assertEquals(ComputedType.Kind.POINTER,type(graph,p).kind());
                assertSame(type(graph,alias),element(graph,type(graph,p)));
                assertEquals(DeclarationKind.DEFINITION,graph.declarationKind(p).orElseThrow());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                final var clazz = assertInstanceOf(TranslationUnit.class, graph.root()).classes().getFirst();
                assertEquals(CppClass.Key.STRUCT, clazz.key());
                assertEquals("struct C { F member; };",text(source,clazz));
                assertEquals(com.kniazkov.cpg.tree.cpp.AccessLabel.Visibility.PUBLIC, clazz.defaultVisibility());
                final var member = assertInstanceOf(Function.class, clazz.members().getFirst());
                assertAlias(graph,alias,member,source,"F member;","F","member");
                assertEquals(List.of(member), targets(graph,graph.scope(clazz).orElseThrow(),Relation.DECLARES));
                assertEquals(1,graph.treeNodes().stream().filter(Parameter.class::isInstance).count());
            }
        }
    }

    @Test
    void classMembersAndLocalPrototypeKeepSingleActualNameAndNoCopiedParameters() throws Exception {
        final String source = "typedef int F(int original); typedef F G; typedef int G(int); "
            + "class C { public: G member; static F stat; int data; }; "
            + "extern F global; void outer(){ extern F local; } F *p;";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var alias = object(graph,"F");
                final var firstG = named(graph,"G").getFirst();
                final var clazz = graph.treeNodes().stream().filter(CppClass.class::isInstance).map(CppClass.class::cast).findFirst().orElseThrow();
                final var member = assertInstanceOf(Function.class,clazz.members().get(1));
                final var stat = assertInstanceOf(Function.class,clazz.members().get(2));
                assertAlias(graph,firstG,member,source,"G member;","G","member");
                assertAlias(graph,alias,stat,source,"static F stat;","F","stat");
                assertEquals(StorageClass.STATIC,stat.storageClass().orElseThrow());
                assertEquals("static F",stat.declSpecifierSpelling().orElseThrow());
                final var global = function(graph,"global");
                assertAlias(graph,alias,global,source,"extern F global;","F","global");
                assertEquals(StorageClass.EXTERN,global.storageClass().orElseThrow());
                final var local = assertInstanceOf(Function.class,function(graph,"outer").body().statements().getFirst());
                assertAlias(graph,alias,local,source,"extern F local;","F","local");
                assertEquals(StorageClass.EXTERN,local.storageClass().orElseThrow());
                assertEquals(2,graph.treeNodes().stream().filter(Parameter.class::isInstance).count()); // Actual typedef clauses only.
                final var original = ((FunctionSuffix)alias.modifiers().getLast()).parameters().getFirst();
                assertEquals("original",original.name().orElseThrow());
                assertSame(alias.modifiers().getLast(),graph.parent(original).orElseThrow());
                assertEquals(ComputedType.Kind.INT,type(graph,object(graph,"data")).kind());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void lexicalProofRejectsShadowedUnprovedAndMixedDeclarations() throws Exception {
        final String source = "typedef int F(int); F global; F *pointer; typedef int I; I scalar; "
            + "F mixedA,mixedB; void outer(){ F local; {typedef int F; F shadow;} "
            + "{int F; F unknown;} F restored; } "
            + "typedef int Conflict(int); typedef double Conflict(int); Conflict ambiguous; "
            + "Later before; typedef int Later(int); Later after;";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var outerAlias = named(graph,"F").getFirst();
                final var global = function(graph,"global");
                assertAlias(graph,outerAlias,global,source,"F global;","F","global");
                final var local = graph.treeNodes().stream().filter(Function.class::isInstance).map(Function.class::cast)
                    .filter(f -> f.name().equals("local")).findFirst().orElseThrow();
                final var restored = graph.treeNodes().stream().filter(Function.class::isInstance).map(Function.class::cast)
                    .filter(f -> f.name().equals("restored")).findFirst().orElseThrow();
                assertAlias(graph,outerAlias,local,source,"F local;","F","local");
                assertAlias(graph,outerAlias,restored,source,"F restored;","F","restored");
                assertEquals(ComputedType.Kind.INT,type(graph,object(graph,"scalar")).kind());
                assertEquals(ComputedType.Kind.INT,type(graph,object(graph,"shadow")).kind());
                assertEquals(ComputedType.Kind.POINTER,type(graph,object(graph,"pointer")).kind());
                for (final var name : List.of("mixedA","mixedB","unknown","ambiguous","before")) {
                    final var object = object(graph,name);
                    assertTrue(targets(graph,object,Relation.HAS_TYPE).isEmpty(),name);
                    assertTrue(targets(graph,object,Relation.HAS_FUNCTION_TYPE).isEmpty(),name);
                }
                assertSame(graph.parent(object(graph,"mixedA")).orElseThrow(),graph.parent(object(graph,"mixedB")).orElseThrow());
                assertAlias(graph,object(graph,"Later"),function(graph,"after"),source,"Later after;","Later","after");
                final var errors = DiagnosticCollector.collect(graph);
                assertEquals(List.of("type.conflictingTypedef"),errors.stream().map(Diagnostic::code).toList());
            }
        }
    }

    @Test
    void syntaxOnlyIsUnchangedAndReferenceOnlyDoesNotPublishPrivateTypeProof() throws Exception {
        final String source = "typedef int F(int); typedef F G; typedef int G(int); G f;";
        try (var syntax = new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build());
             var selected = new Parser(ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.REFERS_TO).build())) {
            final var unclassified = syntax.parse(source);
            assertEquals("f",object(unclassified,"f").name());
            assertTrue(((TranslationUnit)unclassified.root()).functions().isEmpty());
            final var raw = selected.parse(source);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var f = function(graph,"f");
                assertTrue(f.aliasDeclarator().isPresent());
                assertTrue(f.parameters().isEmpty());
                assertEquals(List.of(named(graph,"G").getFirst()),targets(graph,f.typeIdentifier().orElseThrow(),Relation.REFERS_TO));
                assertTrue(graph.treeNodes().stream().allMatch(n -> targets(graph,n,Relation.HAS_TYPE).isEmpty()));
                assertTrue(graph.functionType(f).isEmpty());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void macroSpellingAndTargetModelsSurviveTreeReplacementAcrossUnits() throws Exception {
        final String source = "#include \"aliases.h\"\n#define ALIAS F\n#define NAME fn\nALIAS NAME;\n";
        final var config = ParserConfiguration.builder(Language.CPP03).sourceProvider(SourceProvider.inMemory(
            Map.of("headers/aliases.h","typedef long F(long);\n")))
            .translationUnit(new TranslationUnitOptions(Path.of(""),List.of(Path.of("headers")),List.of())).maxWorkers(2).build();
        try (var parser = new Parser(config)) {
            final var opts = config.translationUnit();
            final var units = List.of(new Parser.ProjectInput(new StringSource("first.cpp",source),opts.withCppDataModel(CppTargetDataModel.ILP32)),
                new Parser.ProjectInput(new StringSource("second.cpp",source),opts.withCppDataModel(CppTargetDataModel.LP64)));
            final var raw = parser.parseProjectUnits(units);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var project = assertInstanceOf(Project.class,graph.root());
                final var first = project.translationUnits().getFirst().functions().getFirst();
                final var last = project.translationUnits().getLast().functions().getFirst();
                for (final var f : List.of(first,last)) {
                    assertEquals("fn",f.name());
                    assertEquals("ALIAS NAME;",text(source,f));
                    assertEquals("ALIAS",text(source,f.typeIdentifier().orElseThrow()));
                    assertEquals("NAME",text(source,f.aliasDeclarator().orElseThrow()));
                    assertEquals(ComputedType.Kind.LONG,type(graph,f).kind());
                    assertEquals(List.of(type(graph,f)),CppFunctionTypeTest.signature(graph,f).parameters());
                    assertEquals(1,targets(graph,f.typeIdentifier().orElseThrow(),Relation.REFERS_TO).size());
                }
                assertNotSame(graph.functionType(first).orElseThrow(),graph.functionType(last).orElseThrow());
                assertEquals(CppTargetDataModel.ILP32,CppTargetModels.forNode(graph,first).orElseThrow());
                assertEquals(CppTargetDataModel.LP64,CppTargetModels.forNode(graph,last).orElseThrow());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void canonicalArityAndAddressAndAliasSchemaRejectsFabricatedWrittenClause() throws Exception {
        final String source = "typedef int F(int); F f; int f(); typedef int Zero(); Zero z; F addr; "
            + "F *p=&addr; int run(){f();f(1);z();addr(1);return 0;}";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                assertEquals(2,((TranslationUnit)graph.root()).functions().stream().filter(f -> f.name().equals("f")).count());
                final var addr = function(graph,"addr");
                assertTrue(graph.functionType(addr).isPresent());
                final var p = object(graph,"p");
                assertSame(graph.functionType(addr).orElseThrow(),element(graph,type(graph,p)));
                final var address = assertInstanceOf(AddressOf.class,p.initializer().orElseThrow());
                assertEquals(List.of(addr),targets(graph,address.operand(),Relation.REFERS_TO));
                assertSame(type(graph,p),type(graph,address));
                assertSame(graph.functionType(addr).orElseThrow(),type(graph,address.operand()));
                final var f = ((TranslationUnit)graph.root()).functions().stream().filter(fn -> fn.name().equals("f")).toList();
                for (final var call : graph.treeNodes().stream().filter(NamedCall.class::isInstance).map(NamedCall.class::cast).toList()) {
                    final var target = switch (call.name()) {
                        case "f" -> f.stream().filter(fn -> graph.functionSignature(graph.functionType(fn).orElseThrow())
                            .orElseThrow().parameters().size() == call.arguments().size()).findFirst().orElseThrow();
                        case "z" -> function(graph,"z");
                        case "addr" -> addr;
                        default -> throw new AssertionError(call.name());
                    };
                    assertEquals(List.of(target),targets(graph,call,Relation.CALLS),call.name());
                    assertSame(type(graph,target),type(graph,call));
                }
            }
        }
        final var builder = Function.TYPE.builder();
        assertTrue(builder.setProperty(Properties.NAME,"f"));
        assertTrue(builder.setProperty(Properties.TYPE_NAME,"F"));
        assertTrue(builder.setProperty(Properties.TYPE_SPELLING,"F"));
        assertTrue(builder.setChildren(Identifiers.TYPE_IDENTIFIER,List.of(new Identifier(null,"F"))));
        assertFalse(builder.valid());
        assertTrue(builder.setChildren(Identifiers.ALIAS_DECLARATOR,List.of(new Identifier(null,"wrong"))));
        assertFalse(builder.valid());
        assertTrue(builder.setChildren(Identifiers.ALIAS_DECLARATOR,List.of(new Identifier(null,"f"))));
        assertTrue(builder.valid());
        assertTrue(assertInstanceOf(Function.class,builder.create()).parameters().isEmpty());
        assertTrue(builder.setChildren(Identifiers.PARAMETER,List.of(new Parameter(null,"int","int","x"))));
        assertFalse(builder.valid());
        assertTrue(builder.setChildren(Identifiers.PARAMETER,List.of()));
        assertTrue(builder.setProperty(Properties.RETURN_TYPE_NAME,"int"));
        assertFalse(builder.valid());
    }

    private static void assertAlias(final Graph graph, final Declarator alias, final Function function,
                                    final String source, final String extent, final String typeName, final String name) {
        assertEquals(name,function.name());
        assertEquals(extent,text(source,function));
        assertEquals(typeName,text(source,function.typeIdentifier().orElseThrow()));
        final var token = function.aliasDeclarator().orElseThrow();
        assertEquals(name,text(source,token));
        assertSame(function,graph.parent(token).orElseThrow());
        assertSame(function,graph.parent(function.typeIdentifier().orElseThrow()).orElseThrow());
        assertEquals(NameOrder.from(function).ordinal(),NameOrder.from(token).ordinal());
        assertEquals(List.of(alias),targets(graph,function.typeIdentifier().orElseThrow(),Relation.REFERS_TO));
        assertTrue(function.suffix().isEmpty());
        assertTrue(function.declarator().isEmpty());
        assertTrue(function.parameters().isEmpty());
        assertNull(function.returnTypeName());
        assertNull(function.normalizedReturnType());
        assertTrue(function.bodyOptional().isEmpty());
        assertEquals(DeclarationKind.DECLARATION_ONLY,graph.declarationKind(function).orElseThrow());
        assertEquals(1,graph.incoming(function,Relation.DECLARES).size());
        assertTrue(graph.incoming(token,Relation.DECLARES).isEmpty());
        assertSame(type(graph,alias),graph.functionType(function).orElseThrow());
        assertSame(graph.functionSignature(type(graph,alias)).orElseThrow().result(),type(graph,function));
        assertTrue(targets(graph,function,Relation.HAS_ENTRY).isEmpty());
    }
}
