/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;
import static com.kniazkov.cpg.parser.cpp.CppParameterAdjustmentTest.*;

import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.EffectiveArguments;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.*;
import com.kniazkov.cpg.tree.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

final class CppDefaultBindingCorpus {
    private CppDefaultBindingCorpus() { }
    record Original(Path path, String source, List<Graph> graphs) { }

    static Original original(final String locator) throws Exception {
        final String directory = locator.replace('/','-');
        final var path = Path.of("specifications/cpp/03/tests",directory,
            "t_"+directory.replace('.','_').replace('-','_')+"_001.cpp");
        final String source = Files.readString(path);
        // CPG gets the actual canonical file and a controlled declaration for
        // the library macro. GCC/Clang use this same file with real cassert.
        final var config = ParserConfiguration.builder(Language.CPP03)
            .sourceProvider(SourceProvider.inMemory(Map.of("headers/cassert","void assert(bool);\n")))
            .translationUnit(new TranslationUnitOptions(Path.of(""),List.of(Path.of("headers")),List.of()))
            .build();
        try (var parser = new Parser(config)) {
            return new Original(path,source,variants(parser.parse(new StringSource(path.toString(),source))));
        }
    }

    static List<Graph> variants(final Graph graph) throws Exception {
        return List.of(graph,CppFunctionTypeTest.roundTrip(graph));
    }

    static List<Function> functions(final Graph graph, final String name) {
        return graph.treeNodes().stream().filter(Function.class::isInstance).map(Function.class::cast)
            .filter(f -> f.name().equals(name))
            .sorted(Comparator.comparingInt(f -> graph.property(f,Properties.TOKEN_ORDINAL).orElseThrow())).toList();
    }

    static Function onlyFunction(final Graph graph, final String name) {
        final var list = functions(graph,name);
        assertEquals(1,list.size(),name);
        return list.getFirst();
    }

    static Declarator object(final Graph graph, final String name) {
        final var list = graph.treeNodes().stream().filter(Declarator.class::isInstance).map(Declarator.class::cast)
            .filter(d -> d.name().equals(name)).toList();
        assertEquals(1,list.size(),name);
        return list.getFirst();
    }

    static NamedCall call(final Graph graph, final String name) {
        final var list = graph.treeNodes().stream().filter(NamedCall.class::isInstance).map(NamedCall.class::cast)
            .filter(c -> c.name().equals(name)).toList();
        assertEquals(1,list.size(),name);
        return list.getFirst();
    }

    static void ownDefault(final Graph graph, final String source, final Parameter parameter,
                           final String written, final String expression) {
        final var value = parameter.defaultArgument().orElseThrow();
        assertEquals(written,text(source,parameter));
        assertEquals(expression,text(source,value));
        assertSame(parameter,graph.parent(value).orElseThrow());
        assertEquals(List.of(value),parameter.children(Identifiers.DEFAULT_ARGUMENT));
        assertEquals(parameter.fragment().orElseThrow().source().name(),value.fragment().orElseThrow().source().name());
    }

    static void noStoredExecution(final Graph graph, final Node value) {
        assertTrue(targets(graph,value,Relation.CALLS).isEmpty());
        assertTrue(graph.incoming(value,Relation.CFG_EVALUATES).isEmpty());
        assertTrue(graph.incoming(value,Relation.DFG_RETURN).isEmpty());
        assertTrue(graph.edges(value).stream().noneMatch(e -> e.relation().isDataFlow()));
    }

    static void identityOmittedApplication(final Graph graph, final NamedCall call, final Function target) {
        assertTrue(call.arguments().isEmpty());
        assertEquals(List.of(target),targets(graph,call,Relation.CALLS));
        assertTrue(targets(graph,call,Relation.DEFAULT_CALL_TARGET).isEmpty());
        assertSame(type(graph,target),type(graph,call));
        assertTrue(targets(graph,call,Relation.HAS_CONVERSION).isEmpty());
        final var plan = graph.effectiveArguments(call).orElseThrow();
        assertEquals(EffectiveArguments.Status.COMPLETE,plan.status());
        assertSame(target,plan.target().orElseThrow());
        final var slot = assertInstanceOf(EffectiveArguments.Defaulted.class,plan.slots().getFirst());
        assertSame(target.parameters().getFirst(),slot.parameter());
        assertSame(slot.parameter().defaultArgument().orElseThrow(),slot.source());
        assertSame(slot.parameter(),graph.parent(slot.source()).orElseThrow());
        assertTrue(graph.parent(slot.application()).isEmpty());
        assertEquals(java.util.Set.of(call),graph.incoming(slot.application(),Relation.HAS_DEFAULT_APPLICATION));
        assertTrue(slot.conversion().isEmpty());
        CppEffectiveDefaultDataFlowTest.assertOpaqueFlow(graph,call,slot,target,true);
        noStoredExecution(graph,slot.source());
    }

    static void exactFinding(final String source, final DiagnosticCollector.Finding finding,
                             final Node anchor, final String code, final List<String> parameters) {
        assertEquals(List.of(anchor),finding.anchors());
        final var report = finding.diagnostic();
        assertEquals(code,report.code());
        assertEquals(Diagnostic.Phase.SEMANTIC,report.phase());
        assertEquals(parameters,report.parameters());
        final var actual = report.fragment().orElseThrow();
        final var expected = anchor.fragment().orElseThrow();
        assertEquals(expected.source().name(),actual.source().name());
        assertEquals(expected.begin(),actual.begin());
        assertEquals(expected.end(),actual.end());
        assertEquals(text(source,anchor),text(source,report));
    }
}
