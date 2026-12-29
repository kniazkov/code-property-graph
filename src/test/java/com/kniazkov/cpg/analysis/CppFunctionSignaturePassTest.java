/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.util.List;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;

class CppFunctionSignaturePassTest {
    @Test
    void contradictoryImportedFunctionTypeCannotSupplyCallValue() throws Exception {
        final var config = ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.HAS_TYPE).build();
        try (var parser = new Parser(config); var workers = Executors.newSingleThreadExecutor()) {
            final var prepared = parser.parse("int inc(int x){return x+1;} int f(){return inc(2);}");
            final var functions = assertInstanceOf(TranslationUnit.class, prepared.root()).functions();
            final var inc = functions.getFirst();
            final var call = assertInstanceOf(NamedCall.class,
                assertInstanceOf(Return.class, functions.getLast().body().statements().getFirst()).expression().orElseThrow());
            assertTrue(targets(prepared, call, Relation.CALLS).isEmpty());
            assertTrue(targets(prepared, call, Relation.HAS_TYPE).isEmpty());
            // The explicit call-resolving variant of the expression pass
            // consumes prepared facts just as the normal pipeline does.
            final var valid = GraphPassGroup.run(prepared, List.of(new ExpressionTypePass(null, true, true)), workers);
            assertEquals(List.of(inc), targets(valid, call, Relation.CALLS));
            assertEquals(targets(valid, inc, Relation.HAS_TYPE), targets(valid, call, Relation.HAS_TYPE));

            final var conflicting = prepared.edit()
                .addEdge(inc, ComputedType.function(0), Relation.HAS_FUNCTION_TYPE).create();
            final var checked = GraphPassGroup.run(conflicting, List.of(new ExpressionTypePass(null, true, true)), workers);
            assertTrue(checked.functionType(inc).isEmpty());
            assertEquals(List.of(inc), targets(checked, call, Relation.CALLS));
            assertTrue(targets(checked, call, Relation.HAS_TYPE).isEmpty());
        }
    }

    private static List<Node> targets(final Graph graph, final Node node, final Relation relation) {
        return graph.edges(node).stream().filter(edge -> edge.relation() == relation).map(edge -> edge.node()).toList();
    }
}
