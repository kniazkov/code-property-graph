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
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.util.List;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;

class NamedObjectCallProofTest {
    @Test
    void incompleteOrContradictoryImportedBindingsAndLookupCannotChooseTypeOrDirectTarget() throws Exception {
        final String source = "int f(int); int apply(int (*p)(int),int (*q)(int)){return p(1);} int direct(){return f(1);}";
        final var config = ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.REFERS_TO).build();
        try (var parser = new Parser(config); var worker = Executors.newSingleThreadExecutor()) {
            final var raw = parser.parse(source);
            final var unit = assertInstanceOf(TranslationUnit.class,raw.root());
            final var apply = unit.functions().get(1);
            final var call = call(apply);
            final var p = apply.parameters().getFirst();
            final var q = apply.parameters().getLast();
            final var typed = GraphPassGroup.run(raw,List.of(new DeclarationTypePass()),worker);
            final var valid = GraphPassGroup.run(typed,List.of(new CallLookupPass()),worker);
            final var pass = new ExpressionTypePass(null,true,true);
            final var typedOnly = GraphPassGroup.run(typed,List.of(new ExpressionTypePass()),worker);
            assertTrue(typedOnly.edges(call).stream().anyMatch(edge -> edge.relation() == Relation.HAS_TYPE));
            final var resolved = GraphPassGroup.run(valid,List.of(pass),worker);
            assertTrue(resolved.edges(call).stream().anyMatch(edge -> edge.relation() == Relation.HAS_TYPE));
            assertTrue(resolved.edges(call).stream().noneMatch(edge -> edge.relation() == Relation.CALLS));
            final var wrongScope = typed.edit().addProperty(call,Properties.CALL_LOOKUP_STATUS,"HIDDEN")
                .addProperty(call,Properties.CALL_CANDIDATE_COUNT,0)
                .addEdge(call,raw.scope(unit).orElseThrow(),Relation.CALL_LOOKUP_SCOPE).create();
            final var missingCount = typed.edit().addProperty(call,Properties.CALL_LOOKUP_STATUS,"HIDDEN")
                .addEdge(call,raw.incoming(p,Relation.DECLARES).iterator().next(),Relation.CALL_LOOKUP_SCOPE).create();
            final var multipleReferences = valid.edit().addEdge(call,q,Relation.REFERS_TO).create();
            for (final var malformed : List.of(typed,wrongScope,missingCount,multipleReferences)) {
                final var restored = GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(malformed));
                for (final var graph : List.of(malformed,restored)) {
                    final var occurrence = call(assertInstanceOf(TranslationUnit.class,graph.root()).functions().get(1));
                    final var checked = GraphPassGroup.run(graph,List.of(pass),worker);
                    assertTrue(checked.edges(occurrence).stream().noneMatch(edge -> edge.relation() == Relation.HAS_TYPE
                        || edge.relation() == Relation.CALLS || edge.relation() == Relation.HAS_DIAGNOSTIC));
                }
            }
            // A corrupted reference on an otherwise valid direct call does
            // not license fallback to its separate declaration candidates.
            final var direct = call(unit.functions().getLast());
            final var falseReference = valid.edit().addEdge(direct,p,Relation.REFERS_TO).create();
            final var checked = GraphPassGroup.run(falseReference,List.of(pass),worker);
            assertTrue(checked.edges(direct).stream().noneMatch(edge -> edge.relation() == Relation.HAS_TYPE
                || edge.relation() == Relation.CALLS));
        }
    }

    private static NamedCall call(final Function function) {
        return assertInstanceOf(NamedCall.class,assertInstanceOf(Return.class,function.body().statements().getLast())
            .expression().orElseThrow());
    }
}
