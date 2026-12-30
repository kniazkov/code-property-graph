/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.ErrorExpression;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.MemberCall;
import com.kniazkov.cpg.tree.MemberInitializer;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.AmbiguousStatement;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.Test;

class StandardAnalysisPlanTest {

    @Test
    void fullPublicParsersAgreeAndRealDfgDoesNotMixReceivers() {
        final String text = """
            class Counter {
                int value;
            public:
                Counter() : value(0) {}
                void add(int n) { if (n > 0) value += n; }
                int get() const { return value; }
            };
            int f(int i) { Counter a, b; a.add(i); b.get(); return a.get(); }
            int broken() { return 1 + ; }
            """;
        try (var implicit = new Parser(Language.CPP03);
             var explicit = new Parser(ParserConfiguration.builder(Language.CPP03).build())) {
            final var graph = implicit.parse(text);
            assertEquals(GraphSerializer.serialize(graph), GraphSerializer.serialize(explicit.parse(text)));
            for (final var relation : new Relation[] {Relation.HAS_DIAGNOSTIC, Relation.HAS_SCOPE,
                Relation.HAS_TYPE, Relation.CALLS, Relation.CFG_NEXT, Relation.DFG_READ}) {
                assertTrue(graph.nodes().stream().flatMap(node -> graph.edges(node).stream())
                    .anyMatch(edge -> edge.relation() == relation), relation.name());
            }
            final var unit = (TranslationUnit) graph.root();
            final var statements = unit.functions().getFirst().body().statements();
            final var objects = ((Declaration) statements.getFirst()).declarators();
            final var add = (MemberCall) ((ExpressionStatement) statements.get(1)).expression().orElseThrow();
            final var bGet = (MemberCall) ((ExpressionStatement) statements.get(2)).expression().orElseThrow();
            final var aGet = (MemberCall) ((Return) statements.getLast()).expression().orElseThrow();
            final Node bInit = graph.incoming(objects.getLast(), Relation.FLOW_RECEIVER).stream()
                .filter(node -> graph.edges(node).stream().anyMatch(edge -> edge.relation() == Relation.FLOW_ORIGIN
                    && edge.node() instanceof MemberInitializer)).findFirst().orElseThrow();
            assertTrue(reaches(graph, add.arguments().getFirst(), aGet));
            assertFalse(reaches(graph, add.arguments().getFirst(), bGet));
            assertTrue(reaches(graph, bInit, bGet));
            assertFalse(reaches(graph, bInit, aGet));
        }
    }

    @Test
    void aCallWritingMultipleFieldsDoesNotCrossConnectTheirValues() {
        final String text = """
            class Pair {
                int left, right;
            public:
                Pair() : left(0), right(0) {}
                void set(int x, int y) { left = x; right = y; }
                void copy() { left = right; }
                int get() const { return left; }
            };
            int f() { Pair p; p.set(1, 2); p.copy(); return p.get(); }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(text);
            final var function = ((TranslationUnit) graph.root()).functions().getFirst();
            final var set = (MemberCall) ((ExpressionStatement) function.body().statements().get(1))
                .expression().orElseThrow();
            final var get = (MemberCall) ((Return) function.body().statements().getLast()).expression().orElseThrow();
            assertFalse(reaches(graph, set.arguments().getFirst(), get));
            assertTrue(reaches(graph, set.arguments().getLast(), get));
        }
    }

    @Test
    void selectivePrerequisitesActuallyRunOnceAndSyntaxOnlyRunsNothing() {
        final var counts = new ConcurrentHashMap<String, Integer>();
        final var expected = Map.of("resolve-alternatives", 1, "build-lexical-scopes", 1,
            "index-declarations", 1, "resolve-simple-names", 1, "type-declarations", 1,
            "lookup-called-names", 1, "index-declaration-entities", 1,
            "type-expressions", 1, "convert-initializers", 1);
        try (var selected = new Parser(ParserConfiguration.builder(Language.CPP03)
                .analysis(AnalysisResult.CALLS, AnalysisResult.HAS_TYPE).build(),
                name -> counts.merge(name, 1, Integer::sum))) {
            selected.parse("int g(int); int f() { return g(1); }");
            assertEquals(expected, counts);
            counts.clear();
            selected.parse("int f() { return 1; }");
            assertEquals(expected, counts);
        }
        counts.clear();
        try (var syntax = new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build(),
                name -> counts.merge(name, 1, Integer::sum))) {
            final var graph = syntax.parse("int f() { T * x; return 1 + ; }");
            assertTrue(counts.isEmpty());
            final var choice = graph.treeNodes().stream().filter(AmbiguousStatement.class::isInstance)
                .map(AmbiguousStatement.class::cast).findFirst().orElseThrow();
            assertTrue(choice.alternatives().stream().allMatch(node -> graph.parent(node).orElseThrow() == choice));
            final var error = graph.treeNodes().stream().filter(ErrorExpression.class::isInstance)
                .findFirst().orElseThrow();
            assertTrue(graph.parent(error).isPresent());
        }
    }

    @Test
    void defaultTypingStagesRunInActualDependencyOrderOnlyForSelectedProducts() {
        final String source = "int next(); double f(double x=next()); int g(){return sizeof(next());}";
        final var starts = java.util.Collections.synchronizedList(new java.util.ArrayList<String>());
        for (final var selected : java.util.List.of(java.util.List.<AnalysisResult>of(),
            java.util.List.of(AnalysisResult.HAS_TYPE), java.util.List.of(AnalysisResult.CALLS),
            java.util.List.of(AnalysisResult.DFG), java.util.List.of(AnalysisResult.CONSTANTS),
            java.util.List.of(AnalysisResult.CALLS, AnalysisResult.HAS_TYPE),
            java.util.List.of(AnalysisResult.CALL_LOOKUP), java.util.List.of(AnalysisResult.DEFAULT_ARGUMENTS))) {
            final var config = ParserConfiguration.builder(Language.CPP03);
            if (!selected.isEmpty()) config.analysis(selected.toArray(AnalysisResult[]::new));
            final boolean conversions = selected.isEmpty() || selected.contains(AnalysisResult.HAS_TYPE);
            final boolean types = conversions || selected.contains(AnalysisResult.CALLS)
                || selected.contains(AnalysisResult.DFG) || selected.contains(AnalysisResult.CONSTANTS);
            starts.clear();
            try (var parser = new Parser(config.build(), starts::add)) {
                parser.parse(source);
                for (final String name : java.util.List.of("type-default-expressions", "type-expressions")) {
                    assertEquals(types ? 1 : 0, java.util.Collections.frequency(starts, name), starts.toString());
                }
                for (final String name : java.util.List.of("convert-parameter-defaults", "convert-initializers")) {
                    assertEquals(conversions ? 1 : 0, java.util.Collections.frequency(starts, name), starts.toString());
                }
                if (types) assertTrue(starts.indexOf("type-default-expressions") < starts.indexOf("type-expressions"));
                if (conversions) {
                    assertTrue(starts.indexOf("type-default-expressions") < starts.indexOf("convert-parameter-defaults"));
                    assertTrue(starts.indexOf("convert-parameter-defaults") < starts.indexOf("type-expressions"));
                    assertTrue(starts.indexOf("type-expressions") < starts.indexOf("convert-initializers"));
                }
            }
        }
        starts.clear();
        try (var syntax = new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build(), starts::add)) {
            syntax.parse(source);
            assertTrue(starts.isEmpty());
        }
    }

    @Test
    void declarationEntityProductRunsOnlyItsPrerequisites() {
        final var counts = new ConcurrentHashMap<String, Integer>();
        try (var selected = new Parser(ParserConfiguration.builder(Language.CPP03)
                .analysis(AnalysisResult.DECLARATION_ENTITIES).build(),
                name -> counts.merge(name, 1, Integer::sum))) {
            selected.parse("int f(int); int f(int x); int f(int y){return y;}");
            assertEquals(Map.of("resolve-alternatives", 1, "build-lexical-scopes", 1,
                "index-declarations", 1, "type-declarations", 1, "index-declaration-entities", 1), counts);
        }
    }

    @Test
    void ordinaryCallLookupProductHasNoArgumentOrNameTypingPrerequisites() {
        final var counts = new ConcurrentHashMap<String, Integer>();
        try (var selected = new Parser(ParserConfiguration.builder(Language.CPP03)
                .analysis(AnalysisResult.CALL_LOOKUP).build(),
                name -> counts.merge(name, 1, Integer::sum))) {
            selected.parse("int f(int); int g(){return f(1);}");
            assertEquals(Map.of("resolve-alternatives", 1, "build-lexical-scopes", 1,
                "index-declarations", 1, "lookup-called-names", 1), counts);
        }
    }

    private static boolean reaches(final Graph graph, final Node start, final Node target) {
        final var pending = new ArrayDeque<Node>();
        final var seen = new HashSet<Node>();
        pending.push(start);
        while (!pending.isEmpty()) {
            final var current = pending.pop();
            if (current == target) {
                return true;
            }
            if (seen.add(current)) {
                graph.edges(current).stream().filter(edge -> edge.relation().isDataFlow())
                    .forEach(edge -> pending.push(edge.node()));
            }
        }
        return false;
    }
}
