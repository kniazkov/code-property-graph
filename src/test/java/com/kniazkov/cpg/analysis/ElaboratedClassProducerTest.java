/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.graph.DeclarationKind;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.DiagnosticLevel;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.Variable;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.Identifier;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.StringSource;
import java.util.concurrent.Executors;
import com.kniazkov.cpg.tree.cpp.AmbiguousStatement;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ElaboratedClassProducerTest {
    private static final String GOAT = "struct T; void f(){ struct T *p; struct Local *q,*r; struct Local* later; "
        + "struct Local { int v; }; Local object; }";

    @Test
    void actualGoatGroupIntroducesOneWrittenTokenAndCompletesSameCanonicalType() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final Graph parsed = parser.parse(GOAT);
            for (final Graph graph : List.of(parsed, GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(parsed)))) {
                final Identifier anchor = base(graph,"q");
                assertEquals(List.of(anchor),graph.identifierDeclarationClaims());
                assertSame(anchor,base(graph,"r"));
                assertEquals("Local",GOAT.substring(anchor.fragment().orElseThrow().begin().offset(),
                    anchor.fragment().orElseThrow().end().offset()));
                assertEquals(Set.of(graph.scope(anchor).orElseThrow()),graph.incoming(anchor,Relation.DECLARES));
                assertEquals(DeclarationKind.TYPE_DECLARATION,graph.declarationKind(anchor).orElseThrow());
                assertEquals(anchor.property(Properties.TOKEN_ORDINAL).orElseThrow()+1,
                    graph.property(anchor,Properties.DECLARATION_ORDER).orElseThrow());
                assertTrue(targets(graph,anchor,Relation.REFERS_TO).isEmpty());
                final ComputedType canonical = type(graph,anchor);
                final var body=clazz(graph,"Local");
                final var external=clazz(graph,"T");
                assertEquals(List.of(anchor),targets(graph,canonical,Relation.TYPE_DECLARATION));
                assertSame(canonical,type(graph,body));
                assertSame(canonical,type(graph,object(graph,"object")));
                assertEquals(List.of(canonical),targets(graph,type(graph,object(graph,"q")),Relation.TYPE_ELEMENT));
                assertSame(type(graph,object(graph,"q")),type(graph,object(graph,"r")));
                assertSame(type(graph,object(graph,"q")),type(graph,object(graph,"later")));
                assertEquals(List.of(anchor),targets(graph,base(graph,"later"),Relation.REFERS_TO));
                assertEquals(List.of(body),targets(graph,base(graph,"object"),Relation.REFERS_TO));
                assertEquals(List.of(external),targets(graph,base(graph,"p"),Relation.REFERS_TO));
                assertEquals(ClassNameIndex.Completeness.INCOMPLETE,ClassNameIndex.completeness(graph,canonical,object(graph,"later")));
                assertEquals(ClassNameIndex.Completeness.COMPLETE,ClassNameIndex.completeness(graph,canonical,object(graph,"object")));
                assertTrue(graph.edges(anchor).stream().noneMatch(edge -> flow(edge.relation())));
                assertTrue(graph.nodes().stream().noneMatch(node -> graph.edges(node).stream()
                    .anyMatch(edge -> edge.node()==anchor && flow(edge.relation()))));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void earlierAndSiblingUsesAreDistinctAndAmbiguousLocalPointerIsStillUncommitted() throws Exception {
        final String source="void f(){Local before; struct Local* first; Local* ambiguous; Local early; "
            + "struct Local{}; Local late; {struct Other* a;} {struct Other* b;} }"
            + "void g(){struct Local* outside;} Local noLeak;";
        try (var parser=new Parser(Language.CPP03)) {
            final Graph graph=parser.parse(source);
            final var anchor=base(graph,"first");
            assertTrue(targets(graph,object(graph,"before"),Relation.HAS_TYPE).isEmpty());
            assertTrue(targets(graph,object(graph,"noLeak"),Relation.HAS_TYPE).isEmpty());
            assertSame(type(graph,anchor),type(graph,object(graph,"early")));
            assertSame(type(graph,anchor),type(graph,object(graph,"late")));
            assertNotSame(type(graph,base(graph,"a")),type(graph,base(graph,"b")));
            assertNotSame(type(graph,anchor),type(graph,base(graph,"outside")));
            assertTrue(graph.treeNodes().stream().anyMatch(AmbiguousStatement.class::isInstance));
            assertTrue(graph.treeNodes().stream().filter(Declarator.class::isInstance).map(Declarator.class::cast)
                .filter(decl->decl.name().equals("ambiguous")).allMatch(decl->targets(graph,decl,Relation.HAS_TYPE).isEmpty()));
        }
    }

    @Test
    void exactAbsentValueHidingIntroducesButAliasRecoveryAndMismatchDoNot() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            final Graph graph=parser.parse("int V; struct V* actual; typedef int Alias; struct Alias* invalid; "
                + "union U; class U* wrong; void f(){Unknown*Maybe; struct Maybe* uncertain; struct Good* good;}");
            final var first=base(graph,"actual");
            assertTrue(graph.identifierDeclarationClaims().contains(first));
            for(final String name:List.of("invalid","wrong","uncertain")) {
                assertFalse(graph.identifierDeclarationClaims().contains(base(graph,name)));
                assertTrue(targets(graph,object(graph,name),Relation.HAS_TYPE).isEmpty());
            }
            assertTrue(graph.identifierDeclarationClaims().contains(base(graph,"good")));
        }
    }

    @Test
    void mixedClassDiagnosticsUseActualFirstTokenNotFirstExplicitClass() throws Exception {
        final String source="struct T* a; union T; struct T; struct U* b; struct U{}; struct U{};";
        try(var parser=new Parser(Language.CPP03)) {
            final Graph graph=parser.parse(source);
            assertEquals(2,graph.identifierDeclarationClaims().size());
            final var errors=DiagnosticCollector.collect(graph);
            assertEquals(List.of(DiagnosticCodes.CONFLICTING_CLASS_KEY,DiagnosticCodes.DUPLICATE_CLASS_DEFINITION),
                errors.stream().map(Diagnostic::code).toList());
            assertEquals(source.indexOf("union T")+6,errors.getFirst().fragment().orElseThrow().begin().offset());
            assertEquals(source.lastIndexOf("struct U")+7,errors.getLast().fragment().orElseThrow().begin().offset());
        }
    }

    @Test
    void selectedProductsAndOffUseOnlyExistingPrerequisites() throws Exception {
        final String source="struct Local* q; struct Local* later;";
        for(final AnalysisResult mode:List.of(AnalysisResult.SCOPES,AnalysisResult.DIAGNOSTICS,AnalysisResult.CFG,AnalysisResult.CONSTANTS,
                AnalysisResult.DECLARATIONS,AnalysisResult.REFERS_TO,AnalysisResult.HAS_TYPE,AnalysisResult.CALL_LOOKUP,
                AnalysisResult.CALLS,AnalysisResult.DFG,AnalysisResult.DEFAULT_ARGUMENTS)) {
            try(var parser=new Parser(ParserConfiguration.builder(Language.CPP03).analysis(mode).build())) {
                final Graph graph=parser.parse(source);
                final boolean declarations=!(mode==AnalysisResult.SCOPES || mode==AnalysisResult.DIAGNOSTICS
                    || mode==AnalysisResult.CFG || mode==AnalysisResult.CONSTANTS);
                assertEquals(declarations?1:0,graph.identifierDeclarationClaims().size(),mode.name());
                assertTrue(graph.identifierDeclarationClaims().stream().allMatch(name ->
                    ClassNameIndex.verifiedIntroducedOccurrence(graph,name)));
                if(mode==AnalysisResult.DECLARATIONS) {
                    assertTrue(graph.nodes().stream().noneMatch(node->graph.edges(node).stream()
                        .anyMatch(edge->edge.relation()==Relation.REFERS_TO || edge.relation()==Relation.HAS_TYPE)));
                }
                if(mode==AnalysisResult.REFERS_TO) {
                    assertEquals(List.of(base(graph,"q")),targets(graph,base(graph,"later"),Relation.REFERS_TO));
                    assertTrue(targets(graph,base(graph,"q"),Relation.HAS_TYPE).isEmpty());
                }
            }
        }
        try(var parser=new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build())) {
            assertTrue(parser.parse(source).identifierDeclarationClaims().isEmpty());
        }
        try(var parser=new Parser(ParserConfiguration.builder(Language.CPP03).diagnosticLevel(DiagnosticLevel.OFF).build())) {
            final Graph graph=parser.parse("struct T* p; union T;");
            assertEquals(List.of(base(graph,"p")),graph.identifierDeclarationClaims());
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        }
    }

    @Test
    void translationUnitsAndMalformedProducedReadbackDoNotShareOrInventAnchors() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            final Graph graph=parser.parseProject(List.of(
                new StringSource("a.cpp","struct T* first; struct T{}; T a;"),
                new StringSource("b.cpp","struct T* second; struct T{}; T b;"),
                new StringSource("c.cpp","T foreign;")));
            final var a=base(graph,"first");
            final var b=base(graph,"second");
            assertEquals(Set.of(a,b),Set.copyOf(graph.identifierDeclarationClaims()));
            assertNotSame(type(graph,a),type(graph,b));
            assertSame(type(graph,a),type(graph,object(graph,"a")));
            assertSame(type(graph,b),type(graph,object(graph,"b")));
            assertTrue(targets(graph,object(graph,"foreign"),Relation.HAS_TYPE).isEmpty());
            final Graph corrupted=graph.edit().addEdge(graph.scope(b).orElseThrow(),a,Relation.DECLARES).create();
            assertNull(ClassNameIndex.anchor(corrupted,a));
            final var restored=GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(corrupted));
            assertNull(ClassNameIndex.anchor(restored,base(restored,"first")));
            try(var workers=Executors.newSingleThreadExecutor()) {
                final var replay=GraphPassGroup.run(corrupted,List.of(new IntroducedClassDeclarationPass(true)),workers);
                assertEquals(GraphSerializer.serialize(corrupted),GraphSerializer.serialize(replay));
            }
        }
    }

    @Test
    void existingOuterValueSyntaxDecisionIsADeferredB4LimitationNotAProducedBinding() throws Exception {
        final String source="int V; void f(){ struct V* p; V* ambiguous; }";
        try(var beforeParser=new Parser(ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.CFG).build());
            var afterParser=new Parser(Language.CPP03)) {
            final var before=beforeParser.parse(source);
            final var after=afterParser.parse(source);
            // The old syntactic inventory chose the outer value expression;
            // B3 does not reinterpret it. B4 must handle this actual case.
            for(final Graph graph:List.of(before,after)) {
                final var block=((TranslationUnit)graph.root()).functions().getFirst().bodyOptional().orElseThrow();
                assertInstanceOf(ExpressionStatement.class,block.statements().getLast());
            }
            assertEquals(GraphSerializer.serialize(Graph.builder().setRoot(before.root()).create()),
                GraphSerializer.serialize(Graph.builder().setRoot(after.root()).create()));
            assertEquals(List.of(base(after,"p")),after.identifierDeclarationClaims());
            assertTrue(before.identifierDeclarationClaims().isEmpty());
            assertEquals(cfgFacts(before),cfgFacts(after));
            final var variables=after.treeNodes().stream().filter(Variable.class::isInstance).map(Variable.class::cast)
                .filter(node->node.fragment().orElseThrow().begin().offset()>=source.indexOf("V* ambiguous")).toList();
            assertEquals(2,variables.size());
            for(final var variable:variables) {
                assertTrue(targets(after,variable,Relation.REFERS_TO).isEmpty());
                assertTrue(targets(after,variable,Relation.HAS_TYPE).isEmpty());
                assertTrue(after.edges(variable).stream().noneMatch(edge->edge.relation().name().startsWith("DFG_")));
                assertTrue(after.nodes().stream().noneMatch(node->after.edges(node).stream().anyMatch(
                    edge->edge.node()==variable && edge.relation().name().startsWith("DFG_"))));
            }
        }
    }

    private static List<String> cfgFacts(final Graph graph) {
        return graph.nodes().stream().flatMap(node->graph.edges(node).stream()
            .filter(edge->edge.relation().name().startsWith("CFG_") || edge.relation()==Relation.HAS_ENTRY || edge.relation()==Relation.HAS_EXIT)
            .map(edge->site(node)+" "+edge.relation()+" "+site(edge.node()))).sorted().toList();
    }

    private static String site(final Node node) {
        return node.type().name()+":"+node.fragment().map(fragment->fragment.begin().offset()+":"+fragment.end().offset()).orElse("-");
    }

    private static boolean flow(final Relation relation) {
        return relation.name().startsWith("CFG_")||relation.name().startsWith("DFG_");
    }

    private static CppClass clazz(final Graph graph,final String name) {
        return graph.treeNodes().stream().filter(CppClass.class::isInstance).map(CppClass.class::cast)
            .filter(clazz->clazz.name().equals(name)).findFirst().orElseThrow();
    }

    private static Declarator object(final Graph graph,final String name) {
        return graph.treeNodes().stream().filter(Declarator.class::isInstance).map(Declarator.class::cast)
            .filter(decl->decl.name().equals(name)).findFirst().orElseThrow();
    }

    private static Identifier base(final Graph graph,final String name) {
        return ((Declaration)graph.parent(object(graph,name)).orElseThrow()).typeIdentifier().orElseThrow();
    }

    private static List<Node> targets(final Graph graph,final Node node,final Relation relation) {
        return graph.edges(node).stream().filter(edge->edge.relation()==relation).map(edge->edge.node()).toList();
    }

    private static ComputedType type(final Graph graph,final Node node) {
        final var types=targets(graph,node,Relation.HAS_TYPE);
        assertEquals(1,types.size(),node.toString());
        return assertInstanceOf(ComputedType.class,types.getFirst());
    }
}
