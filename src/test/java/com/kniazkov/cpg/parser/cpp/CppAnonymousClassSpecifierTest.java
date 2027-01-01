/*
 * Copyright 2027 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.analysis.DiagnosticCodes;
import com.kniazkov.cpg.graph.DeclarationKind;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.*;
import com.kniazkov.cpg.tree.cpp.CppAnonymousClassSpecifier;
import com.kniazkov.cpg.tree.cpp.CppAnonymousUnion;
import com.kniazkov.cpg.tree.cpp.CppClass;
import com.kniazkov.json.Json;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CppAnonymousClassSpecifierTest {
    private static final String GOAT="typedef struct { int value; } Box; const struct { int n; } x; static union { int q; } u;\n";

    @Test
    void exactGoatHasActualBodyAndIdentityButNoClassName() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            for(final Graph graph:variants(parser.parse(GOAT))) {
                final var unit=(TranslationUnit)graph.root();
                assertEquals(3,unit.declarations().size());
                assertTrue(unit.classes().isEmpty());
                final var box=group(graph,"Box");final var x=group(graph,"x");final var u=group(graph,"u");
                assertTrue(box.isTypedef());assertTrue(x.isConst());assertEquals(StorageClass.STATIC,u.storageClass().orElseThrow());
                assertEquals("typedef struct { int value; }",box.declSpecifierSpelling());
                assertEquals("const struct { int n; }",x.typeSpelling());
                assertEquals("static union { int q; }",u.declSpecifierSpelling());
                assertShape(graph,GOAT,box,"struct { int value; }","Box","value",CppClass.Key.STRUCT,scope(graph,unit));
                assertShape(graph,GOAT,x,"struct { int n; }","x","n",CppClass.Key.STRUCT,scope(graph,unit));
                assertShape(graph,GOAT,u,"union { int q; }","u","q",CppClass.Key.UNION,scope(graph,unit));
                assertEquals(DeclarationKind.TYPE_ALIAS,graph.declarationKind(object(graph,"Box")).orElseThrow());
                assertEquals(DeclarationKind.DEFINITION,graph.declarationKind(object(graph,"x")).orElseThrow());
                assertEquals(DeclarationKind.DEFINITION,graph.declarationKind(object(graph,"u")).orElseThrow());
                assertEquals("STATIC",graph.property(object(graph,"u"),Properties.STORAGE_CLASS).orElseThrow());
                assertEquals(true,graph.property(object(graph,"x"),Properties.BASE_CONST).orElseThrow());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void directBlockAndMemberContextsRetainActualScopeAndAliasType() throws Exception {
        final String source="struct Holder { struct {int n;} item; typedef union {int q;} U; U* p; }; "
            +"void f(){typedef struct {int a;} Box; Box* b; static class {public: int z;} v; return;}";
        try(var parser=new Parser(Language.CPP03)) {
            for(final Graph graph:variants(parser.parse(source))) {
                final var holder=((TranslationUnit)graph.root()).classes().getFirst();
                final var fn=((TranslationUnit)graph.root()).functions().getFirst();
                final var body=fn.bodyOptional().orElseThrow();
                assertShape(graph,source,group(graph,"item"),"struct {int n;}","item","n",CppClass.Key.STRUCT,scope(graph,holder));
                assertShape(graph,source,group(graph,"U"),"union {int q;}","U","q",CppClass.Key.UNION,scope(graph,holder));
                assertShape(graph,source,group(graph,"Box"),"struct {int a;}","Box","a",CppClass.Key.STRUCT,scope(graph,body));
                assertShape(graph,source,group(graph,"v"),"class {public: int z;}","v","z",CppClass.Key.CLASS,scope(graph,body));
                final var specifier=group(graph,"v").classSpecifier().orElseThrow();
                assertEquals(com.kniazkov.cpg.tree.cpp.AccessLabel.Visibility.PRIVATE,specifier.defaultVisibility());
                assertTrue(specifier.members().getFirst() instanceof com.kniazkov.cpg.tree.cpp.AccessLabel);
                assertEquals(List.of(type(graph,object(graph,"U"))),targets(graph,type(graph,object(graph,"p")),Relation.TYPE_ELEMENT));
                assertEquals(List.of(type(graph,object(graph,"Box"))),targets(graph,type(graph,object(graph,"b")),Relation.TYPE_ELEMENT));
                assertTrue(graph.identifierDeclarationClaims().isEmpty());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                assertTrue(targets(graph,object(graph,"z"),Relation.CFG_NEXT).isEmpty());
            }
        }
    }

    @Test
    void namedUnionObjectDoesNotInjectItsFieldIntoOrdinaryOuterLookup() throws Exception {
        final String source="int q=7; static union{int q;} u; int f(){return q;}";
        try(var parser=new Parser(Language.CPP03)) {
            for(final Graph graph:variants(parser.parse(source))) {
                final var group=group(graph,"u");
                final var specifier=group.classSpecifier().orElseThrow();
                final var field=((Declaration)specifier.members().getFirst()).declarators().getFirst();
                final var global=((Declaration)((TranslationUnit)graph.root()).declarations().getFirst()).declarators().getFirst();
                final var use=graph.treeNodes().stream().filter(Variable.class::isInstance).map(Variable.class::cast)
                    .filter(v->v.name().equals("q")).findFirst().orElseThrow();
                assertEquals(Set.of(scope(graph,specifier)),graph.incoming(field,Relation.DECLARES));
                assertEquals(Set.of(scope(graph,graph.root())),graph.incoming(global,Relation.DECLARES));
                assertEquals(List.of(global),targets(graph,use,Relation.REFERS_TO));
                assertSame(type(graph,specifier),type(graph,object(graph,"u")));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void pointerFirstTypedefListAndCvStorageSequenceRetainActualSyntax() throws Exception {
        final String source="typedef struct {int n;} *P, Box, Other; extern const struct{int q;} x; "
            +"union {int m;} volatile static *p, u;";
        try(var parser=new Parser(Language.CPP03)) {
            for(final Graph graph:variants(parser.parse(source))) {
                final var group=group(graph,"Box");
                assertEquals(List.of("P","Box","Other"),group.declarators().stream().map(Declarator::name).toList());
                assertEquals(1,object(graph,"P").pointers().size());
                assertSame(group,group(graph,"Other"));assertSame(group,group(graph,"P"));
                assertShape(graph,source,group,"struct {int n;}","Box","n",CppClass.Key.STRUCT,scope(graph,graph.root()));
                assertEquals(List.of(type(graph,object(graph,"Box"))),targets(graph,type(graph,object(graph,"P")),Relation.TYPE_ELEMENT));
                assertSame(type(graph,object(graph,"Box")),type(graph,object(graph,"Other")));
                assertSame(object(graph,"Box"),graph.linkageTypedef(group.classSpecifier().orElseThrow()).orElseThrow());
                final var x=group(graph,"x");assertTrue(x.isConst());assertEquals(StorageClass.EXTERN,x.storageClass().orElseThrow());
                final var p=group(graph,"p");assertTrue(p.isVolatile());assertEquals(StorageClass.STATIC,p.storageClass().orElseThrow());
                assertSame(p,group(graph,"u"));assertEquals(1,object(graph,"p").pointers().size());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void writtenAliasReferencesAndCanonicalAnonymousType() throws Exception {
        final String source="typedef struct {int v;} Box; struct Holder{typedef Box Item;Item field;}; struct Box* invalid; int tail;";
        try(var parser=new Parser(Language.CPP03)) {
            for(final Graph graph:variants(parser.parse(source))) {
                final var box=object(graph,"Box");final var item=object(graph,"Item");final var field=object(graph,"field");
                assertEquals(List.of(box),targets(graph,group(graph,"Item").typeIdentifier().orElseThrow(),Relation.REFERS_TO));
                assertEquals(List.of(item),targets(graph,group(graph,"field").typeIdentifier().orElseThrow(),Relation.REFERS_TO));
                assertTrue(targets(graph,object(graph,"invalid"),Relation.HAS_TYPE).isEmpty());
                final var specifier=group(graph,"Box").classSpecifier().orElseThrow();
                final var canonical=type(graph,specifier);
                assertEquals(Set.of(canonical),graph.incoming(specifier,Relation.TYPE_DECLARATION));
                for(final var alias:List.of(box,item,field)) assertSame(canonical,type(graph,alias));
                assertSame(box,graph.linkageTypedef(specifier).orElseThrow());
                assertTrue(graph.identifierDeclarationClaims().isEmpty());
                final var errors=DiagnosticCollector.collect(graph);assertEquals(1,errors.size());
                final var error=errors.getFirst();
                assertEquals(DiagnosticCodes.INVALID_ELABORATED_ALIAS,error.code());
                assertEquals(List.of("Box","struct"),error.parameters());
                assertEquals(81,error.fragment().orElseThrow().begin().offset());assertEquals(84,error.fragment().orElseThrow().end().offset());
                assertTrue(targets(graph,group(graph,"invalid").typeIdentifier().orElseThrow(),Relation.REFERS_TO).isEmpty());
                assertEquals(ComputedType.Kind.INT,type(graph,object(graph,"tail")).kind());
            }
        }
    }

    @Test
    void mixedFundamentalBaseRejectsExactTokenAndRetainsTail() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            for(final String source:List.of("int struct {int n;} v; int tail;","struct {int n;} int v; int tail;",
                "void f(){int union {int n;} v; int tail;} int next;")) {
                for(final Graph graph:variants(parser.parse(source))) {
                    assertTrue(graph.treeNodes().stream().noneMatch(CppAnonymousClassSpecifier.class::isInstance),source);
                    final var errors=DiagnosticCollector.collect(graph);assertEquals(1,errors.size(),source);
                    final var error=errors.getFirst();
                    assertEquals(DiagnosticCodes.INVALID_TYPE_SPECIFIERS,error.code());
                    assertEquals("incompatibleTypeSpecifiers",error.parameters().getLast());
                    final String actual=source.startsWith("int")?"struct":source.startsWith("struct")?"int":"union";
                    final var range=error.fragment().orElseThrow();
                    assertEquals(actual,source.substring(range.begin().offset(),range.end().offset()));
                    assertEquals(ComputedType.Kind.INT,type(graph,object(graph,"tail")).kind());
                    assertTrue(graph.treeNodes().stream().noneMatch(n->n instanceof Declarator d && d.name().equals("v")));
                }
            }
        }
    }

    @Test
    void standaloneUnionAndUnsupportedHeaderKeepSeparateOldForms() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            final Graph graph=parser.parse("static union {int n;}; extern union {int q;}; int tail;");
            assertEquals(1,graph.treeNodes().stream().filter(CppAnonymousUnion.class::isInstance).count());
            assertTrue(graph.treeNodes().stream().noneMatch(CppAnonymousClassSpecifier.class::isInstance));
            assertEquals(List.of(DiagnosticCodes.INVALID_DECLARATION_SPECIFIERS),DiagnosticCollector.collect(graph).stream().map(Diagnostic::code).toList());
            assertEquals(ComputedType.Kind.INT,type(graph,object(graph,"tail")).kind());
            for(final String source:List.of("struct {int n;} f(); int tail;","struct {int n;} (*p)(); int tail;",
                "struct {int n;}; int tail;","void f(){union {int n;}; int tail;}")) {
                final Graph old=parser.parse(source);
                assertTrue(old.treeNodes().stream().noneMatch(CppAnonymousClassSpecifier.class::isInstance),source);
                assertFalse(DiagnosticCollector.collect(old).isEmpty(),source);
            }
        }
    }

    @Test
    void wireRejectsBothNeitherAndFakeNameAndPreservesLegacyNamedBase() throws Exception {
        final var specifier=new CppAnonymousClassSpecifier(null,CppClass.Key.STRUCT,List.of());
        final var declarator=new Declarator(null,"Box");
        final var valid=Declaration.withClassSpecifier(null,specifier,"struct {}",false,false,true,List.of(declarator),null,"typedef struct {}");
        assertNull(valid.typeName());assertTrue(valid.namedType().isEmpty());
        assertFalse(valid.properties().containsKey(Properties.TYPE_NAME));
        assertThrows(IllegalArgumentException.class,()->Declaration.withClassSpecifier(null,specifier,"struct {}",false,false,true,List.of(),null,null));
        final String wire=GraphSerializer.serialize(Graph.builder().setRoot(valid).create());
        assertEquals(wire,GraphSerializer.serialize(GraphDeserializer.deserializeOrThrow(wire)));
        final String both=wire.replace("\"typeSpelling\": \"struct {}\"","\"typeSpelling\": \"struct {}\", \"type\": \"Box\"");
        assertNotEquals(wire,both);assertTrue(GraphDeserializer.deserialize(both).isEmpty());
        // Drop the actual child without introducing a named base.
        final var neither=Json.parse(wire).objectValueOrThrow();
        final var children=neither.get("root").objectValueOrThrow().get("children").objectValueOrThrow();
        assertNotNull(children.remove("classSpecifier"));
        assertTrue(GraphDeserializer.deserialize(neither.toString()).isEmpty());
        final var noSpelling=Json.parse(wire).objectValueOrThrow();
        assertNotNull(noSpelling.get("root").objectValueOrThrow().get("properties").objectValueOrThrow().remove("typeSpelling"));
        assertTrue(GraphDeserializer.deserialize(noSpelling.toString()).isEmpty());
        assertThrows(IllegalArgumentException.class,()->Declaration.withClassSpecifier(null,specifier,"",false,false,true,List.of(declarator),null,null));
        assertThrows(IllegalArgumentException.class,()->Graph.builder().setRoot(valid).addProperty(valid,Properties.NAME,"Box"));
        assertThrows(NullPointerException.class,()->new Declaration(null,null,List.of(declarator)));
        final var builder=Declaration.TYPE.builder();
        assertTrue(builder.setChildren(Identifiers.DECLARATOR,List.of(declarator)));
        assertFalse(builder.valid());
        assertTrue(builder.setProperty(Properties.TYPE_NAME,"Box"));
        assertTrue(builder.setChildren(Identifiers.CLASS_SPECIFIER,List.of(specifier)));
        assertTrue(builder.setProperty(Properties.TYPE_SPELLING,"struct {}"));
        assertFalse(builder.valid());
        final String fake=GraphSerializer.serialize(Graph.builder().setRoot(specifier).create()).replace("\"classKey\": \"struct\"","\"classKey\": \"struct\", \"name\": \"Box\"");
        assertTrue(GraphDeserializer.deserialize(fake).isEmpty());
        assertThrows(IllegalArgumentException.class,()->Graph.builder().setRoot(specifier).addProperty(specifier,Properties.NAME,"Box"));
        final var extra=Json.parse(GraphSerializer.serialize(Graph.builder().setRoot(specifier).create())).objectValueOrThrow();
        final var id=extra.get("root").objectValueOrThrow().get("id").toString();
        extra.createObject("properties").createObject(id).addString("name","Box");
        assertTrue(GraphDeserializer.deserialize(extra.toString()).isEmpty());
        final var legacy=new Declaration(null,"int",List.of(new Declarator(null,"n")));
        assertEquals("int",legacy.typeName());assertEquals("int",legacy.namedType().orElseThrow());assertTrue(legacy.classSpecifier().isEmpty());
        final String old=GraphSerializer.serialize(Graph.builder().setRoot(legacy).create());
        assertEquals(old,GraphSerializer.serialize(GraphDeserializer.deserializeOrThrow(old)));
    }

    @Test
    void selectedSyntaxScopeDeclarationTypeAndReadbackKeepAnalysisBoundary() throws Exception {
        for(final AnalysisResult result:List.of(AnalysisResult.SCOPES,AnalysisResult.DECLARATIONS,AnalysisResult.HAS_TYPE,AnalysisResult.REFERS_TO,AnalysisResult.CFG,AnalysisResult.DIAGNOSTICS)) {
            try(var parser=new Parser(ParserConfiguration.builder(Language.CPP03).analysis(result).build())) {
                for(final Graph graph:variants(parser.parse(GOAT))) {
                    for(final String name:List.of("Box","x","u")) {
                        final var item=object(graph,name);final var specifier=group(graph,name).classSpecifier().orElseThrow();
                        if(result==AnalysisResult.HAS_TYPE) {
                            assertClassIdentity(graph,group(graph,name),item,specifier);
                        } else {
                            assertTrue(targets(graph,item,Relation.HAS_TYPE).isEmpty());
                            assertTrue(targets(graph,specifier,Relation.HAS_TYPE).isEmpty());
                            assertTrue(graph.incoming(specifier,Relation.TYPE_DECLARATION).isEmpty());
                            assertTrue(graph.linkageTypedef(specifier).isEmpty());
                        }
                        assertTrue(graph.incoming(specifier,Relation.DECLARES).isEmpty());
                    }
                    assertTrue(graph.identifierDeclarationClaims().isEmpty());
                    if(result==AnalysisResult.HAS_TYPE) assertEquals(ComputedType.Kind.INT,type(graph,object(graph,"value")).kind());
                    if(result==AnalysisResult.CFG || result==AnalysisResult.DIAGNOSTICS) assertTrue(graph.edges(graph.root()).stream().noneMatch(e->e.relation()==Relation.HAS_SCOPE));
                }
            }
        }
    }

    private static void assertShape(final Graph graph,final String source,final Declaration declaration,final String body,
                                    final String name,final String field,final CppClass.Key key,final Scope enclosing) {
        assertNull(declaration.typeName());assertTrue(declaration.namedType().isEmpty());
        assertTrue(declaration.property(Properties.TYPE_NAME).isEmpty());assertTrue(declaration.typeIdentifier().isEmpty());
        final var specifier=declaration.classSpecifier().orElseThrow();
        assertSame(declaration,graph.parent(specifier).orElseThrow());
        assertEquals(key,specifier.key());
        assertTrue(specifier.property(Properties.NAME).isEmpty());assertTrue(specifier.property(Properties.TYPE_NAME).isEmpty());
        assertEquals(body,text(source,specifier));
        final var item=object(graph,name);assertSame(declaration,graph.parent(item).orElseThrow());
        assertTrue(text(source,item).contains(name));
        assertEquals(Set.of(enclosing),graph.incoming(item,Relation.DECLARES));
        final var own=scope(graph,specifier);assertNotSame(enclosing,own);
        assertEquals(List.of(enclosing),targets(graph,own,Relation.PARENT_SCOPE));
        final var actualField=object(graph,field);assertEquals(Set.of(own),graph.incoming(actualField,Relation.DECLARES));
        assertEquals(ComputedType.Kind.INT,type(graph,actualField).kind());
        assertClassIdentity(graph,declaration,item,specifier);
        assertTrue(graph.incoming(specifier,Relation.DECLARES).isEmpty());
        assertTrue(graph.identifierDeclarationClaims().isEmpty());
    }
    private static void assertClassIdentity(final Graph graph, final Declaration group,
                                            final Declarator item, final CppAnonymousClassSpecifier specifier) {
        final var base=type(graph,specifier);
        final var own=type(graph,item);
        assertEquals(ComputedType.Kind.CLASS,base.kind());
        assertEquals(CvQualifiers.NONE,base.qualifiers());
        assertEquals(List.of(specifier),targets(graph,base,Relation.TYPE_DECLARATION));
        assertEquals(List.of(specifier),targets(graph,own,Relation.TYPE_DECLARATION));
        if(group.isConst() || group.isVolatile()) {
            assertEquals(CvQualifiers.of(group.isConst(),group.isVolatile()),own.qualifiers());
            assertEquals(List.of(base),targets(graph,own,Relation.TYPE_UNQUALIFIED));
            assertEquals(Set.of(base,own),graph.incoming(specifier,Relation.TYPE_DECLARATION));
        } else {
            assertSame(base,own);
            assertEquals(Set.of(base),graph.incoming(specifier,Relation.TYPE_DECLARATION));
        }
        if(group.isTypedef() && !group.isConst() && !group.isVolatile()) {
            assertSame(item,graph.linkageTypedef(specifier).orElseThrow());
        } else assertTrue(graph.linkageTypedef(specifier).isEmpty());
    }

    private static Scope scope(final Graph graph,final Node node){return graph.scope(node).orElseThrow();}
    private static String text(final String source,final Node node) {
        final var range=node.fragment().orElseThrow();return source.substring(range.begin().offset(),range.end().offset());
    }
    private static List<Graph> variants(final Graph graph) throws Exception {
        return List.of(graph,GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph)));
    }
    private static Declarator object(final Graph graph,final String name) {
        return graph.treeNodes().stream().filter(Declarator.class::isInstance).map(Declarator.class::cast).filter(x->x.name().equals(name)).findFirst().orElseThrow();
    }
    private static Declaration group(final Graph graph,final String name) {return assertInstanceOf(Declaration.class,graph.parent(object(graph,name)).orElseThrow());}
    private static List<Node> targets(final Graph graph,final Node node,final Relation relation) {
        return graph.edges(node).stream().filter(e->e.relation()==relation).map(e->e.node()).toList();
    }
    private static ComputedType type(final Graph graph,final Node node) {
        final var types=targets(graph,node,Relation.HAS_TYPE);assertEquals(1,types.size(),node.toString());return assertInstanceOf(ComputedType.class,types.getFirst());
    }
}
