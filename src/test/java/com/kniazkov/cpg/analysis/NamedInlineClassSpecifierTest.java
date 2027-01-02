/*
 * Copyright 2027 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.graph.DeclarationKind;
import com.kniazkov.cpg.graph.Edge;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.*;
import com.kniazkov.cpg.tree.cpp.AmbiguousStatement;
import com.kniazkov.cpg.tree.cpp.CppAnonymousClassSpecifier;
import com.kniazkov.cpg.tree.cpp.CppClass;
import com.kniazkov.cpg.tree.cpp.CppClassSpecifierType;
import com.kniazkov.json.Json;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.function.BiPredicate;
import org.junit.jupiter.api.Test;

class NamedInlineClassSpecifierTest {
    private static final String GOAT="struct S { typedef struct A {} A; }; int tail;\n";

    @Test
    void exactGoatRetainsActualNamedBodyAndDistinctSameNameAlias() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            for(final Graph graph:variants(parser.parse(GOAT))) {
                final var s=((TranslationUnit)graph.root()).classes().getFirst();
                assertEquals("S",s.name());
                final var group=assertInstanceOf(Declaration.class,s.members().getFirst());
                final var actual=group.namedClassSpecifier().orElseThrow();
                final var alias=group.declarators().getFirst();
                assertEquals("A",actual.name());assertEquals("A",alias.name());assertNotSame(actual,alias);
                assertTrue(group.isTypedef());assertEquals("typedef struct A {} A;",text(GOAT,group));
                assertEquals("struct A {}",text(GOAT,actual));assertEquals("A",text(GOAT,alias));
                assertEquals(5,actual.property(Properties.TOKEN_ORDINAL).orElseThrow());
                assertEquals(6,actual.property(Properties.DECLARATION_ORDER).orElseThrow());
                assertEquals(8,alias.property(Properties.TOKEN_ORDINAL).orElseThrow());
                assertEquals(9,alias.property(Properties.DECLARATION_ORDER).orElseThrow());
                checkCommittedShape(graph,group,actual,graph.scope(s).orElseThrow());
                assertEquals(DeclarationKind.TYPE_ALIAS,graph.declarationKind(alias).orElseThrow());
                assertEquals(ComputedType.Kind.INT,type(graph,find(graph,"tail")).kind());
                assertEquals(ComputedType.Kind.CLASS,type(graph,s).kind());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void directUnitBlockAndMemberShapesKeepRealFieldScopesAndWrittenStorage() throws Exception {
        final String source="extern const struct A{int x;} object; static union U{int y;} u; "
            +"struct S{class C{public: int z;} item;}; void f(){struct L{int n;} *p,q; int tail;}";
        try(var parser=new Parser(Language.CPP03)) {
            for(final Graph graph:variants(parser.parse(source))) {
                final var unit=(TranslationUnit)graph.root();
                final var object=find(graph,"object");final var u=find(graph,"u");final var item=find(graph,"item");
                final var p=find(graph,"p");final var q=find(graph,"q");
                final var s=unit.classes().getFirst();final var fn=unit.functions().getFirst();final var block=fn.bodyOptional().orElseThrow();
                for(final var decl:List.of(object,u,item,p)) {
                    final var group=group(graph,decl);final var actual=group.namedClassSpecifier().orElseThrow();
                    final Scope owner=graph.scope(decl==item?s:decl==p?block:unit).orElseThrow();
                    checkCommittedShape(graph,group,actual,owner);
                    final var field=assertInstanceOf(Declaration.class,actual.members().getLast()).declarators().getFirst();
                    assertEquals(Set.of(graph.scope(actual).orElseThrow()),graph.incoming(field,Relation.DECLARES));
                    assertEquals(ComputedType.Kind.INT,type(graph,field).kind());
                    assertTrue(targets(graph,field,Relation.CFG_NEXT).isEmpty());
                }
                assertTrue(group(graph,object).isConst());
                assertEquals(StorageClass.EXTERN,group(graph,object).storageClass().orElseThrow());
                assertEquals(DeclarationKind.DECLARATION_ONLY,graph.declarationKind(object).orElseThrow());
                assertEquals(StorageClass.STATIC,group(graph,u).storageClass().orElseThrow());
                assertSame(group(graph,p),group(graph,q));assertEquals(1,p.pointers().size());
                assertEquals(ComputedType.Kind.INT,type(graph,find(graph,"tail")).kind());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void earlierNamedTypeRemainsExactAndActualBodyCompletesLaterUses() throws Exception {
        final String source="struct A; A* before; struct A{int x;} object; A* after; struct A* marked; struct A; int tail;";
        try(var parser=new Parser(Language.CPP03)) {
            for(final Graph graph:variants(parser.parse(source))) {
                final var unit=(TranslationUnit)graph.root();
                final var earlier=unit.classes().getFirst();final var later=unit.classes().getLast();
                final var before=find(graph,"before");
                assertEquals(Set.of(earlier),targets(graph,group(graph,before).typeIdentifier().orElseThrow(),Relation.REFERS_TO));
                assertEquals(Set.of(type(graph,earlier)),targets(graph,type(graph,before),Relation.TYPE_ELEMENT));
                final var actual=group(graph,find(graph,"object")).namedClassSpecifier().orElseThrow();
                checkCommittedShape(graph,group(graph,find(graph,"object")),actual,graph.scope(unit).orElseThrow());
                for(final var name:List.of("after","marked")) {
                    final var decl=find(graph,name);final var token=group(graph,decl).typeIdentifier().orElseThrow();
                    assertEquals(Set.of(actual),targets(graph,token,Relation.REFERS_TO));
                    assertSame(type(graph,before),type(graph,decl));
                }
                assertSame(type(graph,earlier),type(graph,later));
                assertTrue(graph.incoming(later,Relation.TYPE_DECLARATION).isEmpty());
                assertTrue(graph.identifierDeclarationClaims().isEmpty());
                assertEquals(ComputedType.Kind.INT,type(graph,find(graph,"tail")).kind());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void actualOwnClassAndLaterElaboratedNameShareOneAnchor() throws Exception {
        final String source="struct C{ C* self; int x;} object; struct C* late; int tail;";
        try(var parser=new Parser(Language.CPP03)) {
            for(final Graph graph:variants(parser.parse(source))) {
                final var actual=group(graph,find(graph,"object")).namedClassSpecifier().orElseThrow();
                checkCommittedShape(graph,group(graph,find(graph,"object")),actual,graph.scope(graph.root()).orElseThrow());
                for(final var name:List.of("self","late")) {
                    final var d=find(graph,name);final var token=group(graph,d).typeIdentifier().orElseThrow();
                    assertEquals(Set.of(actual),targets(graph,token,Relation.REFERS_TO));
                    assertEquals(Set.of(type(graph,actual)),targets(graph,type(graph,d),Relation.TYPE_ELEMENT));
                    assertTrue(graph.incoming(token,Relation.DECLARES).isEmpty());
                }
                assertEquals(ComputedType.Kind.INT,type(graph,find(graph,"x")).kind());
                assertEquals(ComputedType.Kind.INT,type(graph,find(graph,"tail")).kind());
                assertTrue(graph.identifierDeclarationClaims().isEmpty());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void actualBlockChoiceBeforeAndAfterUseTheirOwnProvedInlineCategory() throws Exception {
        final String source="struct A {}; void f(){A* before; struct A{int x;} object; A* after; struct A* marked; {int A=1; int n=2; A*n;}}";
        try(var parser=new Parser(Language.CPP03)) {
            for(final Graph graph:variants(parser.parse(source))) {
                final var unit=(TranslationUnit)graph.root();final var prior=unit.classes().getFirst();
                final var body=unit.functions().getFirst().bodyOptional().orElseThrow();
                final var before=assertInstanceOf(Declaration.class,body.statements().getFirst()).declarators().getFirst();
                assertEquals(Set.of(prior),targets(graph,group(graph,before).typeIdentifier().orElseThrow(),Relation.REFERS_TO));
                assertEquals(Set.of(type(graph,prior)),targets(graph,type(graph,before),Relation.TYPE_ELEMENT));
                final var inline=assertInstanceOf(Declaration.class,body.statements().get(1));
                checkCommittedShape(graph,inline,inline.namedClassSpecifier().orElseThrow(),graph.scope(body).orElseThrow());
                final var after=assertInstanceOf(Declaration.class,body.statements().get(2));
                final var afterToken=after.typeIdentifier().orElseThrow();
                final var afterDecl=after.declarators().getFirst();
                assertEquals("A* after;",text(source,after));
                assertEquals("A",text(source,afterToken));assertEquals(58,afterToken.fragment().orElseThrow().begin().offset());
                assertEquals(23,afterToken.property(Properties.TOKEN_ORDINAL).orElseThrow());
                assertEquals(25,afterDecl.property(Properties.TOKEN_ORDINAL).orElseThrow());
                assertEquals(26,afterDecl.property(Properties.DECLARATION_ORDER).orElseThrow());
                assertEquals(66,graph.property(afterDecl,Properties.DECLARATION_OFFSET).orElseThrow());
                assertEquals(Set.of(graph.scope(body).orElseThrow()),graph.incoming(afterDecl,Relation.DECLARES));
                assertEquals(DeclarationKind.DEFINITION,graph.declarationKind(afterDecl).orElseThrow());
                final var marked=assertInstanceOf(Declaration.class,body.statements().get(3));
                final var actual=inline.namedClassSpecifier().orElseThrow();
                assertEquals(Set.of(actual),targets(graph,marked.typeIdentifier().orElseThrow(),Relation.REFERS_TO));
                assertEquals(Set.of(type(graph,actual)),targets(graph,type(graph,marked.declarators().getFirst()),Relation.TYPE_ELEMENT));
                assertNotSame(type(graph,prior),type(graph,actual));
                assertEquals(Set.of(actual),targets(graph,afterToken,Relation.REFERS_TO));
                final var markedDecl=marked.declarators().getFirst();
                assertSame(type(graph,markedDecl),type(graph,afterDecl));assertNotSame(type(graph,before),type(graph,afterDecl));
                assertTrue(graph.identifierDeclarationClaims().isEmpty());
                final var inner=assertInstanceOf(Block.class,body.statements().getLast());
                final var expression=assertInstanceOf(ExpressionStatement.class,inner.statements().getLast());
                final var multiply=assertInstanceOf(BinaryOperator.class,expression.expression().orElseThrow());
                final var valueA=assertInstanceOf(Declaration.class,inner.statements().getFirst()).declarators().getFirst();
                final var valueN=assertInstanceOf(Declaration.class,inner.statements().get(1)).declarators().getFirst();
                final var initA=valueA.initializer().orElseThrow();final var initN=valueN.initializer().orElseThrow();
                assertEquals(Set.of(afterDecl),targets(graph,inline.declarators().getFirst(),Relation.CFG_NEXT));
                assertEquals(Set.of(markedDecl),targets(graph,afterDecl,Relation.CFG_NEXT));
                assertEquals(Set.of(initA),targets(graph,markedDecl,Relation.CFG_NEXT));
                assertEquals(Set.of(valueA),targets(graph,initA,Relation.CFG_NEXT));
                assertEquals(Set.of(initN),targets(graph,valueA,Relation.CFG_NEXT));
                assertEquals(Set.of(valueN),targets(graph,initN,Relation.CFG_NEXT));
                final Node unordered=targets(graph,valueN,Relation.CFG_NEXT).iterator().next();
                assertEquals(Set.of(multiply.left(),multiply.right()),targets(graph,unordered,Relation.CFG_EVALUATES));
                assertEquals(Set.of(multiply),targets(graph,unordered,Relation.CFG_NEXT));
                assertEquals(targets(graph,unit.functions().getFirst(),Relation.HAS_EXIT),targets(graph,multiply,Relation.CFG_NEXT));
                assertEquals(Set.of(valueA),targets(graph,initA,Relation.DFG_INITIALIZES));
                assertEquals(Set.of(valueN),targets(graph,initN,Relation.DFG_INITIALIZES));
                assertEquals(Set.of(multiply.left()),targets(graph,valueA,Relation.DFG_READ));
                assertEquals(Set.of(multiply.right()),targets(graph,valueN,Relation.DFG_READ));
                assertTrue(graph.edges(afterDecl).stream().noneMatch(e->e.relation().name().startsWith("DFG_")));
                assertTrue(graph.nodes().stream().filter(n->n!=initA && n!=initN && n!=valueA && n!=valueN)
                    .allMatch(n->graph.edges(n).stream().noneMatch(e->e.relation().name().startsWith("DFG_"))));
            }
        }
    }

    @Test
    void provedAliasCategoryUsesActualAliasAndPublicTypeOnly() throws Exception {
        final String source="void f(){typedef struct A{} Alias; Alias* next; struct A* p; int tail;}";
        try(var parser=new Parser(Language.CPP03)) {
            for(final Graph graph:variants(parser.parse(source))) {
                final var body=((TranslationUnit)graph.root()).functions().getFirst().bodyOptional().orElseThrow();
                final var group=assertInstanceOf(Declaration.class,body.statements().getFirst());
                final var alias=group.declarators().getFirst();
                checkCommittedShape(graph,group,group.namedClassSpecifier().orElseThrow(),graph.scope(body).orElseThrow());
                assertEquals(DeclarationKind.TYPE_ALIAS,graph.declarationKind(alias).orElseThrow());
                final var choice=assertInstanceOf(Declaration.class,body.statements().get(1));
                final var written=choice.typeIdentifier().orElseThrow();final var next=choice.declarators().getFirst();
                assertEquals("Alias* next;",text(source,choice));assertEquals("Alias",text(source,written));
                assertEquals(35,written.fragment().orElseThrow().begin().offset());
                assertEquals(12,written.property(Properties.TOKEN_ORDINAL).orElseThrow());
                assertEquals(14,next.property(Properties.TOKEN_ORDINAL).orElseThrow());
                assertEquals(15,next.property(Properties.DECLARATION_ORDER).orElseThrow());
                assertEquals(46,graph.property(next,Properties.DECLARATION_OFFSET).orElseThrow());
                assertEquals(Set.of(graph.scope(body).orElseThrow()),graph.incoming(next,Relation.DECLARES));
                assertEquals(DeclarationKind.DEFINITION,graph.declarationKind(next).orElseThrow());
                assertEquals(Set.of(alias),targets(graph,written,Relation.REFERS_TO));
                final var actual=group.namedClassSpecifier().orElseThrow();
                assertSame(type(graph,actual),type(graph,alias));
                final var p=find(graph,"p");
                assertEquals(Set.of(actual),targets(graph,group(graph,p).typeIdentifier().orElseThrow(),Relation.REFERS_TO));
                assertEquals(Set.of(type(graph,actual)),targets(graph,type(graph,p),Relation.TYPE_ELEMENT));
                assertSame(type(graph,p),type(graph,next));
                assertTrue(graph.identifierDeclarationClaims().isEmpty());
                final var tail=find(graph,"tail");assertEquals(ComputedType.Kind.INT,type(graph,tail).kind());
                final var f=((TranslationUnit)graph.root()).functions().getFirst();
                final var entry=targets(graph,f,Relation.HAS_ENTRY).iterator().next();
                assertEquals(Set.of(next),targets(graph,entry,Relation.CFG_NEXT));
                assertEquals(Set.of(p),targets(graph,next,Relation.CFG_NEXT));
                assertEquals(Set.of(tail),targets(graph,p,Relation.CFG_NEXT));
                assertEquals(targets(graph,f,Relation.HAS_EXIT),targets(graph,tail,Relation.CFG_NEXT));
                assertTrue(graph.nodes().stream().allMatch(n->graph.edges(n).stream().noneMatch(e->e.relation().name().startsWith("DFG_"))));
            }
        }
    }

    @Test
    void mixedFundamentalAndForbiddenHeaderNeverCreateAnInlineBody() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            for(final String source:List.of("int struct A{} bad; int tail;","struct A{} int bad; int tail;",
                "void f(){int union A{} bad; int tail;}")) {
                final var graph=parser.parse(source);
                assertTrue(graph.treeNodes().stream().noneMatch(CppClass.class::isInstance));
                final var errors=DiagnosticCollector.collect(graph);assertEquals(1,errors.size());
                final var error=errors.getFirst();
                assertEquals(DiagnosticCodes.INVALID_TYPE_SPECIFIERS,error.code());
                assertEquals("incompatibleTypeSpecifiers",error.parameters().getLast());
                assertEquals(source.startsWith("int")?"struct":source.startsWith("struct")?"int":"union",text(source,error));
                assertEquals(ComputedType.Kind.INT,type(graph,find(graph,"tail")).kind());
            }
            final var header=parser.parse("void f(){class R {int x;} bad(); int tail;}");
            assertTrue(header.treeNodes().stream().noneMatch(CppClass.class::isInstance));
            assertEquals(ComputedType.Kind.INT,type(header,find(header,"tail")).kind());
            assertTrue(DiagnosticCollector.collect(header).stream().anyMatch(d->d.code().equals("syntax.typeDefinitionInFunctionHeader")));
        }
    }

    @Test
    void pendingClassDoesNotExposeOuterCallableEvenWithForgedImportedCandidate() throws Exception {
        final String source="int A(); void f(){A(); struct A{} object; A();}";
        try(var parser=new Parser(Language.CPP03)) {
            final var graph=parser.parse(source);
            final var calls=graph.treeNodes().stream().filter(NamedCall.class::isInstance).map(NamedCall.class::cast)
                .filter(call->call.name().equals("A"))
                .sorted(java.util.Comparator.comparingInt(call->call.fragment().orElseThrow().begin().offset())).toList();
            assertEquals(2,calls.size());
            final var earlier=calls.getFirst();final var late=calls.getLast();
            final var target=((TranslationUnit)graph.root()).functions().getFirst();
            assertEquals(com.kniazkov.cpg.graph.CallLookupResult.Status.FOUND,graph.callLookup(earlier).orElseThrow().status());
            assertEquals(com.kniazkov.cpg.graph.CallLookupResult.Status.HIDDEN,graph.callLookup(late).orElseThrow().status());
            assertTrue(targets(graph,late,Relation.CALLS).isEmpty());
            assertTrue(targets(graph,late,Relation.CALL_CANDIDATE).isEmpty());
            final var clazz=group(graph,find(graph,"object")).namedClassSpecifier().orElseThrow();
            assertNotNull(InlineClassWitness.committed(graph,clazz));
            assertEquals(Set.of(InlineClassWitness.committed(graph,clazz).scope()),targets(graph,late,Relation.CALL_LOOKUP_SCOPE));
            final var b=Graph.builder().setRoot(graph.root());
            for(final Node node:graph.nodes()) {
                for(final Edge edge:graph.edges(node)) if(node!=late || edge.relation()!=Relation.CALL_LOOKUP_SCOPE
                    && edge.relation()!=Relation.CALL_CANDIDATE) b.addEdge(node,edge);
                for(final var e:graph.properties(node).entrySet()) if(node.property(e.getKey()).isEmpty()
                    && (node!=late || !e.getKey().equals(Properties.CALL_LOOKUP_STATUS) && !e.getKey().equals(Properties.CALL_CANDIDATE_COUNT))) {
                    add(b,node,e.getKey(),e.getValue());
                }
            }
            final var forged=b.addProperty(late,Properties.CALL_LOOKUP_STATUS,"FOUND")
                .addProperty(late,Properties.CALL_CANDIDATE_COUNT,1)
                .addEdge(late,graph.scope(graph.root()).orElseThrow(),Relation.CALL_LOOKUP_SCOPE)
                .addEdge(late,target,Relation.CALL_CANDIDATE).create();
            for(final Graph variant:variants(forged)) {
                final var actual=variant.treeNodes().stream().filter(NamedCall.class::isInstance).map(NamedCall.class::cast)
                    .filter(call->call.name().equals("A"))
                    .max(java.util.Comparator.comparingInt(call->call.fragment().orElseThrow().begin().offset())).orElseThrow();
                assertTrue(variant.callLookup(actual).isEmpty());
            }
        }
    }

    @Test
    void selectedModesAndReadbackKeepOnlyActualSyntaxAndPermittedOrdinaryFacts() throws Exception {
        for(final AnalysisResult result:List.of(AnalysisResult.SCOPES,AnalysisResult.DECLARATIONS,
            AnalysisResult.REFERS_TO,AnalysisResult.HAS_TYPE,AnalysisResult.CFG,AnalysisResult.DIAGNOSTICS)) {
            try(var parser=new Parser(ParserConfiguration.builder(Language.CPP03).analysis(result).build())) {
                for(final Graph graph:variants(parser.parse(GOAT))) {
                    final var s=((TranslationUnit)graph.root()).classes().getFirst();
                    final var group=assertInstanceOf(Declaration.class,s.members().getFirst());
                    final var actual=group.namedClassSpecifier().orElseThrow();
                    final boolean declared=result==AnalysisResult.DECLARATIONS || result==AnalysisResult.REFERS_TO
                        || result==AnalysisResult.HAS_TYPE;
                    assertEquals(declared,InlineClassWitness.committed(graph,actual)!=null);
                    assertEquals(declared?Set.of(graph.scope(s).orElseThrow()):Set.of(),graph.incoming(actual,Relation.DECLARES));
                    assertTrue(targets(graph,actual,Relation.LINKAGE_TYPEDEF).isEmpty());
                    if(result==AnalysisResult.HAS_TYPE) {
                        assertEquals(Set.of(actual),targets(graph,type(graph,actual),Relation.TYPE_DECLARATION));
                        assertSame(type(graph,actual),type(graph,group.declarators().getFirst()));
                    } else {
                        assertTrue(graph.incoming(actual,Relation.TYPE_DECLARATION).isEmpty());
                        assertTrue(targets(graph,actual,Relation.HAS_TYPE).isEmpty());
                        assertTrue(targets(graph,group.declarators().getFirst(),Relation.HAS_TYPE).isEmpty());
                    }
                    assertTrue(graph.identifierDeclarationClaims().isEmpty());
                    if (result==AnalysisResult.HAS_TYPE) assertEquals(ComputedType.Kind.INT,type(graph,find(graph,"tail")).kind());
                }
            }
        }
    }

    @Test
    void malformedWireForwardsBothNeitherAndSyntheticNameRejected() throws Exception {
        final var member=new Declarator(null,"value");
        final var body=new CppClass(null,"A",List.of(new Declaration(null,"int",List.of(member))));
        final var alias=new Declarator(null,"Alias");
        final var group=Declaration.withNamedClassSpecifier(null,body,"class A {int value;}",false,false,true,
            List.of(alias),null,"typedef class A {int value;}");
        assertTrue(group.namedType().isEmpty());assertTrue(group.classSpecifier().isEmpty());
        assertSame(body,group.namedClassSpecifier().orElseThrow());
        assertTrue(body.type().isSubtypeOf(CppClassSpecifierType.INSTANCE));
        assertTrue(CppAnonymousClassSpecifier.TYPE.isSubtypeOf(CppClassSpecifierType.INSTANCE));
        final var forward=new CppClass(null,"A",List.of(),NameOrder.ABSENT,CppClass.Key.STRUCT,false);
        assertThrows(IllegalArgumentException.class,()->Declaration.withNamedClassSpecifier(null,forward,"struct A",false,false,true,List.of(alias),null,null));
        final var builder=Declaration.TYPE.builder();assertTrue(builder.setChildren(Identifiers.DECLARATOR,List.of(alias)));
        assertFalse(builder.setChildren(Identifiers.CLASS_SPECIFIER,List.of(forward)));
        assertTrue(builder.setChildren(Identifiers.CLASS_SPECIFIER,List.of(body)));
        assertTrue(builder.setProperty(Properties.TYPE_SPELLING,"class A {int value;}"));
        assertTrue(builder.valid());
        assertTrue(builder.setProperty(Properties.TYPE_NAME,"A"));assertFalse(builder.valid());
        final String wire=GraphSerializer.serialize(Graph.builder().setRoot(group).create());
        assertEquals(wire,GraphSerializer.serialize(GraphDeserializer.deserializeOrThrow(wire)));
        final var neither=Json.parse(wire).objectValueOrThrow();
        assertNotNull(neither.get("root").objectValueOrThrow().get("children").objectValueOrThrow().remove("classSpecifier"));
        assertTrue(GraphDeserializer.deserialize(neither.toString()).isEmpty());
        assertThrows(IllegalArgumentException.class,()->Graph.builder().setRoot(group).addProperty(group,Properties.NAME,"A"));
        assertThrows(IllegalArgumentException.class,()->Graph.builder().setRoot(group).addProperty(group,Properties.TYPE_NAME,"A"));
        final var legacyDeclaration=new Declaration(null,"int",List.of(new Declarator(null,"n")));
        final String old=GraphSerializer.serialize(Graph.builder().setRoot(legacyDeclaration).create());
        assertEquals(old,GraphSerializer.serialize(GraphDeserializer.deserializeOrThrow(old)));
    }

    @Test
    void malformedImportedClaimCannotCreateInlineTypeOrExposeLaterName() throws Exception {
        final String source="struct C{} object; struct C* p; int tail;";
        try(var parser=new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build());
            var workers=Executors.newSingleThreadExecutor()) {
            final var scoped=GraphPassGroup.run(parser.parse(source),List.of(new ScopePass()),workers);
            final var original=GraphPassGroup.run(scoped,List.of(new DeclarationPass()),workers);final var actual=group(original,find(original,"object")).namedClassSpecifier().orElseThrow();
            final var owner=original.scope(original.root()).orElseThrow();
            final var forged=copy(original,(node,edge)->true).addEdge(owner,actual,Relation.DECLARES)
                .addProperty(actual,Properties.DECLARATION_KIND,DeclarationKind.TYPE_DEFINITION.name()).create();
            for(final Graph graph:variants(forged)) {
                final var child=group(graph,find(graph,"object")).namedClassSpecifier().orElseThrow();
                assertNull(ClassNameIndex.anchor(graph,child));
                final var retyped=GraphPassGroup.run(graph,List.of(new DeclarationTypePass()),workers);
                assertTrue(targets(retyped,child,Relation.HAS_TYPE).isEmpty());
                assertTrue(retyped.incoming(child,Relation.TYPE_DECLARATION).isEmpty());
                assertTrue(targets(retyped,find(graph,"p"),Relation.HAS_TYPE).isEmpty());
                assertTrue(retyped.identifierDeclarationClaims().isEmpty());
            }
        }
    }

    private static Graph.Builder copy(final Graph graph,final BiPredicate<Node,Edge> include) {
        final var b=Graph.builder().setRoot(graph.root());
        for(final Node node:graph.nodes()) {
            for(final Edge edge:graph.edges(node)) if(include.test(node,edge)) b.addEdge(node,edge);
            for(final var e:graph.properties(node).entrySet()) if(node.property(e.getKey()).isEmpty()) add(b,node,e.getKey(),e.getValue());
        }
        return b;
    }
    private static <T> void add(final Graph.Builder b,final Node node,final Property<T> key,final Object value) {
        b.addProperty(node,key,key.valueType().cast(value));
    }
    private static List<Graph> variants(final Graph graph) throws Exception {
        return List.of(graph,GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph)));
    }
    private static Declarator find(final Graph graph,final String name) {
        return graph.treeNodes().stream().filter(Declarator.class::isInstance).map(Declarator.class::cast)
            .filter(item->item.name().equals(name)).findFirst().orElseThrow();
    }
    private static Declaration group(final Graph graph,final Declarator item) {
        return assertInstanceOf(Declaration.class,graph.parent(item).orElseThrow());
    }
    private static Set<Node> targets(final Graph graph,final Node node,final Relation relation) {
        return graph.edges(node).stream().filter(edge->edge.relation()==relation).map(Edge::node).collect(java.util.stream.Collectors.toSet());
    }
    private static ComputedType type(final Graph graph,final Node node) {
        final var types=targets(graph,node,Relation.HAS_TYPE);assertEquals(1,types.size(),node.toString());
        return assertInstanceOf(ComputedType.class,types.iterator().next());
    }
    private static String text(final String source,final Node node) {
        final var f=node.fragment().orElseThrow();return source.substring(f.begin().offset(),f.end().offset());
    }
    @Test
    void sameNameDerivedAliasRetainsActualSyntaxWithoutClaim() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            for(final Graph graph:variants(parser.parse("struct S { typedef struct A {} *A; }; int tail;"))) {
                final var s=((TranslationUnit)graph.root()).classes().getFirst();
                final var group=assertInstanceOf(Declaration.class,s.members().getFirst());
                checkShape(graph,group,group.namedClassSpecifier().orElseThrow(),graph.scope(s).orElseThrow());
                assertEquals(ComputedType.Kind.INT,type(graph,find(graph,"tail")).kind());
            }
        }
    }

    private static void checkCommittedShape(final Graph graph,final Declaration group,final CppClass actual,final Scope outer) {
        assertSame(group,graph.parent(actual).orElseThrow());
        assertSame(actual,group.inlineClassSpecifier().orElseThrow());
        assertTrue(group.namedType().isEmpty());assertTrue(group.classSpecifier().isEmpty());
        assertTrue(group.property(Properties.TYPE_NAME).isEmpty());assertTrue(group.typeIdentifier().isEmpty());
        assertTrue(graph.property(actual,Properties.TYPE_NAME).isEmpty());
        final var site=InlineClassWitness.committed(graph,actual);assertNotNull(site);
        assertEquals(DeclarationKind.TYPE_DEFINITION,graph.declarationKind(actual).orElseThrow());
        assertEquals(Set.of(outer),graph.incoming(actual,Relation.DECLARES));assertSame(outer,site.scope());
        assertEquals(Set.of(ClassNameIndex.anchor(graph,actual)),targets(graph,type(graph,actual),Relation.TYPE_DECLARATION));
        assertTrue(targets(graph,actual,Relation.LINKAGE_TYPEDEF).isEmpty());
        final var scope=graph.scope(actual).orElseThrow();assertNotSame(outer,scope);
        assertEquals(Set.of(outer),targets(graph,scope,Relation.PARENT_SCOPE));
        for(final var decl:group.declarators()) {
            assertEquals(Set.of(outer),graph.incoming(decl,Relation.DECLARES));
            final var computed=type(graph,decl);
            final var leaf=decl.pointers().isEmpty()?computed:assertInstanceOf(ComputedType.class,targets(graph,computed,Relation.TYPE_ELEMENT).iterator().next());
            if(group.isConst()) assertEquals(Set.of(type(graph,actual)),targets(graph,leaf,Relation.TYPE_UNQUALIFIED));
            else assertSame(type(graph,actual),leaf);
        }
    }
    private static void checkShape(final Graph graph,final Declaration group,final CppClass actual,final Scope outer) {
        assertSame(group,graph.parent(actual).orElseThrow());
        assertSame(actual,group.inlineClassSpecifier().orElseThrow());
        assertTrue(group.namedType().isEmpty());assertTrue(group.classSpecifier().isEmpty());
        assertTrue(group.property(Properties.TYPE_NAME).isEmpty());assertTrue(group.typeIdentifier().isEmpty());
        assertTrue(graph.property(actual,Properties.TYPE_NAME).isEmpty());assertTrue(graph.declarationKind(actual).isEmpty());
        assertTrue(graph.incoming(actual,Relation.DECLARES).isEmpty());assertTrue(graph.incoming(actual,Relation.TYPE_DECLARATION).isEmpty());
        assertTrue(targets(graph,actual,Relation.HAS_TYPE).isEmpty());assertTrue(targets(graph,actual,Relation.LINKAGE_TYPEDEF).isEmpty());
        final var scope=graph.scope(actual).orElseThrow();assertNotSame(outer,scope);
        assertEquals(Set.of(outer),targets(graph,scope,Relation.PARENT_SCOPE));
        for(final var decl:group.declarators()) {
            assertEquals(Set.of(outer),graph.incoming(decl,Relation.DECLARES));
            assertTrue(targets(graph,decl,Relation.HAS_TYPE).isEmpty());
        }
    }
}
