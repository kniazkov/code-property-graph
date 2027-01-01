/*
 * Copyright 2027 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.*;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.util.List;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;

class ElaboratedHeaderWireTest {
    private static final String SOURCE="class R; struct Q; union U; void f(class P*); "
        + "class R* result(struct Q* p, const union U*);";

    /** Prepared, independently written source and exact physical/token coordinates.
     * The parser intentionally does not yet parse these elaborated headers. */
    static Graph prepared(final boolean marked) {
        final var s=new StringSource("actual.cpp",SOURCE);
        final int f=SOURCE.indexOf("void f"), r=SOURCE.indexOf("class R*"), q=SOURCE.indexOf("struct Q*"), u=SOURCE.indexOf("const union U*");
        final int p=SOURCE.indexOf("class P*");
        final var pToken=new Identifier(s.fragment(p+6,p+7),"P",new NameOrder(13,null));
        final var qToken=new Identifier(s.fragment(q+7,q+8),"Q",new NameOrder(23,null));
        final var uToken=new Identifier(s.fragment(u+12,u+13),"U",new NameOrder(29,null));
        final var rToken=new Identifier(s.fragment(r+6,r+7),"R",new NameOrder(18,null));
        final Parameter pSlot=new Parameter(s.fragment(p,p+8),"P","class P*",null,NameOrder.ABSENT,"P *",
            null,null,null,CvQualifiers.NONE,pToken);
        final Parameter qSlot=new Parameter(s.fragment(q,q+11),"Q","struct Q*","p",new NameOrder(25,26),"Q *",
            null,null,null,CvQualifiers.NONE,qToken);
        final Parameter uSlot=new Parameter(s.fragment(u,u+14),"U","const union U*",null,NameOrder.ABSENT,"U const *",
            null,null,null,CvQualifiers.NONE,uToken);
        final var fSuffix=new FunctionSuffix(s.fragment(f+6,f+15),List.of(marked?pSlot.withElaboratedClassKey("class"):pSlot),null,null);
        final var fShape=new ParameterDeclarator(s.fragment(f+5,f+15),List.of(),null,List.of(fSuffix));
        final var fHeader=new Function(s.fragment(f,f+16),"f","void",fShape,"void","void",false,null,
            new NameOrder(10,16),"void",null,null,null,null);
        final var rSuffix=new FunctionSuffix(s.fragment(SOURCE.indexOf('(',r),SOURCE.length()-1),
            List.of(marked?qSlot.withElaboratedClassKey("struct"):qSlot,marked?uSlot.withElaboratedClassKey("union"):uSlot),null,null);
        final var rShape=new ParameterDeclarator(s.fragment(r+7,SOURCE.length()-1),
            List.of(new PointerSpecifier(s.fragment(r+7,r+8),CvQualifiers.NONE)),null,List.of(rSuffix));
        final var result=new Function(s.fragment(r,SOURCE.length()),"result","class R*",rShape,"R","class R",false,null,
            new NameOrder(20,32),"R *",null,null,rToken,null,marked?"class":null);
        return Graph.builder().setRoot(new TranslationUnit(s.fragment(0,SOURCE.length()),List.of(
            new CppClass(s.fragment(0,8),"R",List.of(),new NameOrder(1,2),CppClass.Key.CLASS,false),
            new CppClass(s.fragment(9,18),"Q",List.of(),new NameOrder(4,5),CppClass.Key.STRUCT,false),
            new CppClass(s.fragment(19,27),"U",List.of(),new NameOrder(7,8),CppClass.Key.UNION,false),fHeader,result))).create();
    }

    @Test
    void preparedActualReturnAndSlotsRetainOnlyOneWrittenIdentifier() throws Exception {
        final Graph graph=prepared(true);
        final var functions=((TranslationUnit)graph.root()).functions();
        final var f=functions.getFirst();final var r=functions.getLast();
        final var p=f.parameters().getFirst();final var q=r.parameters().getFirst();final var u=r.parameters().getLast();
        assertEquals("class",p.elaboratedClassKey().orElseThrow());assertEquals("class",r.elaboratedClassKey().orElseThrow());
        assertEquals("struct",q.elaboratedClassKey().orElseThrow());assertEquals("union",u.elaboratedClassKey().orElseThrow());
        assertTrue(f.elaboratedClassKey().isEmpty());assertTrue(p.name().isEmpty());assertEquals("p",q.name().orElseThrow());assertTrue(u.name().isEmpty());
        assertEquals("const union U*",u.typeSpelling());assertEquals("U const *",u.normalizedType());
        final var names=List.of("P","R","Q","U");final var ordinals=List.of(13,18,23,29);int index=0;
        for(final Node holder:List.of(p,r,q,u)) {
            final Identifier token=assertInstanceOf(Identifier.class,holder.children(Identifiers.TYPE_IDENTIFIER).getFirst());
            assertEquals(List.of(token),holder.children(Identifiers.TYPE_IDENTIFIER));
            assertSame(holder,graph.parent(token).orElseThrow());assertEquals(names.get(index),token.name());
            assertEquals(ordinals.get(index++),token.property(Properties.TOKEN_ORDINAL).orElseThrow());
            assertEquals(token.name(),token.fragment().orElseThrow().source().text(token.fragment().orElseThrow()));
        }
        assertSame(r.suffix().orElseThrow(),graph.parent(q).orElseThrow());
        assertSame(q.typeIdentifier().orElseThrow(),q.withElaboratedClassKey("struct").typeIdentifier().orElseThrow());
        assertTrue(graph.identifierDeclarationClaims().isEmpty());
        final String marked=GraphSerializer.serialize(graph),old=GraphSerializer.serialize(prepared(false));
        assertEquals(old,withoutExactlyFourKeys(marked));
        assertEquals(marked,GraphSerializer.serialize(GraphDeserializer.deserializeOrThrow(marked)));
        assertEquals(old,GraphSerializer.serialize(GraphDeserializer.deserializeOrThrow(old)));
    }

    @Test
    void preparedMetadataProducesOnlyActualAbsentSlotInDeclarationProducts() throws Exception {
        final var pipeline=AnalysisPipeline.forLanguage(Language.CPP03);
        final var modes=new java.util.ArrayList<String>(List.of("FULL","SYNTAX"));
        final var configurations=new java.util.ArrayList<ParserConfiguration>(List.of(ParserConfiguration.builder(Language.CPP03).build(),
            ParserConfiguration.builder(Language.CPP03).syntaxOnly().build()));
        for(final var result:AnalysisResult.values()) {modes.add(result.name());configurations.add(ParserConfiguration.builder(Language.CPP03).analysis(result).build());}
        try(var workers=Executors.newSingleThreadExecutor()) {
            for(int i=0;i<configurations.size();i++) {
                final String mode=modes.get(i);final var configuration=configurations.get(i);
                final Graph marked=pipeline.run(prepared(true),configuration,workers);
                final Graph old=pipeline.run(prepared(false),configuration,workers);
                final boolean declares=!List.of("SYNTAX","SCOPES","DIAGNOSTICS","CFG","CONSTANTS").contains(mode);
                final boolean typed=List.of("FULL","HAS_TYPE","DECLARATION_ENTITIES","CALLS","DFG","DEFAULT_ARGUMENTS").contains(mode);
                final var mf=((TranslationUnit)marked.root()).functions().getFirst();final var uf=((TranslationUnit)old.root()).functions().getFirst();
                final var p=mf.parameters().getFirst();final var token=p.typeIdentifier().orElseThrow();
                assertEquals(declares?List.of(token):List.of(),marked.identifierDeclarationClaims(),mode);
                assertTrue(old.identifierDeclarationClaims().isEmpty());
                if(!declares) assertEquals(GraphSerializer.serialize(old),withoutExactlyFourKeys(GraphSerializer.serialize(marked)),mode);
                else {
                    assertEquals(java.util.Set.of(marked.scope(marked.root()).orElseThrow()),marked.incoming(token,Relation.DECLARES));
                    assertEquals(com.kniazkov.cpg.graph.DeclarationKind.TYPE_DECLARATION,marked.declarationKind(token).orElseThrow());
                    assertEquals(token.property(Properties.TOKEN_ORDINAL).orElseThrow()+1,marked.property(token,Properties.DECLARATION_ORDER).orElseThrow());
                    assertTrue(ClassNameIndex.verifiedIntroducedOccurrence(marked,token));
                }
                assertTrue(marked.edges(token).stream().noneMatch(e->e.relation()==Relation.REFERS_TO));
                assertEquals(typed,marked.edges(token).stream().anyMatch(e->e.relation()==Relation.HAS_TYPE),mode);
                assertEquals(typed,marked.edges(p).stream().anyMatch(e->e.relation()==Relation.HAS_TYPE),mode);
                assertEquals(old.edges(uf).stream().filter(e->e.relation()==Relation.HAS_TYPE).map(e->e.node().properties()).toList(),
                    marked.edges(mf).stream().filter(e->e.relation()==Relation.HAS_TYPE).map(e->e.node().properties()).toList(),mode);
                final var markedResult=((TranslationUnit)marked.root()).functions().getLast();
                final var unmarkedResult=((TranslationUnit)old.root()).functions().getLast();
                final var markedHolders=List.of((Node)markedResult,markedResult.parameters().getFirst(),markedResult.parameters().getLast());
                final var oldHolders=List.of((Node)unmarkedResult,unmarkedResult.parameters().getFirst(),unmarkedResult.parameters().getLast());
                for(int j=0;j<markedHolders.size();j++) {
                    final Node actual=markedHolders.get(j), prior=oldHolders.get(j);
                    final Node actualToken=actual.children(Identifiers.TYPE_IDENTIFIER).getFirst(), priorToken=prior.children(Identifiers.TYPE_IDENTIFIER).getFirst();
                    assertTrue(marked.incoming(actualToken,Relation.DECLARES).isEmpty());
                    assertEquals(old.edges(priorToken).stream().filter(e->e.relation()==Relation.REFERS_TO).map(e->e.node().properties()).toList(),
                        marked.edges(actualToken).stream().filter(e->e.relation()==Relation.REFERS_TO).map(e->e.node().properties()).toList(),mode);
                    assertEquals(old.edges(prior).stream().filter(e->e.relation()==Relation.HAS_TYPE).map(e->e.node().properties()).toList(),
                        marked.edges(actual).stream().filter(e->e.relation()==Relation.HAS_TYPE).map(e->e.node().properties()).toList(),mode);
                }
                if(mode.equals("FULL")||mode.equals("REFERS_TO")) {
                    for(final Node holder:oldHolders) assertTrue(old.edges(holder.children(Identifiers.TYPE_IDENTIFIER).getFirst()).stream().anyMatch(e->e.relation()==Relation.REFERS_TO));
                }
                if(mode.equals("FULL")) {
                    assertTrue(marked.functionType(mf).isPresent());assertTrue(old.functionType(uf).isEmpty());
                    assertTrue(marked.functionType(markedResult).isPresent());
                    assertTrue(marked.edges(markedResult).stream().anyMatch(e->e.relation()==Relation.HAS_ENTITY));
                    assertTrue(old.edges(unmarkedResult).stream().anyMatch(e->e.relation()==Relation.HAS_FUNCTION_TYPE));
                    assertTrue(old.edges(unmarkedResult).stream().anyMatch(e->e.relation()==Relation.HAS_ENTITY));
                }
            }
        }
    }

    @Test
    void invalidMissingNestedAliasAndAmbiguousMetadataRejected() throws Exception {
        final var legacy=new Parameter(null,"P","class P*",null);
        assertTrue(legacy.elaboratedClassKey().isEmpty());
        assertTrue(new Function(null,"f","class R*",List.of(legacy),false,null).elaboratedClassKey().isEmpty());
        assertThrows(IllegalArgumentException.class,()->legacy.withElaboratedClassKey("class"));
        assertFalse(Parameter.TYPE.builder().setProperty(Properties.ELABORATED_CLASS_KEY,"enum"));
        assertFalse(Function.TYPE.builder().setProperty(Properties.ELABORATED_CLASS_KEY,"invalid"));
        final var noIdentifier=Parameter.TYPE.builder();assertTrue(noIdentifier.setProperty(Properties.TYPE_NAME,"P"));
        assertTrue(noIdentifier.setProperty(Properties.ELABORATED_CLASS_KEY,"class"));assertFalse(noIdentifier.valid());
        final var functionNoIdentifier=Function.TYPE.builder();assertTrue(functionNoIdentifier.setProperty(Properties.NAME,"f"));
        assertTrue(functionNoIdentifier.setProperty(Properties.RETURN_TYPE_NAME,"P"));assertTrue(functionNoIdentifier.setProperty(Properties.ELABORATED_CLASS_KEY,"class"));assertFalse(functionNoIdentifier.valid());
        final var result=((TranslationUnit)prepared(true).root()).functions().getLast();
        final Parameter q=result.parameters().getFirst();
        assertThrows(IllegalArgumentException.class,()->q.withElaboratedClassKey("enum"));
        final var nested=new Parameter(q.fragment().orElseThrow(),q.typeName(),q.typeSpelling(),q.name().orElseThrow(),NameOrder.from(q),q.normalizedType(),null,null,
            new ParameterDeclarator(q.fragment().orElseThrow(),List.of(),null,List.of(result.suffix().orElseThrow())),CvQualifiers.NONE,q.typeIdentifier().orElseThrow());
        assertThrows(IllegalArgumentException.class,()->nested.withElaboratedClassKey("struct"));
        final var alias=Function.TYPE.builder();assertTrue(alias.setProperty(Properties.ELABORATED_CLASS_KEY,"class"));
        assertTrue(alias.setChildren(Identifiers.ALIAS_DECLARATOR,List.of(q.typeIdentifier().orElseThrow())));assertFalse(alias.valid());
        try(var parser=new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build())) {
            final Graph raw=parser.parse("void ambiguous(int (T));");
            final var parameter=((TranslationUnit)raw.root()).functions().getFirst().parameters().getFirst();
            assertInstanceOf(AmbiguousParameter.class,parameter);
            assertThrows(IllegalArgumentException.class,()->parameter.withElaboratedClassKey("class"));
        }
    }

    @Test
    void rawPublicGrammarRetainsActualMetadataAndHistoricalJsonRemainsUnchanged() throws Exception {
        try(var parser=new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build())) {
            final Graph raw=parser.parse(SOURCE);
            final var holders=raw.treeNodes().stream().filter(n->(n instanceof Function || n instanceof Parameter)
                && n.property(Properties.ELABORATED_CLASS_KEY).isPresent()).toList();
            assertEquals(4,holders.size());assertTrue(raw.identifierDeclarationClaims().isEmpty());
            for(final var holder:holders) {
                final var token=assertInstanceOf(Identifier.class,holder.children(Identifiers.TYPE_IDENTIFIER).getFirst());
                assertEquals(List.of(token),holder.children(Identifiers.TYPE_IDENTIFIER));
                assertEquals(token.name(),token.fragment().orElseThrow().source().text(token.fragment().orElseThrow()));
                assertTrue(token.property(Properties.TOKEN_ORDINAL).isPresent());
            }
            final Graph direct=parser.parse("void f(class P*);");
            final var parameter=((TranslationUnit)direct.root()).functions().getFirst().parameters().getFirst();
            assertEquals("class",parameter.elaboratedClassKey().orElseThrow());assertTrue(direct.identifierDeclarationClaims().isEmpty());
            final String old=GraphSerializer.serialize(parser.parse("void f(P*); R* g(Q*);"));
            assertFalse(old.contains("elaboratedClassKey"));assertEquals(old,GraphSerializer.serialize(GraphDeserializer.deserializeOrThrow(old)));
        }
    }

    private static String withoutExactlyFourKeys(final String marked) {
        // Verify the exact number of added standalone serialized property lines;
        // compare every other byte, including syntax, graph properties and edges.
        final String pattern="(?m)^ +\\\"elaboratedClassKey\\\": \\\"(?:class|struct|union)\\\",\\R";
        assertEquals(4,java.util.regex.Pattern.compile(pattern).matcher(marked).results().count());
        return marked.replaceAll(pattern,"");
    }
}
