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
import com.kniazkov.cpg.graph.DeclarationKind;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Identifier;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Parameter;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.AmbiguousStatement;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.SyntaxError;
import java.util.List;
import org.junit.jupiter.api.Test;

class ElaboratedHeaderMetadataTest {
    private static final String GOAT="void f(class P*); class R* result(struct Q* p, const union U*);";

    @Test
    void actualDirectHeaderRetainsOneWrittenTokenPerSlot() throws Exception {
        try(var parser=new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build())) {
            final Graph graph=parser.parse(GOAT);
            final var functions=((TranslationUnit)graph.root()).functions();
            assertEquals(2,functions.size());
            final Function f=functions.getFirst(), result=functions.getLast();
            final Parameter p=f.parameters().getFirst(), q=result.parameters().getFirst(), u=result.parameters().getLast();
            assertTrue(f.elaboratedClassKey().isEmpty());
            assertEquals("class",p.elaboratedClassKey().orElseThrow());
            assertEquals("class",result.elaboratedClassKey().orElseThrow());
            assertEquals("struct",q.elaboratedClassKey().orElseThrow());
            assertEquals("union",u.elaboratedClassKey().orElseThrow());
            assertTrue(p.name().isEmpty());assertEquals("p",q.name().orElseThrow());assertTrue(u.name().isEmpty());
            assertEquals("const union U*",u.typeSpelling());
            for(final var entry:List.of(p,result,q,u)) {
                final Identifier token=entry instanceof Function fun?fun.typeIdentifier().orElseThrow():((Parameter)entry).typeIdentifier().orElseThrow();
                assertEquals(List.of(token),entry.children(Identifiers.TYPE_IDENTIFIER));
                assertSame(entry,graph.parent(token).orElseThrow());
                final var written=token.fragment().orElseThrow();
                assertEquals(token.name(),GOAT.substring(written.begin().offset(),written.end().offset()));
                assertTrue(token.property(Properties.TOKEN_ORDINAL).isPresent());
            }
            assertTrue(p.typeIdentifier().orElseThrow().property(Properties.TOKEN_ORDINAL).orElseThrow()
                < result.typeIdentifier().orElseThrow().property(Properties.TOKEN_ORDINAL).orElseThrow());
            assertSame(result.suffix().orElseThrow(),graph.parent(q).orElseThrow());
            assertSame(q.typeIdentifier().orElseThrow(),q.withElaboratedClassKey("struct").typeIdentifier().orElseThrow());
            assertTrue(graph.identifierDeclarationClaims().isEmpty());
            final String json=GraphSerializer.serialize(graph);
            assertEquals(json,GraphSerializer.serialize(GraphDeserializer.deserializeOrThrow(json)));
        }
    }

    @Test
    void publicIntroductionRespectsSelectedDeclarationPrerequisites() throws Exception {
        for(final var mode:List.of(AnalysisResult.CFG,AnalysisResult.SCOPES,AnalysisResult.DECLARATIONS,
            AnalysisResult.REFERS_TO,AnalysisResult.HAS_TYPE,AnalysisResult.DIAGNOSTICS,AnalysisResult.CALLS,
            AnalysisResult.CALL_LOOKUP,AnalysisResult.DFG,AnalysisResult.DECLARATION_ENTITIES)) {
            try(var parser=new Parser(ParserConfiguration.builder(Language.CPP03).analysis(mode).build())) {
                final Graph graph=parser.parse(GOAT);
                assertEquals(4,metadata(graph).size());
                final boolean declarations=mode!=AnalysisResult.CFG && mode!=AnalysisResult.SCOPES && mode!=AnalysisResult.DIAGNOSTICS;
                final boolean typed=List.of(AnalysisResult.HAS_TYPE,AnalysisResult.CALLS,AnalysisResult.DFG,AnalysisResult.DECLARATION_ENTITIES).contains(mode);
                for(final Graph actual:List.of(graph,GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph)))) {
                    assertEquals(4,metadata(actual).size());assertEquals(declarations?4:0,actual.identifierDeclarationClaims().size(),mode.name());
                    for(final Node holder:metadata(actual)) {
                        final Identifier token=(Identifier)holder.children(Identifiers.TYPE_IDENTIFIER).getFirst();
                        if(declarations) assertAnchor(actual,token);
                        else assertTrue(actual.incoming(token,Relation.DECLARES).isEmpty());
                        assertEquals(typed,!targets(actual,token,Relation.HAS_TYPE).isEmpty(),mode.name());
                        assertTrue(actual.edges(token).stream().noneMatch(edge->edge.relation()==Relation.REFERS_TO
                            || edge.relation()==Relation.CFG_NEXT || edge.relation()==Relation.CALLS));
                    }
                }
            }
        }
    }

    @Test
    void unsupportedContextsAndRecoveryNeverGainMetadata() throws Exception {
        try(var parser=new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build())) {
            for(final String source:List.of("struct M{class R* m(class P*);};", "void f(){class R* inner(class P*);}",
                "void nested(void (*p)(class N*));", "class R* (*nested())(class N*);", "void f(enum E*);",
                "void f(class P (name));", "void f(class P* p,);", "namespace geom { void draw(class Local* p) {} }",
                "void f(class P*p){return +;}")) {
                assertTrue(metadata(parser.parse(source)).isEmpty(),source);
            }
            final var mixed=parser.parse("void f(class P*,void (*p)(class N*), const struct Q*);");
            assertTrue(metadata(mixed).isEmpty(),"a nested elaborated key rejects the entire trial rather than silently losing it");
            final var ordinaryNested=parser.parse("void f(class P*,void (*p)(int), const struct Q*);");
            final var ordered=((TranslationUnit)ordinaryNested.root()).functions().getFirst().parameters();
            assertEquals(3,ordered.size());assertEquals(2,metadata(ordinaryNested).size());
            assertEquals("P",ordered.getFirst().typeIdentifier().orElseThrow().name());
            assertEquals("Q",ordered.getLast().typeIdentifier().orElseThrow().name());
            assertTrue(ordered.get(1).elaboratedClassKey().isEmpty());
            for(final String source:List.of("void f(class N::P*);","struct S{friend void f(class P*);};",
                "template<class T> void f(class P*);","namespace geom { void draw(class Local* p) {} }")) {
                assertTrue(metadata(parser.parse(source)).isEmpty(),source);
            }
        }
    }

    @Test
    void historicalConstructorsAndWireBuildersDoNotGuessKeys() throws Exception {
        final var legacy=new Parameter(null,"P","class P*",null);
        assertTrue(legacy.elaboratedClassKey().isEmpty());
        final var legacyFunction=new Function(null,"f","class R*",List.of(legacy),false,null);
        assertTrue(legacyFunction.elaboratedClassKey().isEmpty());
        assertFalse(Parameter.TYPE.builder().setProperty(Properties.ELABORATED_CLASS_KEY,"enum"));
        assertFalse(Function.TYPE.builder().setProperty(Properties.ELABORATED_CLASS_KEY,"invalid"));
        assertThrows(IllegalArgumentException.class,()->legacy.withElaboratedClassKey("class"));
        try(var parser=new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build())) {
            final String plain=GraphSerializer.serialize(parser.parse("void f(P*); R* g(Q*);"));
            assertFalse(plain.contains("elaboratedClassKey"));
            assertEquals(plain,GraphSerializer.serialize(GraphDeserializer.deserializeOrThrow(plain)));
        }
    }

    @Test
    void definitionAndLaterUsesReceiveActualHeaderAnchorsAndExactBodyDeclaration() throws Exception {
        final String source="void f(class P*); P* after; void g(class Q*p){Q* inner;} Q* later; class R* result(); R* r;";
        try(var parser=new Parser(Language.CPP03);var raw=new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build())) {
            final var original=(TranslationUnit)raw.parse(source).root();
            final var choice=assertInstanceOf(AmbiguousStatement.class,original.functions().get(1).bodyOptional().orElseThrow().statements().getFirst());
            final Graph graph=parser.parse(source);
            assertEquals(3,metadata(graph).size());assertEquals(3,graph.identifierDeclarationClaims().size());
            final var unit=(TranslationUnit)graph.root();
            for(final var holder:metadata(graph)) {
                final Identifier token=(Identifier)holder.children(Identifiers.TYPE_IDENTIFIER).getFirst();
                assertAnchor(graph,token);
                final var declaration=unit.declarations().stream().filter(Declaration.class::isInstance).map(Declaration.class::cast)
                    .filter(group->group.typeName().equals(token.name())).findFirst().orElseThrow();
                assertEquals(List.of(token),targets(graph,declaration.typeIdentifier().orElseThrow(),Relation.REFERS_TO));
                assertEquals(targets(graph,holder,Relation.HAS_TYPE),targets(graph,declaration.declarators().getFirst(),Relation.HAS_TYPE));
                assertEquals(1,targets(graph,token,Relation.HAS_TYPE).size());
            }
            final var g=unit.functions().get(1);final var q=g.parameters().getFirst();
            final var actual=assertInstanceOf(Declaration.class,g.bodyOptional().orElseThrow().statements().getFirst());
            assertEquals(GraphSerializer.serialize(Graph.builder().setRoot(choice.declarationAlternative()).create()),
                GraphSerializer.serialize(Graph.builder().setRoot(actual).create()));
            assertEquals(List.of(q.typeIdentifier().orElseThrow()),targets(graph,actual.typeIdentifier().orElseThrow(),Relation.REFERS_TO));
            assertEquals(targets(graph,q,Relation.HAS_TYPE),targets(graph,actual.declarators().getFirst(),Relation.HAS_TYPE));
            assertEquals(java.util.Set.of(graph.scope(g.bodyOptional().orElseThrow()).orElseThrow()),graph.incoming(actual.declarators().getFirst(),Relation.DECLARES));
        }
    }

    @Test
    void existingAndFirstAbsentClassBindWhileAliasAndWrongKindStayUnresolved() throws Exception {
        final String source="class C {}; typedef int I; union U; class C* known(struct C*p); void alias(class I*p); "
            + "void wrong(class U*p); void missing(class M*); int run(){known(0);alias(0);wrong(0);missing(0);return 0;}";
        try(var parser=new Parser(Language.CPP03)) {
            final Graph graph=parser.parse(source);
            assertEquals(5,metadata(graph).size());assertEquals(1,graph.identifierDeclarationClaims().size());
            final var unit=(TranslationUnit)graph.root();final var clazz=unit.classes().getFirst();
            final Function known=unit.functions().getFirst();final var p=known.parameters().getFirst();
            final var pointer=graph.edges(known).stream().filter(e->e.relation()==Relation.HAS_TYPE).findFirst().orElseThrow().node();
            assertSame(pointer,graph.edges(p).stream().filter(e->e.relation()==Relation.HAS_TYPE).findFirst().orElseThrow().node());
            assertEquals(List.of(clazz),graph.edges(known.typeIdentifier().orElseThrow()).stream().filter(e->e.relation()==Relation.REFERS_TO).map(e->e.node()).toList());
            assertEquals(List.of(clazz),graph.edges(p.typeIdentifier().orElseThrow()).stream().filter(e->e.relation()==Relation.REFERS_TO).map(e->e.node()).toList());
            assertTrue(graph.functionType(known).isPresent());assertTrue(graph.edges(known).stream().anyMatch(e->e.relation()==Relation.HAS_ENTITY));
            for(final Node holder:metadata(graph)) {
                final Node token=holder.children(Identifiers.TYPE_IDENTIFIER).getFirst();
                if(token.property(Properties.NAME).filter("M"::equals).isPresent()) {
                    assertAnchor(graph,(Identifier)token);assertEquals(1,targets(graph,token,Relation.HAS_TYPE).size());
                    assertEquals(ComputedType.Kind.POINTER,((ComputedType)targets(graph,holder,Relation.HAS_TYPE).getFirst()).kind());
                    continue;
                }
                assertTrue(graph.incoming(token,Relation.DECLARES).isEmpty());
                if(holder==known||holder==p) continue;
                assertTrue(graph.edges(token).stream().noneMatch(edge->edge.relation()==Relation.REFERS_TO || edge.relation()==Relation.HAS_TYPE));
                assertTrue(graph.edges(holder).stream().noneMatch(edge->edge.relation()==Relation.HAS_TYPE || edge.relation()==Relation.HAS_WRITTEN_TYPE));
            }
            for(final Function function:unit.functions()) {
                if(function.name().equals("missing")) {
                    assertTrue(graph.functionType(function).isPresent());
                    assertEquals(1,targets(graph,function,Relation.HAS_ENTITY).size());
                } else if(!function.name().equals("run") && function!=known) {
                    assertTrue(graph.edges(function).stream().noneMatch(edge->edge.relation()==Relation.HAS_FUNCTION_TYPE || edge.relation()==Relation.HAS_ENTITY));
                    assertEquals(com.kniazkov.cpg.tree.ComputedType.Kind.VOID,((com.kniazkov.cpg.tree.ComputedType)graph.edges(function).stream().filter(e->e.relation()==Relation.HAS_TYPE).findFirst().orElseThrow().node()).kind());
                }
            }
            for(final Node call:graph.treeNodes().stream().filter(NamedCall.class::isInstance).toList()) {
                assertTrue(graph.edges(call).stream().noneMatch(edge->edge.relation()==Relation.CALLS || edge.relation()==Relation.EFFECTIVE_TARGET));
            }
            assertTrue(graph.nodes().stream().noneMatch(node->graph.edges(node).stream().anyMatch(edge->edge.relation()==Relation.DFG_ARGUMENT || edge.relation()==Relation.DFG_RETURN)));
            final var diagnostics=DiagnosticCollector.collect(graph);assertEquals(2,diagnostics.size());
            for(final var entry:java.util.Map.of("alias",DiagnosticCodes.INVALID_ELABORATED_ALIAS,"wrong",DiagnosticCodes.CONFLICTING_ELABORATED_CLASS_KEY).entrySet()) {
                final var actual=unit.functions().stream().filter(fn->fn.name().equals(entry.getKey())).findFirst().orElseThrow().parameters().getFirst().typeIdentifier().orElseThrow();
                final var diagnostic=diagnostics.stream().filter(d->d.code().equals(entry.getValue())).findFirst().orElseThrow();
                assertEquals(actual.fragment().orElseThrow().begin(),diagnostic.fragment().orElseThrow().begin());
            }
        }
    }

    @Test
    void actualDefinitionKeepsParameterScopeAndIntroducesTypeWithoutRejectedBranchFlow() throws Exception {
        final String source="void f(class Q* p){Q* inner; return;} Q* later;";
        final AmbiguousStatement rawChoice;
        try(var raw=new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build())) {
            rawChoice=assertInstanceOf(AmbiguousStatement.class,((TranslationUnit)raw.parse(source).root()).functions().getFirst()
                .bodyOptional().orElseThrow().statements().getFirst());
        }
        for(final var mode:List.of(AnalysisResult.CFG,AnalysisResult.SCOPES,AnalysisResult.DECLARATIONS,AnalysisResult.HAS_TYPE)) {
            try(var parser=new Parser(ParserConfiguration.builder(Language.CPP03).analysis(mode).build())) {
                final Graph graph=parser.parse(source);final Function f=((TranslationUnit)graph.root()).functions().getFirst();
                final Parameter p=f.parameters().getFirst();final Identifier token=p.typeIdentifier().orElseThrow();
                assertEquals("class",p.elaboratedClassKey().orElseThrow());
                final boolean introduced=mode==AnalysisResult.DECLARATIONS||mode==AnalysisResult.HAS_TYPE;
                assertEquals(introduced?List.of(token):List.of(),graph.identifierDeclarationClaims());
                final var actual=assertInstanceOf(Declaration.class,f.bodyOptional().orElseThrow().statements().getFirst());
                final var inner=actual.declarators().getFirst();
                assertEquals(GraphSerializer.serialize(Graph.builder().setRoot(rawChoice.declarationAlternative()).create()),
                    GraphSerializer.serialize(Graph.builder().setRoot(actual).create()));
                assertEquals(((Declaration)rawChoice.declarationAlternative()).typeIdentifier().orElseThrow().property(Properties.TOKEN_ORDINAL),
                    actual.typeIdentifier().orElseThrow().property(Properties.TOKEN_ORDINAL));
                assertTrue(graph.treeNodes().stream().noneMatch(AmbiguousStatement.class::isInstance));
                if(introduced) assertAnchor(graph,token);else assertTrue(graph.incoming(token,Relation.DECLARES).isEmpty());
                if(mode==AnalysisResult.HAS_TYPE) {
                    assertEquals(List.of(token),targets(graph,actual.typeIdentifier().orElseThrow(),Relation.REFERS_TO));
                    assertEquals(targets(graph,p,Relation.HAS_TYPE),targets(graph,inner,Relation.HAS_TYPE));
                } else {
                    assertTrue(targets(graph,actual.typeIdentifier().orElseThrow(),Relation.REFERS_TO).isEmpty());
                    assertTrue(targets(graph,inner,Relation.HAS_TYPE).isEmpty());
                }
                if(mode==AnalysisResult.CFG) {
                    assertTrue(graph.nodes().stream().noneMatch(node->graph.edges(node).stream().anyMatch(edge->
                        edge.relation()==Relation.DECLARES || edge.relation()==Relation.HAS_SCOPE || edge.relation()==Relation.REFERS_TO || edge.relation()==Relation.HAS_TYPE)));
                    assertTrue(graph.edges(f).stream().anyMatch(edge->edge.relation()==Relation.HAS_ENTRY));
                    final var returned=f.bodyOptional().orElseThrow().statements().getLast();
                    assertEquals(List.of(returned),targets(graph,inner,Relation.CFG_NEXT));
                    assertEquals(targets(graph,f,Relation.HAS_EXIT),targets(graph,returned,Relation.CFG_NEXT));
                }
                if(mode==AnalysisResult.DECLARATIONS || mode==AnalysisResult.HAS_TYPE) {
                    assertEquals(1,graph.incoming(p,Relation.DECLARES).size());
                    assertEquals(graph.scope(p).orElseThrow(),graph.incoming(p,Relation.DECLARES).iterator().next());
                    assertEquals(java.util.Set.of(graph.scope(f.bodyOptional().orElseThrow()).orElseThrow()),graph.incoming(inner,Relation.DECLARES));
                }
                assertEquals(mode==AnalysisResult.HAS_TYPE,!targets(graph,p,Relation.HAS_TYPE).isEmpty());
            }
        }
    }

    private static List<Node> metadata(final Graph graph) {
        return graph.treeNodes().stream().filter(n->(n instanceof Function||n instanceof Parameter)
            && n.property(Properties.ELABORATED_CLASS_KEY).isPresent()).toList();
    }
    private static void assertAnchor(final Graph graph,final Identifier token) {
        assertEquals(java.util.Set.of(graph.scope(graph.root()).orElseThrow()),graph.incoming(token,Relation.DECLARES));
        assertEquals(DeclarationKind.TYPE_DECLARATION,graph.declarationKind(token).orElseThrow());
        assertEquals(token.property(Properties.TOKEN_ORDINAL).orElseThrow()+1,graph.property(token,Properties.DECLARATION_ORDER).orElseThrow());
        assertTrue(ClassNameIndex.verifiedIntroducedOccurrence(graph,token));
        assertTrue(targets(graph,token,Relation.REFERS_TO).isEmpty());
    }
    private static List<Node> targets(final Graph graph,final Node node,final Relation relation) {
        return graph.edges(node).stream().filter(edge->edge.relation()==relation).map(edge->edge.node()).toList();
    }

}
