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
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Identifier;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Property;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.util.Comparator;
import java.util.List;
import org.junit.jupiter.api.Test;

class MemberTypedefReplayTest {
    private static final String GOAT="struct S { typedef struct B B; B* field; }; B* outside; struct B {};";

    @Test
    void absentIsNotPublishedAndFutureDefinitionIsNotVisible() throws Exception {
        try (var parser=parser()) {
            for (final Graph graph:variants(parser.parse(GOAT))) {
                final var token=marks(graph).getFirst();
                final String before=GraphSerializer.serialize(graph);
                final var replay=new MemberTypedefReplay(graph);
                assertEquals(MemberTypedefReplay.State.ABSENT,replay.prove(token).state());
                assertNull(replay.prove(token).anchor());
                assertFalse(replay.accepted(token));
                assertFalse(ClassNameIndex.verifiedIntroducedOccurrence(graph,token));
                assertTrue(graph.incoming(token,Relation.DECLARES).isEmpty());
                assertEquals(before,GraphSerializer.serialize(graph));
            }
        }
    }

    @Test
    void earlierClassDeclarationsUseFirstActualAnchorAndCheckKey() throws Exception {
        try (var parser=parser()) {
            for (final String source:List.of(
                "struct B; class B {}; struct S { typedef class B Alias; };",
                "class B; struct S { typedef struct B Alias; }; struct B {};",
                "union B; struct S { typedef union B Alias; }; union B {};",
                "struct B {}; int B; struct S { typedef struct B Alias; };")) {
                for (final Graph graph:variants(parser.parse(source))) {
                    final var token=marks(graph).getFirst();
                    final var proof=new MemberTypedefReplay(graph).prove(token);
                    assertEquals(MemberTypedefReplay.State.FOUND,proof.state(),source);
                    assertSame(((TranslationUnit)graph.root()).classes().getFirst(),proof.anchor(),source);
                }
            }
            for (final String source:List.of("union B; struct S { typedef struct B Alias; };",
                "struct B; struct S { typedef union B Alias; };",
                "typedef int B; struct S { typedef struct B Alias; };")) {
                for (final Graph graph:variants(parser.parse(source))) {
                    final var proof=new MemberTypedefReplay(graph).prove(marks(graph).getFirst());
                    assertEquals(MemberTypedefReplay.State.INVALID,proof.state(),source);
                    assertNotNull(proof.anchor());
                }
            }
        }
    }

    @Test
    void directBlockFindsNearestActualClassAndSeparatesSiblingIntroductions() throws Exception {
        try (var parser=parser()) {
            final String source="struct B; void f(){ {struct B; struct S{typedef struct B Alias;};} {struct T{typedef struct B Other;};} }";
            for (final Graph graph:variants(parser.parse(source))) {
                final var tokens=marks(graph);
                final var replay=new MemberTypedefReplay(graph);
                final var first=replay.prove(tokens.getFirst());
                final var second=replay.prove(tokens.getLast());
                assertEquals(MemberTypedefReplay.State.FOUND,first.state());
                assertEquals(MemberTypedefReplay.State.FOUND,second.state());
                assertNotSame(first.anchor(),second.anchor());
                assertSame(((TranslationUnit)graph.root()).classes().getFirst(),second.anchor());
            }
            for (final Graph graph:variants(parser.parse("void f(){ {struct S{typedef struct B Alias;};} {struct T{typedef struct B Other;};} }"))) {
                final var replay=new MemberTypedefReplay(graph);
                for (final Identifier token:marks(graph)) assertEquals(MemberTypedefReplay.State.ABSENT,replay.prove(token).state());
            }
        }
    }

    @Test
    void importedExactClaimIsPrivatelyAcceptedButNeverPubliclyReplayed() throws Exception {
        try (var parser=parser()) {
            final Graph initial=parser.parse(GOAT);
            final Graph prepared=claim(initial,marks(initial).getFirst(),0);
            for (final Graph graph:variants(prepared)) {
                final var token=marks(graph).getFirst();
                final String before=GraphSerializer.serialize(graph);
                final var replay=new MemberTypedefReplay(graph);
                assertTrue(replay.accepted(token));
                assertSame(token,replay.replay(token).anchor());
                assertEquals(MemberTypedefReplay.State.ABSENT,replay.prove(token).state());
                assertFalse(ClassNameIndex.verifiedIntroducedOccurrence(graph,token));
                assertEquals(before,GraphSerializer.serialize(graph));
            }
        }
    }

    @Test
    void omittedEarlierMemberPreventsLaterClaimButProvedEarlierIsCanonical() throws Exception {
        try (var parser=parser()) {
            final Graph original=parser.parse("struct S { typedef struct B Alias; }; struct T { typedef class B Other; };");
            final List<Identifier> tokens=marks(original);
            for (final Graph graph:variants(claim(original,tokens.getLast(),0))) {
                final var ordered=marks(graph);
                final var replay=new MemberTypedefReplay(graph);
                assertEquals(MemberTypedefReplay.State.ABSENT,replay.prove(ordered.getFirst()).state());
                assertFalse(replay.accepted(ordered.getFirst()));
                assertEquals(MemberTypedefReplay.State.UNKNOWN,replay.prove(ordered.getLast()).state());
                assertFalse(replay.accepted(ordered.getLast()));
            }
            for (final Graph graph:variants(claim(original,tokens.getFirst(),0))) {
                final var ordered=marks(graph);
                final var replay=new MemberTypedefReplay(graph);
                // Query the later site first: replay must reconstruct earlier proof independently.
                assertEquals(MemberTypedefReplay.State.FOUND,replay.prove(ordered.getLast()).state());
                assertSame(ordered.getFirst(),replay.prove(ordered.getLast()).anchor());
                assertTrue(replay.accepted(ordered.getFirst()));
            }
        }
    }

    @Test
    void forgedOrderOrExistingTypeCannotIntroduceIdentity() throws Exception {
        try (var parser=parser()) {
            final Graph initial=parser.parse(GOAT);
            for (final Graph graph:variants(claim(initial,marks(initial).getFirst(),1))) {
                final var token=marks(graph).getFirst();
                final var replay=new MemberTypedefReplay(graph);
                assertFalse(replay.accepted(token));
                assertEquals(MemberTypedefReplay.State.UNKNOWN,replay.prove(token).state());
            }
            final Graph earlier=parser.parse("struct B; struct S{typedef struct B Alias;};");
            for (final Graph graph:variants(claim(earlier,marks(earlier).getFirst(),0))) {
                final var token=marks(graph).getFirst();
                final var replay=new MemberTypedefReplay(graph);
                assertEquals(MemberTypedefReplay.State.FOUND,replay.prove(token).state());
                assertFalse(replay.accepted(token));
                assertEquals(MemberTypedefReplay.State.UNKNOWN,replay.replay(token).state());
            }
        }
    }

    @Test
    void partialForeignSelfAndRepeatedClaimsFailClosed() throws Exception {
        try (var parser=parser()) {
            final Graph original=parser.parse("struct S{typedef struct B Alias;}; struct T{typedef struct B Other;};");
            final var tokens=marks(original);
            final var site=MemberTypedefWitness.actual(original,tokens.getFirst());
            assertNotNull(site);
            for (final Graph damaged:List.of(original.edit().addEdge(site.inside(),site.token(),Relation.DECLARES).create(),
                original.edit().addEdge(site.outside(),site.token(),Relation.DECLARES).create(),
                original.edit().addEdge(site.token(),site.token(),Relation.REFERS_TO).create(),
                claim(claim(original,tokens.getFirst(),0),tokens.getLast(),0))) {
                for (final Graph graph:variants(damaged)) {
                    final var ordered=marks(graph);
                    final var replay=new MemberTypedefReplay(graph);
                    assertFalse(replay.accepted(ordered.getLast()));
                    if (!replay.accepted(ordered.getFirst())) assertEquals(MemberTypedefReplay.State.UNKNOWN,replay.prove(ordered.getLast()).state());
                }
            }
        }
    }

    @Test
    void sameClassActualMemberOrderAndLocalSiblingClaimsStayIndependent() throws Exception {
        try (var parser=parser()) {
            final Graph same=parser.parse("struct S{typedef struct B Alias; typedef struct B Other;};");
            for (final Graph graph:variants(claim(same,marks(same).getFirst(),0))) {
                final var tokens=marks(graph);
                final var replay=new MemberTypedefReplay(graph);
                assertSame(tokens.getFirst(),replay.prove(tokens.getLast()).anchor());
                assertTrue(replay.accepted(tokens.getFirst()));
            }
            final Graph sibling=parser.parse("void f(){{struct S{typedef struct B Alias;};}{struct T{typedef struct B Other;};}}");
            for (final Graph graph:variants(claim(sibling,marks(sibling).getFirst(),0))) {
                final var tokens=marks(graph);
                final var replay=new MemberTypedefReplay(graph);
                assertTrue(replay.accepted(tokens.getFirst()));
                assertEquals(MemberTypedefReplay.State.ABSENT,replay.prove(tokens.getLast()).state());
                assertEquals(MemberTypedefReplay.State.UNKNOWN,replay.replay(tokens.getLast()).state());
            }
        }
    }

    @Test
    void unsupportedAndContradictoryPrefixesNeverProveAbsence() throws Exception {
        try (var parser=parser()) {
            for (final String source:List.of(
                "struct B; union B; struct S{typedef struct B Alias;};",
                "struct B {}; struct B {}; struct S{typedef struct B Alias;};",
                "struct S{typedef int B; typedef struct B Alias;};",
                "struct S{typedef struct S Alias;};",
                "struct B* p; struct S{typedef struct B Alias;};")) {
                for (final Graph graph:variants(parser.parse(source))) {
                    final var token=marks(graph).getFirst();
                    final var replay=new MemberTypedefReplay(graph);
                    assertEquals(MemberTypedefReplay.State.UNKNOWN,replay.prove(token).state(),source);
                    assertFalse(replay.accepted(token));
                }
            }
        }
    }

    @Test
    void missingAndForeignEarlierClassEdgesCannotSelectOrHideTheClass() throws Exception {
        try (var parser=parser()) {
            final Graph original=parser.parse("struct B; struct S{typedef struct B Alias;};");
            final var token=marks(original).getFirst();
            final var site=MemberTypedefWitness.actual(original,token);assertNotNull(site);
            final var earlier=((TranslationUnit)original.root()).classes().getFirst();
            for (final boolean foreign:List.of(false,true)) {
                final Graph.Builder builder=Graph.builder().setRoot(original.root());
                for (final Node node:original.nodes()) {
                    for (final var edge:original.edges(node)) {
                        if (edge.relation()==Relation.DECLARES && edge.node()==earlier) continue;
                        builder.addEdge(node,edge);
                    }
                    for (final var property:original.properties(node).entrySet()) {
                        if (node.property(property.getKey()).isEmpty()) add(builder,node,property.getKey(),property.getValue());
                    }
                }
                if (foreign) builder.addEdge(site.inside(),earlier,Relation.DECLARES);
                for (final Graph graph:variants(builder.create())) {
                    final var actual=marks(graph).getFirst();
                    final var replay=new MemberTypedefReplay(graph);
                    assertEquals(MemberTypedefReplay.State.UNKNOWN,replay.prove(actual).state());
                    assertFalse(replay.accepted(actual));
                }
            }
        }
    }

    private static <T> void add(final Graph.Builder builder,final Node node,final Property<T> key,final Object value) {
        builder.addProperty(node,key,key.valueType().cast(value));
    }

    private static Parser parser() {
        return new Parser(ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.DECLARATIONS).build());
    }
    private static List<Graph> variants(final Graph graph) throws Exception {
        return List.of(graph,GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph)));
    }
    private static List<Identifier> marks(final Graph graph) {
        return graph.treeNodes().stream().filter(Declaration.class::isInstance).map(Declaration.class::cast)
            .filter(group->group.memberElaboratedTypedefKey().isPresent())
            .map(group->group.typeIdentifier().orElseThrow())
            .sorted(Comparator.comparingInt(token->token.fragment().orElseThrow().begin().offset())).toList();
    }
    private static Graph claim(final Graph graph,final Identifier token,final int delta) {
        final var site=MemberTypedefWitness.actual(graph,token);
        assertNotNull(site);
        return graph.edit().addEdge(site.outside(),token,Relation.DECLARES)
            .addProperty(token,Properties.DECLARATION_KIND,DeclarationKind.TYPE_DECLARATION.name())
            .addProperty(token,Properties.DECLARATION_ORDER,site.boundary()+delta).create();
    }
}
