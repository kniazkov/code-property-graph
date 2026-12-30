/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.graph;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Project;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class DefaultArgumentProjectionTest {
    private static final String COMPLETE = DefaultArguments.Status.COMPLETE.name();
    private static final String UNPROVEN = DefaultArguments.Status.UNPROVEN.name();

    @Test
    void originalGoatCanBeRepresentedWithoutMovingExpressionsInTypeOnlyGraph() throws Exception {
        final var fixture = Path.of("src/test/resources/fixtures/cpp/03/functions/default-arguments.cpp");
        final String source = Files.readString(fixture);
        assertEquals("int f(int, int = 3); int f(int = 1, int);\n",source);
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.HAS_TYPE).build())) {
            final var raw = parser.parse(new StringSource(fixture.toString(),source));
            final var first = functions(raw,"f").getFirst();
            final var second = functions(raw,"f").getLast();
            final var last = first.parameters().getLast();
            final var initial = second.parameters().getFirst();
            assertFalse(raw.hasDefaultArgumentFacts(first));
            assertFalse(raw.hasDefaultArgumentFacts(second));
            assertTrue(raw.defaultArguments(first).isEmpty());
            assertTrue(raw.defaultArguments(second).isEmpty());
            final var builder = raw.edit();
            facts(builder,first,COMPLETE,1,last);
            // Edge insertion is intentionally the reverse of signature order.
            facts(builder,second,COMPLETE,2,last,initial);
            for (final var graph : variants(builder.create())) {
                final var a = functions(graph,"f").getFirst();
                final var b = functions(graph,"f").getLast();
                final var firstProof = graph.defaultArguments(a).orElseThrow();
                final var secondProof = graph.defaultArguments(b).orElseThrow();
                assertEquals(DefaultArguments.Status.COMPLETE,firstProof.status());
                assertEquals(DefaultArguments.Status.COMPLETE,secondProof.status());
                assertEquals(List.of(1),firstProof.slots().stream().map(DefaultArguments.Slot::position).toList());
                assertEquals(List.of(0,1),secondProof.slots().stream().map(DefaultArguments.Slot::position).toList());
                assertSame(a.parameters().getLast(),firstProof.slots().getFirst().parameter());
                assertSame(firstProof.slots().getFirst().parameter(),secondProof.slots().getLast().parameter());
                assertSame(b.parameters().getFirst(),secondProof.slots().getFirst().parameter());
                assertThrows(UnsupportedOperationException.class,() -> secondProof.slots().clear());
                for (final var slot : secondProof.slots()) {
                    assertSame(slot.parameter().defaultArgument().orElseThrow(),slot.expression());
                    assertSame(slot.parameter(),graph.parent(slot.expression()).orElseThrow());
                    assertTrue(graph.edges(slot.expression()).stream().noneMatch(edge -> edge.relation() == Relation.CALLS
                        || edge.relation().isDataFlow()));
                }
            }
            // Old JSON contains no persisted availability marker or relation.
            final var restored = variants(raw).getLast();
            assertTrue(functions(restored,"f").stream().noneMatch(restored::hasDefaultArgumentFacts));
        }
    }

    @Test
    void absentUnprovenAndProvedEmptyAreDistinctIncludingLegacyImport() throws Exception {
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.HAS_TYPE).build())) {
            final var raw = parser.parse("int empty(int); int unknown(int); int absent(int);");
            final var builder = raw.edit();
            facts(builder,functions(raw,"empty").getFirst(),COMPLETE,0);
            facts(builder,functions(raw,"unknown").getFirst(),UNPROVEN,0);
            for (final var graph : variants(builder.create())) {
                final var empty = functions(graph,"empty").getFirst();
                final var unknown = functions(graph,"unknown").getFirst();
                final var absent = functions(graph,"absent").getFirst();
                assertEquals(new DefaultArguments(DefaultArguments.Status.COMPLETE,List.of()),graph.defaultArguments(empty).orElseThrow());
                assertEquals(new DefaultArguments(DefaultArguments.Status.UNPROVEN,List.of()),graph.defaultArguments(unknown).orElseThrow());
                assertTrue(graph.hasDefaultArgumentFacts(empty));
                assertTrue(graph.hasDefaultArgumentFacts(unknown));
                assertFalse(graph.hasDefaultArgumentFacts(absent));
                assertTrue(graph.defaultArguments(absent).isEmpty());
            }
        }
    }

    @Test
    void compatiblePrototypesAndDefinitionKeepOriginalSlotsButOverloadsStayIndependent() throws Exception {
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.HAS_TYPE).build())) {
            final var raw = parser.parse("int f(int, const int = 3); int f(double = 4); "
                + "int f(int = 1, int); int f(int a,int b){return a+b;} int f(char = 5);");
            final var all = functions(raw,"f");
            final var builder = raw.edit();
            facts(builder,all.get(0),COMPLETE,1,all.get(0).parameters().getLast());
            facts(builder,all.get(1),COMPLETE,1,all.get(1).parameters().getFirst());
            facts(builder,all.get(2),COMPLETE,2,all.get(0).parameters().getLast(),all.get(2).parameters().getFirst());
            facts(builder,all.get(3),COMPLETE,2,all.get(2).parameters().getFirst(),all.get(0).parameters().getLast());
            for (final var graph : variants(builder.create())) {
                final var fs = functions(graph,"f");
                assertSame(graph.functionType(fs.getFirst()).orElseThrow(),graph.functionType(fs.get(3)).orElseThrow());
                assertNotSame(graph.functionType(fs.getFirst()).orElseThrow(),graph.functionType(fs.get(1)).orElseThrow());
                final var definition = graph.defaultArguments(fs.get(3)).orElseThrow();
                assertEquals(List.of(fs.get(2).parameters().getFirst(),fs.get(0).parameters().getLast()),
                    definition.slots().stream().map(DefaultArguments.Slot::parameter).toList());
                assertEquals(List.of(fs.get(1).parameters().getFirst()),graph.defaultArguments(fs.get(1)).orElseThrow()
                    .slots().stream().map(DefaultArguments.Slot::parameter).toList());
                assertTrue(graph.defaultArguments(fs.getLast()).isEmpty());
            }
        }
    }

    @Test
    void aliasBackedOccurrenceCanOnlyReferToActuallyWrittenEarlierParameter() throws Exception {
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.HAS_TYPE).build())) {
            final var raw = parser.parse("typedef int F(int); int f(int = 1); F f;");
            final var fs = functions(raw,"f");
            assertEquals(2,fs.size());
            assertTrue(fs.getLast().aliasDeclarator().isPresent());
            assertTrue(fs.getLast().parameters().isEmpty());
            assertSame(raw.functionType(fs.getFirst()).orElseThrow(),raw.functionType(fs.getLast()).orElseThrow());
            final var withFacts = facts(raw.edit(),fs.getLast(),COMPLETE,1,fs.getFirst().parameters().getFirst()).create();
            for (final var graph : variants(withFacts)) {
                final var functions = functions(graph,"f");
                final var slot = graph.defaultArguments(functions.getLast()).orElseThrow().slots().getFirst();
                assertSame(functions.getFirst().parameters().getFirst(),slot.parameter());
                assertTrue(functions.getLast().parameters().isEmpty());
            }
        }
    }

    @Test
    void importedCountStatusEndpointsAndSelfConsistentMissingSlotsAreRejected() throws Exception {
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.HAS_TYPE).build())) {
            final var raw = parser.parse("int f(int, int = 3); int f(int = 1,int); int f(double = 4); int foreign(int = 9);");
            final var fs = functions(raw,"f");
            final var first = fs.getFirst();
            final var next = fs.get(1);
            final var last = first.parameters().getLast();
            final var initial = next.parameters().getFirst();
            final var other = fs.getLast().parameters().getFirst();
            final var external = functions(raw,"foreign").getFirst().parameters().getFirst();
            final var malformed = List.of(
                raw.edit().addEdge(next,last,Relation.AVAILABLE_DEFAULT).create(),
                raw.edit().addProperty(next,Properties.DEFAULT_ARGUMENT_STATUS,COMPLETE).create(),
                facts(raw.edit(),next,"UNKNOWN_STATUS",0).create(),
                facts(raw.edit(),next,COMPLETE,-1).create(),
                facts(raw.edit(),next,COMPLETE,2,last).create(),
                facts(raw.edit(),next,COMPLETE,1,last).create(),
                facts(raw.edit(),next,COMPLETE,0).create(),
                facts(raw.edit(),next,COMPLETE,2,last,first.parameters().getFirst()).create(),
                facts(raw.edit(),next,COMPLETE,2,last,last.defaultArgument().orElseThrow()).create(),
                facts(raw.edit(),next,COMPLETE,2,last,external).create(),
                facts(raw.edit(),next,COMPLETE,2,last,other).create(),
                facts(raw.edit(),next,UNPROVEN,1,initial).create());
            for (final var invalid : malformed) {
                for (final var graph : variants(invalid)) {
                    final var f = functions(graph,"f").get(1);
                    assertTrue(graph.hasDefaultArgumentFacts(f));
                    assertTrue(graph.defaultArguments(f).isEmpty());
                }
            }
            final var late = facts(raw.edit(),first,COMPLETE,2,initial,last).create();
            for (final var graph : variants(late)) assertTrue(graph.defaultArguments(functions(graph,"f").getFirst()).isEmpty());
        }
    }

    @Test
    void duplicateGapsDamageUnknownAndNestedDefaultsCannotClaimCompleteness() throws Exception {
        final List<String> inputs = List.of(
            "int f(int = 1); int f(int = 1);",
            "int f(int = 1,int);",
            "int f(int = );",
            "int f(int (*cb)(int = 2));",
            "typedef int T; int T; int f(int(T) = 0);",
            "int f(Unknown); int f(int = 1);");
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.HAS_TYPE).build())) {
            for (final var source : inputs) {
                final var raw = parser.parse(source);
                final var f = functions(raw,"f").getLast();
                final var own = f.parameters().stream().filter(p -> p.defaultArgument().isPresent()).toList();
                final var graph = facts(raw.edit(),f,COMPLETE,own.size(),own.toArray(Node[]::new)).create();
                for (final var variant : variants(graph)) {
                    final var candidate = functions(variant,"f").getLast();
                    assertTrue(variant.hasDefaultArgumentFacts(candidate),source);
                    assertTrue(variant.defaultArguments(candidate).isEmpty(),source);
                }
            }
            final var raw = parser.parse("int f(int = 1); int f(Unknown);");
            final var first = functions(raw,"f").getFirst();
            final var valid = facts(raw.edit(),first,COMPLETE,1,first.parameters().getFirst()).create();
            assertTrue(valid.defaultArguments(first).isPresent(),"Later unproved overload cannot poison a prefix");
        }
    }

    @Test
    void foreignUnitAndLocalScopeCannotSupplyADefaultToADirectFunction() throws Exception {
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.HAS_TYPE).build())) {
            final var raw = parser.parseProject(List.of(new StringSource("a.cpp","int f(int = 1);"),
                new StringSource("b.cpp","int f(int); void body(){int f(int = 3);}")));
            final var units = assertInstanceOf(Project.class,raw.root()).translationUnits();
            final var foreign = units.getFirst().functions().getFirst();
            final var own = units.getLast().functions().getFirst();
            final var local = raw.treeNodes().stream().filter(Function.class::isInstance).map(Function.class::cast)
                .filter(f -> f.name().equals("f") && f != own && f != foreign).findFirst().orElseThrow();
            for (final var parameter : List.of(foreign.parameters().getFirst(),local.parameters().getFirst())) {
                final var invalid = facts(raw.edit(),own,COMPLETE,1,parameter).create();
                assertTrue(invalid.defaultArguments(own).isEmpty());
                final var copy = variants(invalid).getLast();
                final var copied = assertInstanceOf(Project.class,copy.root()).translationUnits().getLast().functions().getFirst();
                assertTrue(copy.defaultArguments(copied).isEmpty());
            }
        }
    }

    private static Graph.Builder facts(final Graph.Builder builder, final Function occurrence, final String status,
                                       final int count, final Node... sources) {
        builder.addProperty(occurrence,Properties.DEFAULT_ARGUMENT_STATUS,status)
            .addProperty(occurrence,Properties.DEFAULT_ARGUMENT_COUNT,count);
        for (final var source : sources) builder.addEdge(occurrence,source,Relation.AVAILABLE_DEFAULT);
        return builder;
    }

    private static List<Function> functions(final Graph graph, final String name) {
        return assertInstanceOf(TranslationUnit.class,graph.root()).functions().stream()
            .filter(f -> f.name().equals(name)).toList();
    }

    private static List<Graph> variants(final Graph graph) throws Exception {
        return List.of(graph,GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph)));
    }
}
