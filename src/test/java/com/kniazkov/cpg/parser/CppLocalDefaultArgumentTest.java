/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.analysis.DiagnosticCodes;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.DefaultArguments;
import com.kniazkov.cpg.graph.EffectiveArguments;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.FunctionSuffix;
import com.kniazkov.cpg.tree.ErrorExpression;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Parameter;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.StringSource;
import java.util.Comparator;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppLocalDefaultArgumentTest {
    private static final DefaultArguments.Status COMPLETE = DefaultArguments.Status.COMPLETE;
    private static final DefaultArguments.Status UNPROVEN = DefaultArguments.Status.UNPROVEN;

    @Test
    void eachActualBlockHasAnIndependentPrefixIncludingNestedAndSiblingScopes() throws Exception {
        final String source = "int f(int = 9); void body(){int f(int); int f(int = 1); "
            + "{int f(int); int f(int = 2); int f(int);} {int f(int);} int f(int); "
            + "if(true){int f(int = 3); int f(int);} if(true) int f(int = 4);}";
        for (final boolean selected : List.of(true,false)) {
            final var builder = ParserConfiguration.builder(Language.CPP03);
            if (selected) builder.analysis(AnalysisResult.DEFAULT_ARGUMENTS);
            try (var parser = new Parser(builder.build())) {
                for (final var graph : variants(parser.parse(new StringSource("local.cpp",source)))) {
                    final var fs = functions(graph,"f");
                    assertEquals(11,fs.size());
                    final var global = fs.getFirst().parameters().getFirst();
                    final var outer = fs.get(2).parameters().getFirst();
                    final var nested = fs.get(4).parameters().getFirst();
                    final var controlled = fs.get(8).parameters().getFirst();
                    assertEquals(List.of(global),parameters(graph,fs.get(0),COMPLETE));
                    assertEquals(List.of(),parameters(graph,fs.get(1),COMPLETE));
                    assertEquals(List.of(outer),parameters(graph,fs.get(2),COMPLETE));
                    assertEquals(List.of(),parameters(graph,fs.get(3),COMPLETE));
                    assertEquals(List.of(nested),parameters(graph,fs.get(4),COMPLETE));
                    assertEquals(List.of(nested),parameters(graph,fs.get(5),COMPLETE));
                    assertEquals(List.of(),parameters(graph,fs.get(6),COMPLETE));
                    assertEquals(List.of(outer),parameters(graph,fs.get(7),COMPLETE));
                    assertEquals(List.of(controlled),parameters(graph,fs.get(8),COMPLETE));
                    assertEquals(List.of(controlled),parameters(graph,fs.get(9),COMPLETE));
                    assertFalse(graph.hasDefaultArgumentFacts(fs.get(10)),"Unbraced synthetic scope is not a block");
                    assertTrue(graph.defaultArguments(fs.get(10)).isEmpty());
                    assertNotSame(graph.parent(fs.get(2)).orElseThrow(),graph.parent(fs.get(4)).orElseThrow());
                    assertNotSame(graph.parent(fs.get(4)).orElseThrow(),graph.parent(fs.get(6)).orElseThrow());
                    assertSame(graph.parent(fs.get(1)).orElseThrow(),graph.parent(fs.get(7)).orElseThrow());
                    for (final var f : fs.subList(0,10)) {
                        assertSame(graph.functionType(fs.getFirst()).orElseThrow(),graph.functionType(f).orElseThrow());
                    }
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
    }

    @Test
    void localDuplicateGapOverloadAndUnknownLaterOnlyAffectTheirOwnPrefix() throws Exception {
        final String source = "void body(){int f(int = 1); int f(double = 3); int f(int = 1); int f(int); "
            + "int gap(int a = 1,int b,int c = 3); int gap(int a,int b = 2,int c); "
            + "int later(int = 2); int later(Unknown); int later(int); "
            + "int nested(int (*cb)(int = 6)); int damaged(int a = ); int tail(int = 5);"
            + "{int f(int = 8);}}";
        for (final boolean selected : List.of(true,false)) {
            final var builder = ParserConfiguration.builder(Language.CPP03);
            if (selected) builder.analysis(AnalysisResult.DEFAULT_ARGUMENTS);
            try (var parser = new Parser(builder.build())) {
                for (final var graph : variants(parser.parse(source))) {
                    final var fs = functions(graph,"f");
                    assertEquals(List.of(fs.getFirst().parameters().getFirst()),parameters(graph,fs.getFirst(),COMPLETE));
                    assertEquals(List.of(fs.get(1).parameters().getFirst()),parameters(graph,fs.get(1),COMPLETE));
                    assertEquals(List.of(),parameters(graph,fs.get(2),UNPROVEN));
                    assertEquals(List.of(),parameters(graph,fs.get(3),UNPROVEN));
                    assertEquals(List.of(fs.getLast().parameters().getFirst()),parameters(graph,fs.getLast(),COMPLETE));
                    final var gaps = functions(graph,"gap");
                    assertTrue(gaps.stream().allMatch(f -> parameters(graph,f,UNPROVEN).isEmpty()));
                    final var later = functions(graph,"later");
                    assertEquals(List.of(later.getFirst().parameters().getFirst()),parameters(graph,later.getFirst(),COMPLETE));
                    assertTrue(later.subList(1,later.size()).stream().allMatch(f -> parameters(graph,f,UNPROVEN).isEmpty()));
                    assertTrue(parameters(graph,functions(graph,"nested").getFirst(),UNPROVEN).isEmpty());
                    // Historical local recovery retains a damaged declarator
                    // rather than inventing a Function occurrence.
                    assertTrue(functions(graph,"damaged").isEmpty());
                    final var damaged = graph.treeNodes().stream().filter(Declarator.class::isInstance)
                        .map(Declarator.class::cast).filter(d -> d.name().equals("damaged")).findFirst().orElseThrow();
                    final var parameter = damaged.modifiers().stream().filter(FunctionSuffix.class::isInstance)
                        .map(FunctionSuffix.class::cast).findFirst().orElseThrow().parameters().getFirst();
                    final var error = assertInstanceOf(ErrorExpression.class,parameter.defaultArgument().orElseThrow());
                    assertEquals("missingExpression",error.code());
                    assertSame(parameter,graph.parent(error).orElseThrow());
                    assertTrue(graph.incoming(parameter,Relation.AVAILABLE_DEFAULT).isEmpty());
                    assertTrue(graph.property(damaged,Properties.DEFAULT_ARGUMENT_STATUS).isEmpty());
                    final var tail = functions(graph,"tail").getFirst();
                    assertEquals(List.of(tail.parameters().getFirst()),parameters(graph,tail,COMPLETE));
                    final var reports = DiagnosticCollector.findings(graph).stream().filter(finding ->
                        List.of(DiagnosticCodes.DUPLICATE_DEFAULT_ARGUMENT,DiagnosticCodes.MISSING_DEFAULT_ARGUMENT)
                            .contains(finding.diagnostic().code())).toList();
                    assertEquals(2,reports.size());
                    assertEquals(DiagnosticCodes.DUPLICATE_DEFAULT_ARGUMENT,reports.getFirst().diagnostic().code());
                    assertEquals(List.of(fs.get(2).parameters().getFirst()),reports.getFirst().anchors());
                    assertEquals("1",text(source,reports.getFirst().diagnostic()));
                    assertEquals(List.of("1"),reports.getFirst().diagnostic().parameters());
                    assertEquals(DiagnosticCodes.MISSING_DEFAULT_ARGUMENT,reports.getLast().diagnostic().code());
                    assertEquals(List.of(gaps.getFirst().parameters().get(1)),reports.getLast().anchors());
                    assertEquals("int b",text(source,reports.getLast().diagnostic()));
                    assertEquals(List.of("2"),reports.getLast().diagnostic().parameters());
                }
            }
        }
    }

    @Test
    void directShadowConflictAndHeaderConflictNeverSupplyDefaultButNestedShadowCan() throws Exception {
        final String source = "void body(int f){int f(int = 1); {int f(int = 2);} "
            + "int x; int x(int = 3); {int x(int = 4);} "
            + "for(int y=0;y<1;++y){int y(int = 5); {int y(int = 6);}}}";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                for (final var name : List.of("f","x","y")) {
                    final var pair = functions(graph,name);
                    assertEquals(2,pair.size(),name);
                    assertTrue(parameters(graph,pair.getFirst(),UNPROVEN).isEmpty(),name);
                    assertEquals(List.of(pair.getLast().parameters().getFirst()),parameters(graph,pair.getLast(),COMPLETE));
                }
                assertTrue(DiagnosticCollector.collect(graph).stream().anyMatch(d ->
                    d.code().equals(DiagnosticCodes.PARAMETER_REDECLARATION)));
            }
        }
    }

    @Test
    void labelledMemberAndOtherUnsupportedScopesDoNotBecomeSources() throws Exception {
        final String source = "class C { public: int method(int x = 9){int local(int = 8);return x;} }; "
            + "void body(){switch(0){int f(int = 1); case 0: int f(int = 2); int f(int);} "
            + "if(true) int synthetic(int = 3);}";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                final var fs = functions(graph,"f");
                assertEquals(3,fs.size());
                // The exact unsupported labeled occurrence is not a direct
                // block statement; it does not retroactively poison the prior one.
                assertEquals(List.of(fs.getFirst().parameters().getFirst()),parameters(graph,fs.getFirst(),COMPLETE));
                assertFalse(graph.hasDefaultArgumentFacts(fs.get(1)));
                assertTrue(parameters(graph,fs.getLast(),UNPROVEN).isEmpty());
                for (final var name : List.of("method","local","synthetic")) {
                    final var f = functions(graph,name).getFirst();
                    assertFalse(graph.hasDefaultArgumentFacts(f),name);
                    assertTrue(graph.defaultArguments(f).isEmpty(),name);
                }
            }
        }
    }

    @Test
    void importedForeignSiblingLateOrCorruptOwnerCannotProveALocalSlot() throws Exception {
        final String source = "int f(int = 9); void body(){int f(int = 1); int f(int); "
            + "{int f(int = 2);} {int f(int = 3);} int g(int); int g(int = 4);}";
        final var config = ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.HAS_TYPE).build();
        try (var parser = new Parser(config)) {
            final var graph = parser.parse(source);
            final var fs = functions(graph,"f");
            final var target = fs.get(2);
            final var sourceParameter = fs.get(1).parameters().getFirst();
            final var valid = facts(graph.edit(),target,sourceParameter);
            assertEquals(List.of(sourceParameter),parameters(valid,target,COMPLETE));
            for (final var foreign : List.of(fs.getFirst().parameters().getFirst(),fs.get(3).parameters().getFirst(),
                fs.get(4).parameters().getFirst())) {
                for (final var variant : variants(facts(graph.edit(),target,foreign))) {
                    final var copied = functions(variant,"f").get(2);
                    assertTrue(variant.hasDefaultArgumentFacts(copied));
                    assertTrue(variant.defaultArguments(copied).isEmpty());
                }
            }
            final var gs = functions(graph,"g");
            assertTrue(facts(graph.edit(),gs.getFirst(),gs.getLast().parameters().getFirst()).defaultArguments(gs.getFirst()).isEmpty());
            final var block = assertInstanceOf(Block.class,graph.parent(target).orElseThrow());
            final var broken = facts(graph.edit().addEdge(block,graph.scope(fs.getFirst()).orElseThrow(),Relation.HAS_SCOPE),
                target,sourceParameter);
            for (final var variant : variants(broken)) {
                assertTrue(variant.defaultArguments(functions(variant,"f").get(2)).isEmpty());
            }
        }
    }

    @Test
    void writtenLocalDefaultsSupplyOnlyTheActualVisibleLocalDeclaration() throws Exception {
        final String source = "int f(int a = 9){return a;} int body(){int f(int = 1); f(); return f(2);}";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                final var local = functions(graph,"f").getLast();
                assertEquals(List.of(local.parameters().getFirst()),parameters(graph,local,COMPLETE));
                final var calls = graph.treeNodes().stream().filter(NamedCall.class::isInstance).map(NamedCall.class::cast)
                    .filter(call -> call.name().equals("f")).sorted(Comparator.comparingInt(c -> c.fragment().orElseThrow().begin().offset())).toList();
                assertTrue(calls.getFirst().arguments().isEmpty());
                assertEquals(List.of(local),targets(graph,calls.getFirst(),Relation.CALLS));
                final var plan = graph.effectiveArguments(calls.getFirst()).orElseThrow();
                assertEquals(EffectiveArguments.Status.COMPLETE,plan.status());
                assertSame(local,plan.target().orElseThrow());
                final var slot = assertInstanceOf(EffectiveArguments.Defaulted.class,plan.slots().getFirst());
                assertSame(local.parameters().getFirst(),slot.parameter());
                assertSame(slot.parameter().defaultArgument().orElseThrow(),slot.source());
                assertTrue(graph.incoming(calls.getFirst(),Relation.DFG_RETURN).isEmpty());
                assertEquals(List.of(local),targets(graph,calls.getLast(),Relation.CALLS));
                assertEquals(1,calls.getLast().arguments().size());
                assertSame(calls.getLast().arguments().getFirst(),assertInstanceOf(EffectiveArguments.Written.class,
                    graph.effectiveArguments(calls.getLast()).orElseThrow().slots().getFirst()).source());
                final var expression = local.parameters().getFirst().defaultArgument().orElseThrow();
                assertTrue(graph.edges(expression).stream().noneMatch(e -> e.relation() == Relation.CALLS || e.relation().isDataFlow()));
            }
        }
    }

    private static Graph facts(final Graph.Builder builder, final Function function, final Parameter origin) {
        return builder.addProperty(function,Properties.DEFAULT_ARGUMENT_STATUS,"COMPLETE")
            .addProperty(function,Properties.DEFAULT_ARGUMENT_COUNT,1)
            .addEdge(function,origin,Relation.AVAILABLE_DEFAULT).create();
    }

    private static List<Parameter> parameters(final Graph graph, final Function function, final DefaultArguments.Status status) {
        assertTrue(graph.hasDefaultArgumentFacts(function),function.name());
        final var result = graph.defaultArguments(function).orElseThrow();
        assertEquals(status,result.status(),function.name());
        return result.slots().stream().map(slot -> {
            assertSame(slot.parameter(),graph.parent(slot.expression()).orElseThrow());
            return slot.parameter();
        }).toList();
    }

    private static List<Function> functions(final Graph graph, final String name) {
        return graph.treeNodes().stream().filter(Function.class::isInstance).map(Function.class::cast)
            .filter(f -> f.name().equals(name)).sorted(Comparator.comparingInt(f -> f.fragment().orElseThrow().begin().offset())).toList();
    }

    private static String text(final String source, final Node node) {
        final var fragment = node.fragment().orElseThrow();
        return source.substring(fragment.begin().offset(),fragment.end().offset());
    }

    private static List<Node> targets(final Graph graph, final Node node, final Relation relation) {
        return graph.edges(node).stream().filter(e -> e.relation() == relation).map(e -> e.node()).toList();
    }

    private static List<Graph> variants(final Graph graph) throws Exception {
        return List.of(graph,GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph)));
    }
}
