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
import com.kniazkov.cpg.analysis.DefaultArgumentPass;
import com.kniazkov.cpg.analysis.DiagnosticCodes;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.analysis.GraphPassGroup;
import com.kniazkov.cpg.graph.DefaultArguments;
import com.kniazkov.cpg.graph.EffectiveArguments;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Parameter;
import com.kniazkov.cpg.tree.Project;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;

class DefaultArgumentPassTest {
    private static final DefaultArguments.Status COMPLETE = DefaultArguments.Status.COMPLETE;
    private static final DefaultArguments.Status UNPROVEN = DefaultArguments.Status.UNPROVEN;

    @Test
    void exactGoatAndIndependentSelectionRetainDistinctOrigins() throws Exception {
        final var fixture = Path.of("src/test/resources/fixtures/cpp/03/functions/default-arguments.cpp");
        final String source = Files.readString(fixture);
        assertEquals("int f(int, int = 3); int f(int = 1, int);\n",source);
        for (final boolean selected : List.of(true,false)) {
            final var builder = ParserConfiguration.builder(Language.CPP03);
            if (selected) builder.analysis(AnalysisResult.DEFAULT_ARGUMENTS);
            final var observed = new ConcurrentHashMap<String,Integer>();
            try (var parser = new Parser(builder.build(),name -> observed.merge(name,1,Integer::sum))) {
                for (final var graph : variants(parser.parse(new StringSource(fixture.toString(),source)))) {
                    final var fs = functions(graph,"f");
                    final var a = fs.getFirst();
                    final var b = fs.getLast();
                    final var first = defaults(graph,a,COMPLETE);
                    final var second = defaults(graph,b,COMPLETE);
                    assertEquals(List.of(1),first.slots().stream().map(DefaultArguments.Slot::position).toList());
                    assertEquals(List.of(0,1),second.slots().stream().map(DefaultArguments.Slot::position).toList());
                    assertSame(a.parameters().getLast(),first.slots().getFirst().parameter());
                    assertSame(b.parameters().getFirst(),second.slots().getFirst().parameter());
                    assertSame(first.slots().getFirst().parameter(),second.slots().getLast().parameter());
                    assertSame(graph.functionType(a).orElseThrow(),graph.functionType(b).orElseThrow());
                    assertEquals(List.of("1","3"),second.slots().stream().map(slot -> text(source,slot.expression())).toList());
                    for (final var slot : second.slots()) {
                        assertSame(slot.parameter(),graph.parent(slot.expression()).orElseThrow());
                        assertTrue(graph.edges(slot.expression()).stream().noneMatch(e -> e.relation() == Relation.CALLS
                            || e.relation() == Relation.REFERS_TO || e.relation().isDataFlow()));
                    }
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                    if (selected) {
                        assertTrue(graph.edges(a).stream().noneMatch(e -> e.relation() == Relation.HAS_ENTITY));
                        assertTrue(graph.nodes().stream().flatMap(n -> graph.edges(n).stream()).noneMatch(e ->
                            e.relation() == Relation.CALLS || e.relation() == Relation.REFERS_TO || e.relation().isDataFlow()));
                    }
                }
            }
            if (selected) assertEquals(Map.of("resolve-alternatives",1,"build-lexical-scopes",1,
                "index-declarations",1,"type-declarations",1,"index-default-arguments",1),observed);
        }
    }

    @Test
    void prototypeDefinitionOverloadAndAliasUseTheExactSameCanonicalTypeOnly() throws Exception {
        final String source = "typedef int F(int,int); int f(int, const int = 3); int f(double = 4); "
            + "int f(int = 1,int); F f; int f(int a,int b){return a+b;} int empty(int);";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                final var fs = functions(graph,"f");
                final var earlier = fs.getFirst().parameters().getLast();
                final var next = fs.get(2).parameters().getFirst();
                final var origin = List.of(next,earlier);
                assertEquals(List.of(earlier),parameters(defaults(graph,fs.getFirst(),COMPLETE)));
                assertEquals(List.of(fs.get(1).parameters().getFirst()),parameters(defaults(graph,fs.get(1),COMPLETE)));
                for (final var function : fs.subList(2,5)) assertEquals(origin,parameters(defaults(graph,function,COMPLETE)));
                assertTrue(fs.get(3).aliasDeclarator().isPresent());
                assertTrue(fs.get(3).parameters().isEmpty());
                assertEquals(List.of(),defaults(graph,functions(graph,"empty").getFirst(),COMPLETE).slots());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void duplicateAndGapReportsAnchorOnlyTheActualOffendingDeclaration() throws Exception {
        final String source = "int repeated(int a = 4); int repeated(int a = 4); int repeated(int a); "
            + "int gap(int a = 1, int b, int c = 3); int gap(int a,int b = 2,int c); int tail();";
        for (final var level : List.of(DiagnosticLevel.ERROR,DiagnosticLevel.OFF)) {
            final var config = ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.DEFAULT_ARGUMENTS)
                .diagnosticLevel(level).build();
            try (var parser = new Parser(config)) {
                for (final var graph : variants(parser.parse(source))) {
                    final var repeated = functions(graph,"repeated");
                    final var gaps = functions(graph,"gap");
                    assertEquals(1,defaults(graph,repeated.getFirst(),COMPLETE).slots().size());
                    for (final var invalid : List.of(repeated.get(1),repeated.get(2),gaps.get(0),gaps.get(1))) {
                        assertTrue(defaults(graph,invalid,UNPROVEN).slots().isEmpty());
                        assertTrue(graph.edges(invalid).stream().noneMatch(e -> e.relation() == Relation.AVAILABLE_DEFAULT));
                    }
                    assertTrue(defaults(graph,functions(graph,"tail").getFirst(),COMPLETE).slots().isEmpty());
                    final var reports = DiagnosticCollector.findings(graph);
                    if (level == DiagnosticLevel.OFF) {
                        assertTrue(reports.isEmpty());
                    } else {
                        assertEquals(2,reports.size());
                        assertReport(source,reports.getFirst(),repeated.get(1).parameters().getFirst(),
                            DiagnosticCodes.DUPLICATE_DEFAULT_ARGUMENT,"4","1");
                        assertReport(source,reports.getLast(),gaps.getFirst().parameters().get(1),
                            DiagnosticCodes.MISSING_DEFAULT_ARGUMENT,"int b","2");
                        assertEquals(source.indexOf("4",source.indexOf("int repeated",1)),
                            reports.getFirst().diagnostic().fragment().orElseThrow().begin().offset());
                    }
                }
            }
        }
    }

    @Test
    void laterUnknownCannotPoisonEarlierProofUnknownAndInvalidNestedRemainUnproven() throws Exception {
        final String source = "int f(int = 1); int f(Unknown); int f(int); "
            + "void nested(int (*cb)(int = 2)); int gap(int a = 1,int b); "
            + "int malformed(int a = ); int tail(int = 3); void body(){int local(int = 5);}";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                final var fs = functions(graph,"f");
                assertEquals(1,defaults(graph,fs.getFirst(),COMPLETE).slots().size());
                // The global entity index is conservative over the entire name bucket.
                assertTrue(graph.declarationEntity(fs.getFirst()).isEmpty());
                for (final var occurrence : fs.subList(1,fs.size())) assertTrue(defaults(graph,occurrence,UNPROVEN).slots().isEmpty());
                for (final var name : List.of("nested","gap","malformed")) {
                    assertTrue(defaults(graph,functions(graph,name).getFirst(),UNPROVEN).slots().isEmpty());
                }
                assertEquals(1,defaults(graph,functions(graph,"tail").getFirst(),COMPLETE).slots().size());
                final var local = graph.treeNodes().stream().filter(Function.class::isInstance).map(Function.class::cast)
                    .filter(f -> f.name().equals("local")).findFirst().orElseThrow();
                assertEquals(1,defaults(graph,local,COMPLETE).slots().size()); // This direct block now has its own prefix.
            }
        }
    }

    @Test
    void completeIdentityDefaultsSelectOmittedCallsWithoutExecutingTheirSourceAndNotAcrossUnits() throws Exception {
        final String source = "int next(); int f(int a = next()){return a;} "
            + "int given(){return f(2);} int omitted(){return f();}";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                final var f = functions(graph,"f").getFirst();
                final var defaultCall = assertInstanceOf(NamedCall.class,defaults(graph,f,COMPLETE).slots().getFirst().expression());
                final var given = returned(functions(graph,"given").getFirst());
                final var omitted = returned(functions(graph,"omitted").getFirst());
                assertTrue(graph.edges(defaultCall).stream().noneMatch(e -> e.relation() == Relation.CALLS
                    || e.relation() == Relation.REFERS_TO || e.relation().isDataFlow()));
                final var next = functions(graph,"next").getFirst();
                assertEquals(List.of(next),graph.callLookup(defaultCall).orElseThrow().candidates());
                assertEquals(List.of(next),targets(graph,defaultCall,Relation.DEFAULT_CALL_TARGET));
                assertEquals(ComputedType.Kind.INT,assertInstanceOf(ComputedType.class,
                    targets(graph,defaultCall,Relation.HAS_TYPE).getFirst()).kind());
                assertEquals(List.of(f),targets(graph,given,Relation.CALLS));
                assertEquals(List.of(f),targets(graph,omitted,Relation.CALLS));
                assertTrue(omitted.arguments().isEmpty());
                final var actual = graph.effectiveArguments(omitted).orElseThrow();
                assertEquals(EffectiveArguments.Status.COMPLETE,actual.status());
                assertSame(f,actual.target().orElseThrow());
                final var slot = assertInstanceOf(EffectiveArguments.Defaulted.class,actual.slots().getFirst());
                assertSame(defaultCall,slot.source());
                assertSame(f.parameters().getFirst(),slot.parameter());
                assertTrue(graph.parent(slot.application()).isEmpty());
                final var written = graph.effectiveArguments(given).orElseThrow();
                assertSame(given.arguments().getFirst(),assertInstanceOf(EffectiveArguments.Written.class,written.slots().getFirst()).source());
                DefaultArgumentCorpusSupport.assertInvocation(graph,omitted,f,List.of(slot.application()));
                assertTrue(graph.incoming(defaultCall,Relation.DFG_RETURN).isEmpty());
            }
            for (final var graph : variants(parser.parseProject(List.of(
                new StringSource("a.cpp","int f(int = 1);"),new StringSource("b.cpp","int f(int);"))))) {
                final var units = assertInstanceOf(Project.class,graph.root()).translationUnits();
                assertEquals(1,defaults(graph,units.getFirst().functions().getFirst(),COMPLETE).slots().size());
                assertTrue(defaults(graph,units.getLast().functions().getFirst(),COMPLETE).slots().isEmpty());
            }
        }
    }

    @Test
    void otherSelectedProductsAndSyntaxOnlyDoNotIndexAvailabilityOrReportItsErrors() throws Exception {
        final String source = "int f(int = 1); int f(int = 1); int run(){return f(2);}";
        for (final var config : List.of(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build(),
            ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.HAS_TYPE).build(),
            ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.CALLS).build(),
            ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.DIAGNOSTICS).build())) {
            try (var parser = new Parser(config)) {
                final var graph = parser.parse(source);
                assertTrue(functions(graph,"f").stream().noneMatch(graph::hasDefaultArgumentFacts));
                assertTrue(DiagnosticCollector.collect(graph).stream().noneMatch(d ->
                    d.code().equals(DiagnosticCodes.DUPLICATE_DEFAULT_ARGUMENT)));
            }
        }
    }

    @Test
    void selectedPassPreservesMalformedImportedFactsWithoutFallbackAndIsIdempotent() throws Exception {
        final var config = ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.HAS_TYPE).build();
        try (var parser = new Parser(config); var workers = Executors.newSingleThreadExecutor()) {
            final var raw = parser.parse("int f(int = 1); int f(int); int tail();");
            final var fs = functions(raw,"f");
            assertTrue(fs.stream().noneMatch(raw::hasDefaultArgumentFacts));
            final var imported = raw.edit().addProperty(fs.getFirst(),Properties.DEFAULT_ARGUMENT_STATUS,"COMPLETE")
                .addProperty(fs.getFirst(),Properties.DEFAULT_ARGUMENT_COUNT,0).create();
            final var copy = variants(imported).getLast();
            final var result = GraphPassGroup.run(copy,List.of(new DefaultArgumentPass(true)),workers);
            final var f = functions(result,"f");
            assertTrue(result.hasDefaultArgumentFacts(f.getFirst()));
            assertTrue(result.defaultArguments(f.getFirst()).isEmpty());
            assertEquals(0,result.property(f.getFirst(),Properties.DEFAULT_ARGUMENT_COUNT).orElseThrow());
            assertTrue(targets(result,f.getFirst(),Relation.AVAILABLE_DEFAULT).isEmpty());
            assertEquals(List.of(f.getFirst().parameters().getFirst()),parameters(defaults(result,f.getLast(),COMPLETE)));
            // The second result is proved independently from written prefix
            // syntax and types, not from the malformed first claimed product.
            assertEquals(GraphSerializer.serialize(result),GraphSerializer.serialize(
                GraphPassGroup.run(result,List.of(new DefaultArgumentPass(true)),workers)));
        }
    }

    private static DefaultArguments defaults(final Graph graph, final Function function, final DefaultArguments.Status status) {
        assertTrue(graph.hasDefaultArgumentFacts(function),function.name());
        final var result = graph.defaultArguments(function).orElseThrow();
        assertEquals(status,result.status(),function.name());
        return result;
    }

    private static void assertReport(final String source, final DiagnosticCollector.Finding finding, final Parameter parameter,
                                     final String code, final String spelling, final String position) {
        assertEquals(List.of(parameter),finding.anchors());
        final var diagnostic = finding.diagnostic();
        assertEquals(code,diagnostic.code());
        assertEquals(List.of(position),diagnostic.parameters());
        assertEquals(Diagnostic.Phase.SEMANTIC,diagnostic.phase());
        assertEquals(Diagnostic.Severity.ERROR,diagnostic.severity());
        assertEquals(spelling,text(source,diagnostic));
        final var anchor = code.equals(DiagnosticCodes.DUPLICATE_DEFAULT_ARGUMENT)
            ? parameter.defaultArgument().orElseThrow() : parameter;
        assertEquals(anchor.fragment().orElseThrow().begin(),diagnostic.fragment().orElseThrow().begin());
        assertEquals(anchor.fragment().orElseThrow().end(),diagnostic.fragment().orElseThrow().end());
    }

    private static String text(final String source, final Node node) {
        final var fragment = node.fragment().orElseThrow();
        return source.substring(fragment.begin().offset(),fragment.end().offset());
    }

    private static List<Parameter> parameters(final DefaultArguments result) {
        return result.slots().stream().map(DefaultArguments.Slot::parameter).toList();
    }

    private static NamedCall returned(final Function function) {
        return assertInstanceOf(NamedCall.class,assertInstanceOf(Return.class,function.body().statements().getLast()).expression().orElseThrow());
    }

    private static List<Node> targets(final Graph graph, final Node node, final Relation relation) {
        return graph.edges(node).stream().filter(e -> e.relation() == relation).map(e -> e.node()).toList();
    }

    private static List<Function> functions(final Graph graph, final String name) {
        return assertInstanceOf(TranslationUnit.class,graph.root()).functions().stream().filter(f -> f.name().equals(name)).toList();
    }

    private static List<Graph> variants(final Graph graph) throws Exception {
        return List.of(graph,GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph)));
    }
}
