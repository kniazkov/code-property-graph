/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.algorithms.TreeCloner;
import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.parser.SourceProvider;
import com.kniazkov.cpg.parser.TranslationUnitOptions;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Project;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import com.kniazkov.cpg.tree.cpp.DirectiveOccurrence;
import java.nio.file.Path;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "2/1", title = "Source File and Translation Unit")
class CppTranslationOrderStatementTest {
    private static final String CALL = "int f() { return g(); }\n";
    private static final String INCLUDE = "#include \"a.h\"\n";

    @Test
    void includedHeaderPrecedesUseInEveryConfiguration() throws Exception {
        final var source = new StringSource("main.cpp", INCLUDE + CALL);
        final var header = Map.of("a.h", "int g();\n");
        for (final int mode : List.of(0, 1, 2)) {
            final var configuration = configuration(header, mode);
            try (var parser = new Parser(configuration)) {
                for (final Graph graph : snapshots(parser.parse(source))) {
                    final var unit = assertInstanceOf(TranslationUnit.class, graph.root());
                    assertEquals("main.cpp", unit.fragment().orElseThrow().source().name());
                    assertEquals(List.of("g", "f"), unit.functions().stream().map(Function::name).toList());
                    final Function declaration = unit.functions().getFirst();
                    final Function function = unit.functions().getLast();
                    final NamedCall call = call(function);
                    assertEquals("g", call.name());
                    assertEquals("a.h", declaration.fragment().orElseThrow().source().name());
                    assertEquals("main.cpp", call.fragment().orElseThrow().source().name());
                    assertEquals(1, ordinal(graph, declaration));
                    assertEquals(4, declarationOrder(graph, declaration));
                    assertEquals(6, ordinal(graph, function));
                    assertEquals(9, declarationOrder(graph, function));
                    assertEquals(11, ordinal(graph, call));
                    assertTrue(declarationOrder(graph, declaration) <= ordinal(graph, call));
                    assertEquals(0, declaration.fragment().orElseThrow().begin().offset());
                    assertEquals(8, declaration.fragment().orElseThrow().end().offset());
                    assertEquals(source.text().indexOf("g()"), call.fragment().orElseThrow().begin().offset());
                    final Node directive = only(graph, declaration, Relation.FROM_INCLUDE);
                    assertSame(directive, only(graph, unit, Relation.HAS_DIRECTIVE));
                    assertEquals("a.h", ((DirectiveOccurrence) directive).resolvedIncludeName());
                    if (mode == 2) {
                        assertTrue(graph.property(declaration, Properties.DECLARATION_OFFSET).isEmpty());
                        assertTrue(graph.edges(call).stream().noneMatch(edge -> edge.relation() == Relation.CALLS));
                    } else {
                        assertEquals(7, graph.property(declaration, Properties.DECLARATION_OFFSET).orElseThrow());
                        assertSame(declaration, only(graph, call, Relation.CALLS));
                        assertEquals(ComputedType.Kind.INT,
                            assertInstanceOf(ComputedType.class, only(graph, call, Relation.HAS_TYPE)).kind());
                    }
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
    }

    @Test
    void reversesOrderAndDoesNotReusePhysicalPositionsAcrossRepeatedIncludes() throws Exception {
        final var header = Map.of("a.h", " ".repeat(100) + "int g();\n");
        try (var parser = new Parser(configuration(header, 0))) {
            for (final Graph graph : snapshots(parser.parse(new StringSource("main.cpp", INCLUDE + CALL)))) {
                final var unit = (TranslationUnit) graph.root();
                final Function declaration = unit.functions().getFirst();
                final NamedCall call = call(unit.functions().getLast());
                assertTrue(graph.property(declaration, Properties.DECLARATION_OFFSET).orElseThrow()
                    > call.fragment().orElseThrow().begin().offset());
                assertTrue(declarationOrder(graph, declaration) < ordinal(graph, call));
            }
            for (final Graph graph : snapshots(parser.parse(new StringSource("main.cpp", CALL + INCLUDE)))) {
                final var unit = (TranslationUnit) graph.root();
                final NamedCall call = call(unit.functions().getFirst());
                final Function declaration = unit.functions().getLast();
                assertTrue(ordinal(graph, call) < declarationOrder(graph, declaration));
            }
            for (final Graph graph : snapshots(parser.parse(new StringSource("main.cpp", INCLUDE + CALL + INCLUDE)))) {
                final var unit = (TranslationUnit) graph.root();
                final Function first = unit.functions().getFirst();
                final NamedCall call = call(unit.functions().get(1));
                final Function last = unit.functions().getLast();
                assertNotSame(first, last);
                assertEquals(first.fragment().orElseThrow().begin(), last.fragment().orElseThrow().begin());
                assertEquals(first.fragment().orElseThrow().end(), last.fragment().orElseThrow().end());
                assertEquals(graph.property(first, Properties.DECLARATION_OFFSET),
                    graph.property(last, Properties.DECLARATION_OFFSET));
                assertTrue(declarationOrder(graph, first) < ordinal(graph, call));
                assertTrue(ordinal(graph, call) < declarationOrder(graph, last));
                final Node firstInclude = only(graph, first, Relation.FROM_INCLUDE);
                final Node lastInclude = only(graph, last, Relation.FROM_INCLUDE);
                assertNotSame(firstInclude, lastInclude);
                assertEquals(1, graph.property(firstInclude, DirectiveOccurrence.INCLUDE_ORDINAL).orElseThrow());
                assertEquals(2, graph.property(lastInclude, DirectiveOccurrence.INCLUDE_ORDINAL).orElseThrow());
            }
        }
    }

    @Test
    void corpusT1EntersConfiguredCstddefBeforeMain() throws Exception {
        // The vector observes translation-unit membership, not the library's sizeof/type semantics.
        final var input = Files.readString(Path.of("specifications/cpp/03/tests/2-1/t_2_1_001.cpp"));
        final var header = Map.of("sdk/cstddef", "int header_name();\n");
        final var options = new TranslationUnitOptions(Path.of(""), List.of(Path.of("sdk")), List.of());
        try (var parser = new Parser(configuration(header, 2))) {
            for (final Graph graph : snapshots(parser.parse(new StringSource("main.cpp", input), options))) {
                final var unit = assertInstanceOf(TranslationUnit.class, graph.root());
                assertEquals(List.of("header_name", "main"), unit.functions().stream().map(Function::name).toList());
                final var declaration = unit.functions().getFirst();
                assertEquals("sdk/cstddef", declaration.fragment().orElseThrow().source().name());
                assertEquals("main.cpp", unit.functions().getLast().fragment().orElseThrow().source().name());
                assertTrue(declarationOrder(graph, declaration) < ordinal(graph, unit.functions().getLast()));
                assertEquals("sdk/cstddef", ((DirectiveOccurrence) only(graph, declaration, Relation.FROM_INCLUDE))
                    .resolvedIncludeName());
            }
        }
    }

    @Test
    void configuredAngleHeaderAndConditionalExclusionBelongToTheirOwnUnit() throws Exception {
        final var header = Map.of("sdk/cstddef", "int header_name();\n");
        final var options = new TranslationUnitOptions(Path.of(""), List.of(Path.of("sdk")), List.of());
        final var first = new StringSource("first.cpp", """
            #include <cstddef>
            #if 0
            int excluded();
            #endif
            int f() { return header_name(); }
            """);
        final var second = new StringSource("second.cpp", first.text());
        try (var parser = new Parser(configuration(header, 0))) {
            final var input = List.of(new Parser.ProjectInput(first, options), new Parser.ProjectInput(second, options));
            for (final Graph graph : snapshots(parser.parseProjectUnits(input))) {
                final var project = assertInstanceOf(Project.class, graph.root());
                final var units = project.translationUnits();
                assertEquals(2, units.size());
                final var declarations = units.stream().map(unit -> unit.functions().getFirst()).toList();
                final var calls = units.stream().map(unit -> call(unit.functions().getLast())).toList();
                for (int index = 0; index < units.size(); index++) {
                    final var unit = units.get(index);
                    final var declaration = declarations.get(index);
                    final var call = calls.get(index);
                    assertEquals(index == 0 ? "first.cpp" : "second.cpp", unit.fragment().orElseThrow().source().name());
                    assertEquals(List.of("header_name", "f"), unit.functions().stream().map(Function::name).toList());
                    assertEquals(1, ordinal(graph, declaration));
                    assertEquals(11, ordinal(graph, call));
                    assertEquals("sdk/cstddef", declaration.fragment().orElseThrow().source().name());
                    assertSame(declaration, only(graph, call, Relation.CALLS));
                    assertSame(declaration, unit.functions().getFirst());
                    assertEquals("sdk/cstddef", ((DirectiveOccurrence) only(graph, declaration, Relation.FROM_INCLUDE)).resolvedIncludeName());
                    assertTrue(graph.edges(unit).stream().anyMatch(edge -> edge.relation() == Relation.HAS_INACTIVE_CODE));
                }
                assertNotSame(declarations.getFirst(), declarations.getLast());
                assertNotSame(only(graph, declarations.getFirst(), Relation.FROM_INCLUDE),
                    only(graph, declarations.getLast(), Relation.FROM_INCLUDE));
                assertEquals(calls.getFirst().fragment().orElseThrow().begin(), calls.getLast().fragment().orElseThrow().begin());
                assertEquals(ordinal(graph, calls.getFirst()), ordinal(graph, calls.getLast()));
            }
        }
    }

    @Test
    void keepsMacroGeneratedOccurrencesAndCommittedAlternativeCoordinates() throws Exception {
        final String input = """
            #define TWICE x + x
            int f(int x) { typedef int T; T * p; return TWICE; }
            """;
        try (var parser = new Parser(configuration(Map.of(), 0))) {
            for (final Graph graph : snapshots(parser.parse(new StringSource("macro.cpp", input)))) {
                final var unit = (TranslationUnit) graph.root();
                final var function = unit.functions().getFirst();
                assertEquals(1, ordinal(graph, function));
                assertEquals(6, declarationOrder(graph, function));
                final var parameter = function.parameters().getFirst();
                assertEquals(4, ordinal(graph, parameter));
                final var variables = graph.nodes().stream().filter(Variable.class::isInstance)
                    .map(Variable.class::cast).filter(node -> node.name().equals("x")).toList();
                assertEquals(2, variables.size());
                assertEquals(variables.getFirst().fragment().orElseThrow().begin(),
                    variables.getLast().fragment().orElseThrow().begin());
                assertEquals(2, Math.abs(ordinal(graph, variables.getFirst()) - ordinal(graph, variables.getLast())));
                final var pointer = graph.nodes().stream().filter(Declarator.class::isInstance).map(Declarator.class::cast)
                    .filter(node -> node.name().equals("p")).findFirst().orElseThrow();
                assertEquals(ordinal(graph, pointer) + 1, declarationOrder(graph, pointer));
            }
        }
    }

    @Test
    void recoveryKeepsLaterNameCoordinatesAndPhysicalDiagnostic() throws Exception {
        final String input = "int broken(int x) { int value = x + ; return value; }\nint tail() { return 7; }\n";
        try (var parser = new Parser(configuration(Map.of(), 0))) {
            for (final Graph graph : snapshots(parser.parse(new StringSource("recovery.cpp", input)))) {
                final var unit = (TranslationUnit) graph.root();
                final var reports = DiagnosticCollector.collect(graph);
                assertEquals(List.of("missingExpression"), reports.stream().map(item -> item.code()).toList());
                final var fragment = reports.getFirst().fragment().orElseThrow();
                assertEquals("recovery.cpp", fragment.source().name());
                assertEquals(36, fragment.begin().offset());
                assertEquals(fragment.begin(), fragment.end());
                final var tail = unit.functions().getLast();
                assertEquals("tail", tail.name());
                assertTrue(ordinal(graph, tail) > ordinal(graph, unit.functions().getFirst()));
                final var value = assertInstanceOf(Variable.class, assertInstanceOf(Return.class,
                    unit.functions().getFirst().body().statements().getLast()).expression().orElseThrow());
                final Node declaration = only(graph, value, Relation.REFERS_TO);
                assertTrue(declarationOrder(graph, declaration) < ordinal(graph, value));
            }
        }
    }

    @Test
    void oldBuildersAndCloningPreserveTheirOwnSyntaxContract() throws Exception {
        final var legacy = new Variable(null, "old");
        assertTrue(legacy.property(Properties.TOKEN_ORDINAL).isEmpty());
        final var builder = Declarator.TYPE.builder();
        assertTrue(builder.setProperty(Properties.NAME, "x"));
        assertTrue(builder.valid());
        assertTrue(builder.setProperty(Properties.DECLARATION_ORDER, 8));
        assertFalse(builder.valid());
        assertFalse(builder.setProperty(Properties.TOKEN_ORDINAL, -1));
        assertTrue(builder.setProperty(Properties.TOKEN_ORDINAL, 7));
        final var declarator = builder.create();
        assertEquals(7, declarator.property(Properties.TOKEN_ORDINAL).orElseThrow());
        assertEquals(8, declarator.property(Properties.DECLARATION_ORDER).orElseThrow());
        assertThrows(UnsupportedOperationException.class, declarator.properties()::clear);
        final var clone = TreeCloner.clone(declarator);
        assertNotSame(declarator, clone);
        assertEquals(declarator.properties(), clone.properties());
        final var graph = Graph.builder().setRoot(declarator).create();
        assertEquals(GraphSerializer.serialize(graph),
            GraphSerializer.serialize(Graph.builder().setRoot(clone).create()));
    }

    @Test
    void crossSourceNameCoordinatesDoNotNeedAnAggregatePhysicalRange() throws Exception {
        final var headers = Map.of("a.h", "g();\n", "call.h", "g");
        final var input = new StringSource("main.cpp", "int\n#include \"a.h\"\nint f() { return\n#include \"call.h\"\n(); }");
        try (var parser = new Parser(configuration(headers, 2))) {
            for (final Graph graph : snapshots(parser.parse(input))) {
                final var unit = (TranslationUnit) graph.root();
                final var declaration = unit.functions().getFirst();
                final var call = call(unit.functions().getLast());
                assertTrue(declaration.fragment().isEmpty());
                assertTrue(call.fragment().isEmpty());
                assertEquals(1, ordinal(graph, declaration));
                assertEquals(4, declarationOrder(graph, declaration));
                assertEquals(11, ordinal(graph, call));
            }
        }
    }

    private static ParserConfiguration configuration(final Map<String, String> header, final int mode) {
        final var builder = ParserConfiguration.builder(Language.CPP03)
            .sourceProvider(SourceProvider.inMemory(header)).maxWorkers(1);
        if (mode == 1) {
            builder.analysis(AnalysisResult.CALLS, AnalysisResult.HAS_TYPE);
        } else if (mode == 2) {
            builder.syntaxOnly();
        }
        return builder.build();
    }

    private static List<Graph> snapshots(final Graph graph) throws Exception {
        return List.of(graph, GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph)));
    }

    private static int ordinal(final Graph graph, final Node node) {
        return graph.property(node, Properties.TOKEN_ORDINAL).orElseThrow();
    }

    private static int declarationOrder(final Graph graph, final Node node) {
        return graph.property(node, Properties.DECLARATION_ORDER).orElseThrow();
    }

    private static NamedCall call(final Function function) {
        return assertInstanceOf(NamedCall.class, assertInstanceOf(Return.class,
            function.body().statements().getFirst()).expression().orElseThrow());
    }

    private static Node only(final Graph graph, final Node from, final Relation relation) {
        final var targets = graph.edges(from).stream().filter(edge -> edge.relation() == relation).toList();
        assertEquals(1, targets.size(), relation.toString());
        return targets.getFirst().node();
    }
}
