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
    void syntaxMetadataNeverCreatesAuthorityInAnySelectedProduct() throws Exception {
        for(final var mode:List.of(AnalysisResult.CFG,AnalysisResult.SCOPES,AnalysisResult.DECLARATIONS,
            AnalysisResult.REFERS_TO,AnalysisResult.HAS_TYPE,AnalysisResult.DIAGNOSTICS,AnalysisResult.CALLS,
            AnalysisResult.CALL_LOOKUP,AnalysisResult.DFG,AnalysisResult.DECLARATION_ENTITIES)) {
            try(var parser=new Parser(ParserConfiguration.builder(Language.CPP03).analysis(mode).build())) {
                final Graph graph=parser.parse(GOAT);
                assertEquals(4,metadata(graph).size());
                assertTrue(graph.identifierDeclarationClaims().isEmpty());
                for(final Node holder:metadata(graph)) {
                    final Node token=holder.children(Identifiers.TYPE_IDENTIFIER).getFirst();
                    assertTrue(graph.incoming(token,Relation.DECLARES).isEmpty());
                    assertTrue(graph.edges(token).stream().noneMatch(edge->edge.relation()==Relation.REFERS_TO
                        || edge.relation()==Relation.HAS_TYPE || edge.relation()==Relation.CFG_NEXT || edge.relation()==Relation.CALLS));
                }
                final Graph read=GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph));
                assertEquals(4,metadata(read).size());assertTrue(read.identifierDeclarationClaims().isEmpty());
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
    void definitionAndLaterUsesRemainOldSemanticsUntilProof() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            final Graph graph=parser.parse("void f(class P*); P* after; void g(class Q*p){Q* inner;} Q* later; class R* result(); R* r;");
            assertEquals(3,metadata(graph).size());assertTrue(graph.identifierDeclarationClaims().isEmpty());
            for(final var holder:metadata(graph)) {
                final Node token=holder.children(Identifiers.TYPE_IDENTIFIER).getFirst();
                assertTrue(graph.edges(token).stream().noneMatch(edge->edge.relation()==Relation.HAS_TYPE||edge.relation()==Relation.REFERS_TO));
            }
        }
    }

    @Test
    void onlyProvedExistingClassBindsWhileAliasWrongKindAndMissingStayUnresolved() throws Exception {
        final String source="class C {}; typedef int I; union U; class C* known(struct C*p); void alias(class I*p); "
            + "void wrong(class U*p); void missing(class M*); int run(){known(0);alias(0);wrong(0);missing(0);return 0;}";
        try(var parser=new Parser(Language.CPP03)) {
            final Graph graph=parser.parse(source);
            assertEquals(5,metadata(graph).size());assertTrue(graph.identifierDeclarationClaims().isEmpty());
            final var unit=(TranslationUnit)graph.root();final var clazz=unit.classes().getFirst();
            final Function known=unit.functions().getFirst();final var p=known.parameters().getFirst();
            final var pointer=graph.edges(known).stream().filter(e->e.relation()==Relation.HAS_TYPE).findFirst().orElseThrow().node();
            assertSame(pointer,graph.edges(p).stream().filter(e->e.relation()==Relation.HAS_TYPE).findFirst().orElseThrow().node());
            assertEquals(List.of(clazz),graph.edges(known.typeIdentifier().orElseThrow()).stream().filter(e->e.relation()==Relation.REFERS_TO).map(e->e.node()).toList());
            assertEquals(List.of(clazz),graph.edges(p.typeIdentifier().orElseThrow()).stream().filter(e->e.relation()==Relation.REFERS_TO).map(e->e.node()).toList());
            assertTrue(graph.functionType(known).isPresent());assertTrue(graph.edges(known).stream().anyMatch(e->e.relation()==Relation.HAS_ENTITY));
            for(final Node holder:metadata(graph)) {
                final Node token=holder.children(Identifiers.TYPE_IDENTIFIER).getFirst();
                assertTrue(graph.incoming(token,Relation.DECLARES).isEmpty());
                if(holder==known||holder==p) continue;
                assertTrue(graph.edges(token).stream().noneMatch(edge->edge.relation()==Relation.REFERS_TO || edge.relation()==Relation.HAS_TYPE));
                assertTrue(graph.edges(holder).stream().noneMatch(edge->edge.relation()==Relation.HAS_TYPE || edge.relation()==Relation.HAS_WRITTEN_TYPE));
            }
            for(final Function function:unit.functions()) {
                if(!function.name().equals("run") && function!=known) {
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
    void actualDefinitionKeepsOrdinaryParameterScopeButNotAnIntroducedTypeOrRejectedBranchFlow() throws Exception {
        final String source="void f(class Q* p){Q* inner; return;} Q* later;";
        for(final var mode:List.of(AnalysisResult.CFG,AnalysisResult.SCOPES,AnalysisResult.DECLARATIONS,AnalysisResult.HAS_TYPE)) {
            try(var parser=new Parser(ParserConfiguration.builder(Language.CPP03).analysis(mode).build())) {
                final Graph graph=parser.parse(source);final Function f=((TranslationUnit)graph.root()).functions().getFirst();
                final Parameter p=f.parameters().getFirst();final Identifier token=p.typeIdentifier().orElseThrow();
                assertEquals("class",p.elaboratedClassKey().orElseThrow());assertTrue(graph.identifierDeclarationClaims().isEmpty());
                final var choice=assertInstanceOf(AmbiguousStatement.class,f.bodyOptional().orElseThrow().statements().getFirst());
                assertTrue(graph.incoming(token,Relation.DECLARES).isEmpty());
                for(final Node branch:choice.alternatives()) {
                    assertTrue(graph.edges(branch).stream().noneMatch(edge->edge.relation().name().startsWith("CFG_") || edge.relation().name().startsWith("DFG_")));
                }
                if(mode==AnalysisResult.CFG) {
                    assertTrue(graph.nodes().stream().noneMatch(node->graph.edges(node).stream().anyMatch(edge->
                        edge.relation()==Relation.DECLARES || edge.relation()==Relation.HAS_SCOPE || edge.relation()==Relation.REFERS_TO || edge.relation()==Relation.HAS_TYPE)));
                    assertTrue(graph.edges(f).stream().anyMatch(edge->edge.relation()==Relation.HAS_ENTRY));
                }
                if(mode==AnalysisResult.DECLARATIONS || mode==AnalysisResult.HAS_TYPE) {
                    assertEquals(1,graph.incoming(p,Relation.DECLARES).size());
                    assertEquals(graph.scope(p).orElseThrow(),graph.incoming(p,Relation.DECLARES).iterator().next());
                }
                assertTrue(graph.edges(p).stream().noneMatch(edge->edge.relation()==Relation.HAS_TYPE));
            }
        }
    }

    private static List<Node> metadata(final Graph graph) {
        return graph.treeNodes().stream().filter(n->(n instanceof Function||n instanceof Parameter)
            && n.property(Properties.ELABORATED_CLASS_KEY).isPresent()).toList();
    }
}
