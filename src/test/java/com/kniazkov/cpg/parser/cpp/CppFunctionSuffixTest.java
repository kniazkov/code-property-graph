/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.algorithms.TreeCloner;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.parser.SourceProvider;
import com.kniazkov.cpg.tree.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CppFunctionSuffixTest {
    private static final String EXAMPLE = "int f(); int g(void); int h(int,...); int i(...); int j(int...); "
        + "int run(){return f();} class C{C(void){} int m(int x,const int* p)const{return x;}};";

    @Test
    void actualClauseShapeRangesAndExistingParameterSemantics() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final Graph original = parser.parse(new StringSource("clauses.cpp", EXAMPLE));
            for (final Graph graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var unit = (TranslationUnit) graph.root();
                final var functions = unit.functions();
                assertEquals(6, functions.size());
                final List<String> ranges = List.of("()", "(void)", "(int,...)", "(...)", "(int...)", "()");
                for (int index = 0; index < functions.size(); index++) {
                    final Function function = functions.get(index);
                    final var suffix = function.suffix().orElseThrow();
                    assertEquals(ranges.get(index), text(EXAMPLE, suffix));
                    assertSame(function.declarator().orElseThrow(), graph.parent(suffix).orElseThrow());
                    assertSame(function, graph.parent(function.declarator().orElseThrow()).orElseThrow());
                    assertTrue(function.children(Identifiers.PARAMETER).isEmpty());
                    assertEquals(index >= 2 && index <= 4, function.isVariadic());
                    assertEquals(index == 1, suffix.writtenVoid().isPresent());
                    assertEquals(index == 2 || index == 4 ? 1 : 0, function.parameters().size());
                    assertEquals(1, targets(graph, function, Relation.HAS_TYPE).size());
                    if (function.isVariadic()) {
                        final var marker = suffix.ellipsis().orElseThrow();
                        assertEquals("...", text(EXAMPLE, marker));
                        assertEquals(index == 2, marker.precededByComma());
                        assertSame(suffix, graph.parent(marker).orElseThrow());
                    }
                    function.parameters().forEach(parameter -> assertSame(suffix, graph.parent(parameter).orElseThrow()));
                }
                assertEquals("void", text(EXAMPLE, functions.get(1).suffix().orElseThrow().writtenVoid().orElseThrow()));
                final var clazz = unit.classes().getFirst();
                final var ctor = assertInstanceOf(Constructor.class, clazz.members().getFirst());
                assertEquals("(void)", text(EXAMPLE, ctor.suffix().orElseThrow()));
                final var method = assertInstanceOf(Function.class, clazz.members().getLast());
                final var parameter = method.parameters().getFirst();
                assertTrue(method.isMethodConst());
                assertEquals("(int x,const int* p)", text(EXAMPLE, method.suffix().orElseThrow()));
                assertEquals(List.of(parameter), targets(graph, ((Return) method.body().statements().getFirst()).expression().orElseThrow(), Relation.REFERS_TO));
                assertEquals("DEFINITION", graph.property(parameter, Properties.DECLARATION_KIND).orElseThrow());
                assertEquals(java.util.Set.copyOf(method.parameters()), java.util.Set.copyOf(targets(graph, graph.scope(method).orElseThrow(), Relation.DECLARES)));
                assertEquals(1, targets(graph, parameter, Relation.HAS_TYPE).size());
                assertEquals(List.of(functions.getFirst()), targets(graph,
                    ((Return) functions.getLast().body().statements().getFirst()).expression().orElseThrow(), Relation.CALLS));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
        // Syntax-only identity and child order are deterministic; full semantic
        // node allocation order is deliberately not a JSON byte-order contract.
        try (var syntax = CppDeclarationTest.syntaxParser()) {
            final var raw = syntax.parse(new StringSource("clauses.cpp", EXAMPLE));
            CppDeclarationTest.roundTrip(raw);
            final var clone = Graph.builder().setRoot(TreeCloner.clone(raw.root())).create();
            assertEquals(GraphSerializer.serialize(raw), GraphSerializer.serialize(clone));
        }
    }

    @Test
    void mixedPhysicalClauseRetainsItsActualMarkerWithoutInventingEnvelope() throws Exception {
        final String source = "int f(\n#include \"arg.h\"\n);";
        final var config = ParserConfiguration.builder(Language.CPP03)
            .sourceProvider(SourceProvider.inMemory(Map.of("arg.h", "void\n"))).build();
        try (var parser = new Parser(config)) {
            final var original = parser.parse(new StringSource("main.cpp", source));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var suffix = ((TranslationUnit) graph.root()).functions().getFirst().suffix().orElseThrow();
                assertTrue(suffix.fragment().isEmpty());
                final var writtenVoid = suffix.writtenVoid().orElseThrow();
                assertSame(suffix, graph.parent(writtenVoid).orElseThrow());
                assertEquals(1, targets(graph, writtenVoid, Relation.FROM_INCLUDE).size());
                final var marker = writtenVoid.fragment().orElseThrow();
                assertTrue(marker.source().name().endsWith("arg.h"));
                assertEquals(0, marker.begin().offset());
                assertEquals(4, marker.end().offset());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void invalidVoidAndEllipsisRecoverWithoutDiscardingTheNextFunction() {
        final List<String> forms = List.of("void x", "void,int x", "const void", "...,int", "int,...,...");
        final List<String> spots = List.of("void", "void", "const void", ",", ",");
        try (var parser = new Parser(Language.CPP03)) {
            for (int index = 0; index < forms.size(); index++) {
                final String source = "int bad(" + forms.get(index) + "); int tail(void*){return 1;}";
                final Graph graph = parser.parse(new StringSource("bad.cpp", source));
                final var unit = (TranslationUnit) graph.root();
                assertEquals(List.of("tail"), unit.functions().stream().map(Function::name).toList(), source);
                final var errors = DiagnosticCollector.collect(graph);
                assertEquals(1, errors.size(), source);
                assertEquals(index < 3 ? "syntax.invalidVoidParameter" : "syntax.invalidParameterEllipsis", errors.getFirst().code());
                assertEquals(spots.get(index), text(source, errors.getFirst()));
            }
            final String nested = "int outer(){int inner(){return 1;} return 0;} int after(){return 2;}";
            final var graph = parser.parse(new StringSource("nested.cpp", nested));
            final var functions = ((TranslationUnit) graph.root()).functions();
            assertEquals(List.of("outer", "after"), functions.stream().map(Function::name).toList());
            final var error = assertInstanceOf(ErrorStatement.class, functions.getFirst().body().statements().getFirst());
            assertEquals("int inner(){return 1;}", text(nested, error));
            assertInstanceOf(Return.class, functions.getFirst().body().statements().getLast());
            assertEquals("syntax.blockFunctionDefinition", DiagnosticCollector.collect(graph).getFirst().code());
            assertEquals("{", text(nested, DiagnosticCollector.collect(graph).getFirst()));
            assertThrows(CppParser.SyntaxException.class, () -> CppParser.parse(CppLexer.lex(new StringSource(nested))));
        }
    }

    @Test
    void legacyDirectParametersAndInvalidMixedShape() throws Exception {
        final var parameter = new Parameter(null, "int", "int", "x");
        final var legacy = new Function(null, "f", "int", List.of(parameter), false, null);
        for (final var graph : CppDeclarationTest.roundTrip(Graph.builder().setRoot(legacy).create())) {
            final var function = (Function) graph.root();
            assertTrue(function.suffix().isEmpty());
            assertEquals(function.parameters(), function.children(Identifiers.PARAMETER));
            assertSame(function, graph.parent(function.parameters().getFirst()).orElseThrow());
        }
        final var builder = (Function.FunctionBuilder) Function.TYPE.builder();
        builder.setName("bad").setReturnTypeName("int").setParameters(List.of(parameter));
        assertTrue(builder.setChildren(Identifiers.FUNCTION_SUFFIX, List.of(new FunctionSuffix(null, List.of(), null, null))));
        assertFalse(builder.valid());
        assertThrows(IllegalArgumentException.class, () -> new FunctionSuffix(null, List.of(parameter), new VoidParameterClause(null), null));
        assertThrows(IllegalArgumentException.class, () -> new FunctionSuffix(null, List.of(), null, new Ellipsis(null, true)));
    }

    @Test
    void variadicCompetitorsPreventUnsupportedCallAndConstructorFlow() {
        final String source = "int f(int x){return x;} int f(...){return 2;} int g(int,...){return 3;} "
            + "int fixed(){return 4;} int run(){f(1);g(1,2);return fixed();} "
            + "class C{int n; public:C():n(1){} C(...):n(2){} int get()const{return n;}}; "
            + "class D{int n; public:D(...):n(3){} int get()const{return n;}}; "
            + "int objects(){C c; D d; c.get(); return d.get();}";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            final var calls = graph.treeNodes().stream().filter(NamedCall.class::isInstance).map(NamedCall.class::cast).toList();
            for (final var call : calls) {
                assertEquals(call.name().equals("fixed") ? 1 : 0, targets(graph, call, Relation.CALLS).size());
            }
            final var ctors = graph.treeNodes().stream().filter(Constructor.class::isInstance).map(Constructor.class::cast).toList();
            assertEquals(3, ctors.size());
            for (final var ctor : ctors) {
                final var init = ctor.initializers().getFirst();
                assertTrue(graph.edges(init).stream().noneMatch(edge -> edge.relation() == Relation.DFG_READ));
            }
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        }
    }

    @Test
    void aliasVoidAndUnknownDoNotCauseGuessedArity() {
        final String source = "typedef void V; typedef int I; "
            + "int f(V); int f(); int g(Unknown); int g(); int h(I); int h(); "
            + "int run(){ f();g();h(1);return h(); }";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            final var calls = graph.treeNodes().stream().filter(NamedCall.class::isInstance).map(NamedCall.class::cast).toList();
            assertEquals(4, calls.size());
            for (final var call : calls) {
                assertEquals(call.name().equals("h") ? 1 : 0, targets(graph, call, Relation.CALLS).size(), call.name());
            }
            final var unit = (TranslationUnit) graph.root();
            assertTrue(unit.functions().getFirst().suffix().orElseThrow().writtenVoid().isEmpty());
            assertEquals(1, unit.functions().getFirst().parameters().size());
        }
    }

    @Test
    void exactParameterClauseCorpus() throws Exception {
        final String source = Files.readString(Path.of("specifications/cpp/03/tests/8.3.5-2/t_8_3_5_2_001.cpp"));
        final var config = ParserConfiguration.builder(Language.CPP03)
            .sourceProvider(SourceProvider.inMemory(Map.of("headers/cassert", "void assert(int);\n")))
            .translationUnit(new com.kniazkov.cpg.parser.TranslationUnitOptions(Path.of(""), List.of(Path.of("headers")), List.of())).build();
        try (var parser = new Parser(config)) {
            final var graph = parser.parse(new StringSource("corpus.cpp", source));
            final var functions = ((TranslationUnit) graph.root()).functions();
            final var f = functions.stream().filter(n -> n.name().equals("f")).findFirst().orElseThrow();
            final var g = functions.stream().filter(n -> n.name().equals("g")).findFirst().orElseThrow();
            final var h = functions.stream().filter(n -> n.name().equals("h")).findFirst().orElseThrow();
            assertEquals("()", text(source, f.suffix().orElseThrow()));
            assertEquals("(void)", text(source, g.suffix().orElseThrow()));
            assertEquals("(int a, ...)", text(source, h.suffix().orElseThrow()));
            assertEquals(List.of(h.parameters().getFirst()), targets(graph,
                ((Return) h.body().statements().getFirst()).expression().orElseThrow(), Relation.REFERS_TO));
            final var calls = graph.treeNodes().stream().filter(NamedCall.class::isInstance).map(NamedCall.class::cast).toList();
            assertTrue(calls.stream().anyMatch(n -> n.name().equals("h") && n.arguments().size() == 3
                && targets(graph, n, Relation.CALLS).isEmpty()));
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        }
    }

    static List<Node> targets(final Graph graph, final Node node, final Relation relation) {
        return DirectiveLifecycleChecks.targets(graph, node, relation);
    }

    static String text(final String source, final Node node) {
        return CppMacroArgumentCountStatementTest.text(source, node);
    }
}
