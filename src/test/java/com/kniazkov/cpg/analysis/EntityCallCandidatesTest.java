/*
 * Copyright 2026 Ivan Kniazkov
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
import com.kniazkov.cpg.tree.DeclarationEntity;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.util.List;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;

class EntityCallCandidatesTest {
    @Test
    void contradictoryMembershipAndDefinitionEdgesCannotChooseVisibleFunction() throws Exception {
        final var config = ParserConfiguration.builder(Language.CPP03)
            .analysis(AnalysisResult.CALL_LOOKUP,AnalysisResult.DECLARATION_ENTITIES,AnalysisResult.HAS_TYPE).build();
        try (var parser = new Parser(config); var worker = Executors.newSingleThreadExecutor()) {
            final var raw = parser.parse("int f(int); int f(int x){return x;} int run(){return f(1);}");
            final var unit = assertInstanceOf(TranslationUnit.class,raw.root());
            final var candidates = unit.functions().subList(0,2);
            final var declaration = candidates.getFirst();
            final var definition = candidates.getLast();
            final var entity = raw.declarationEntity(declaration).orElseThrow();
            final var call = namedCall(raw);
            assertEquals(candidates,raw.callLookup(call).orElseThrow().candidates());
            final var resolved = GraphPassGroup.run(raw,List.of(new ExpressionTypePass(null,true,true)),worker);
            assertSame(definition,target(resolved,call,Relation.CALLS));
            final var other = new DeclarationEntity("f",DeclarationEntity.Kind.FUNCTION);
            final var badMembership = raw.edit().addEdge(declaration,other,Relation.HAS_ENTITY).create();
            final var badDefinition = raw.edit().addEdge(entity,declaration,Relation.ENTITY_DEFINITION).create();
            for (final var malformed : List.of(badMembership,badDefinition)) {
                final var copy = GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(malformed));
                for (final var graph : List.of(malformed,copy)) {
                    final var checkedCall = namedCall(graph);
                    assertEquals(2,graph.callLookup(checkedCall).orElseThrow().candidates().size());
                    final var checked = GraphPassGroup.run(graph,List.of(new ExpressionTypePass(null,true,true)),worker);
                    assertNull(target(checked,checkedCall,Relation.CALLS));
                    assertNull(target(checked,checkedCall,Relation.HAS_TYPE));
                }
            }
        }
    }

    @Test
    void missingGlobalDefinitionEvidenceIsNotAProvedEntityCall() throws Exception {
        final var config = ParserConfiguration.builder(Language.CPP03)
            .analysis(AnalysisResult.CALL_LOOKUP,AnalysisResult.HAS_TYPE).build();
        try (var parser = new Parser(config); var worker = Executors.newSingleThreadExecutor()) {
            final var raw = parser.parse("int f(int); int f(int x){return x;} int run(){return f(1);}");
            final var unit = assertInstanceOf(TranslationUnit.class,raw.root());
            final var candidates = unit.functions().subList(0,2);
            final var call = namedCall(raw);
            assertEquals(candidates,raw.callLookup(call).orElseThrow().candidates());
            assertTrue(raw.declarationEntity(candidates.getFirst()).isEmpty());
            final var old = GraphPassGroup.run(raw,List.of(new ExpressionTypePass(null,true,true)),worker);
            assertNull(target(old,call,Relation.CALLS));
            final var entity = new DeclarationEntity("f",DeclarationEntity.Kind.FUNCTION);
            final var missingDefinition = raw.edit().addEdge(candidates.getFirst(),entity,Relation.HAS_ENTITY)
                .addEdge(candidates.getLast(),entity,Relation.HAS_ENTITY)
                .addEdge(entity,raw.scope(unit).orElseThrow(),Relation.ENTITY_SCOPE)
                .addEdge(entity,raw.functionType(candidates.getFirst()).orElseThrow(),Relation.ENTITY_TYPE).create();
            assertSame(entity,missingDefinition.declarationEntity(candidates.getFirst()).orElseThrow());
            assertTrue(missingDefinition.entityDefinition(entity).isEmpty());
            final var checked = GraphPassGroup.run(missingDefinition,List.of(new ExpressionTypePass(null,true,true)),worker);
            assertNull(target(checked,call,Relation.CALLS));
            assertNull(target(checked,call,Relation.HAS_TYPE));
        }
    }

    private static NamedCall namedCall(final Graph graph) {
        final var unit = assertInstanceOf(TranslationUnit.class,graph.root());
        final var returned = assertInstanceOf(Return.class,unit.functions().getLast().body().statements().getLast());
        return assertInstanceOf(NamedCall.class,returned.expression().orElseThrow());
    }

    private static com.kniazkov.cpg.tree.Node target(final Graph graph, final NamedCall call, final Relation relation) {
        final var targets = graph.edges(call).stream().filter(edge -> edge.relation() == relation).map(edge -> edge.node()).toList();
        assertTrue(targets.size() <= 1);
        return targets.isEmpty() ? null : targets.getFirst();
    }
}
