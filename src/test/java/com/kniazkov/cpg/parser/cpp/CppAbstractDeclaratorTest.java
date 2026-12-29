/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.ArraySpecifier;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.CvQualifiers;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.ErrorDeclaration;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Parameter;
import com.kniazkov.cpg.tree.ParameterDeclarator;
import com.kniazkov.cpg.tree.PointerSpecifier;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppAbstractDeclaratorTest {
    @Test
    void exactFixtureHasNamedAndAbstractParametersWithSameCanonicalPointerToArray() throws Exception {
        final String source = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/declarators/abstract-declarator.cpp"));
        assertEquals("void f(int (*p)[3], int (*)[3]);\n", source);
        for (final var config : List.of(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build(),
            ParserConfiguration.builder(Language.CPP03).build())) {
            try (var parser = new Parser(config)) {
                final var original = parser.parse(source);
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var function = ((TranslationUnit) graph.root()).functions().getFirst();
                    final var p = function.parameters().getFirst();
                    final var unnamed = function.parameters().getLast();
                    assertEquals("p", p.name().orElseThrow());
                    assertTrue(unnamed.name().isEmpty());
                    assertTrue(unnamed.property(Properties.NAME).isEmpty());
                    assertTrue(unnamed.property(Properties.TOKEN_ORDINAL).isEmpty());
                    assertTrue(unnamed.property(Properties.DECLARATION_ORDER).isEmpty());
                    assertEquals(6, p.property(Properties.TOKEN_ORDINAL).orElseThrow());
                    assertEquals(11, p.property(Properties.DECLARATION_ORDER).orElseThrow());
                    assertEquals("int (*p)[3]", text(source, p));
                    assertEquals("int (*)[3]", text(source, unnamed));
                    assertEquals(p.typeSpelling(), unnamed.typeSpelling());
                    assertEquals(p.normalizedType(), unnamed.normalizedType());
                    assertEquals("int ( * ) [ 3 ]", p.typeSpelling());
                    for (final var parameter : List.of(p, unnamed)) {
                        final var shape = parameter.declarator().orElseThrow();
                        assertSame(parameter, graph.parent(shape).orElseThrow());
                        assertEquals(List.of(ArraySpecifier.class, PointerSpecifier.class), shape.modifiers().stream().map(Object::getClass).toList());
                        assertEquals("[3]", text(source, shape.arrays().getFirst()));
                        assertSame(shape, graph.parent(shape.arrays().getFirst()).orElseThrow());
                        final var group = shape.group().orElseThrow();
                        assertSame(group, graph.parent(shape.modifiers().getLast()).orElseThrow());
                        assertEquals(parameter == p ? "(*p)" : "(*)", text(source, group));
                        assertTrue(shape.property(Properties.NAME).isEmpty());
                    }
                    if (config.analysisMode() == ParserConfiguration.AnalysisMode.SYNTAX_ONLY) {
                        assertTrue(DirectiveLifecycleChecks.targets(graph, p, Relation.HAS_TYPE).isEmpty());
                        assertTrue(DirectiveLifecycleChecks.targets(graph, unnamed, Relation.HAS_TYPE).isEmpty());
                    } else {
                        assertEquals(1, graph.incoming(p, Relation.DECLARES).size());
                        assertTrue(graph.incoming(unnamed, Relation.DECLARES).isEmpty());
                        assertEquals(source.indexOf(", int"), graph.property(p, Properties.DECLARATION_OFFSET).orElseThrow());
                        final var pointer = type(graph, p);
                        assertSame(pointer, type(graph, unnamed));
                        assertPointerToArray(graph, pointer, 3);
                    }
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
    }

    @Test
    void recursiveParametersAndWrittenArrayAdjustmentStayDistinctFromOldSimpleParameters() throws Exception {
        final String source = "int (*global)[3]; void g(int (**p)[3], int (**)[3], const int (*const q)[3], int a[3], int x, int *, int);";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var unit = (TranslationUnit) graph.root();
                final var global = assertInstanceOf(Declaration.class, unit.declarations().getFirst()).declarators().getFirst();
                final var parameters = unit.functions().getFirst().parameters();
                assertEquals(7, parameters.size());
                final var p = type(graph, parameters.get(0));
                assertSame(p, type(graph, parameters.get(1)));
                assertEquals(ComputedType.Kind.POINTER, p.kind());
                assertSame(type(graph, global), element(graph, p));
                assertPointerToArray(graph, element(graph, p), 3);
                final var q = type(graph, parameters.get(2));
                assertPointerToArray(graph, q, 3);
                assertEquals(CvQualifiers.CONST, q.qualifiers());
                assertEquals(CvQualifiers.CONST, graph.effectiveCvQualifiers(element(graph, q)).orElseThrow());
                assertTrue(parameters.get(3).declarator().isPresent());
                final var adjusted = type(graph, parameters.get(3));
                final var written = graph.parameterWrittenType(parameters.get(3)).orElseThrow();
                assertEquals(ComputedType.Kind.POINTER, adjusted.kind());
                assertEquals(ComputedType.Kind.ARRAY, written.kind());
                assertEquals(java.math.BigInteger.valueOf(3), written.arrayBound().orElseThrow());
                assertSame(element(graph, adjusted), element(graph, written));
                assertSame(type(graph, parameters.get(5)), adjusted);
                assertSame(adjusted, graph.functionSignature(graph.functionType(unit.functions().getFirst()).orElseThrow())
                    .orElseThrow().parameters().get(3));
                for (int index = 4; index < parameters.size(); index++) {
                    assertTrue(parameters.get(index).declarator().isEmpty());
                    assertTrue(parameters.get(index).children(com.kniazkov.cpg.tree.Identifiers.PARAMETER_DECLARATOR).isEmpty());
                }
                assertEquals("int *", parameters.get(5).typeSpelling());
                assertEquals(ComputedType.Kind.POINTER, type(graph, parameters.get(5)).kind());
                assertEquals(ComputedType.Kind.INT, type(graph, parameters.get(4)).kind());
                assertSame(type(graph, parameters.get(4)), type(graph, parameters.get(6)));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void namedParameterBodyAndItsOwnBoundUseCorrectDifferentDeclarations() throws Exception {
        final String source = "int n; void f(int (*n)[n], int (*)[3]){ n; } void g(int (*p)[3]){ p; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var unit = (TranslationUnit) graph.root();
                final var outer = assertInstanceOf(Declaration.class, unit.declarations().getFirst()).declarators().getFirst();
                final var f = unit.functions().getFirst();
                final var parameter = f.parameters().getFirst();
                final var bound = parameter.declarator().orElseThrow().arrays().getFirst().bound().orElseThrow();
                assertEquals(List.of(outer), DirectiveLifecycleChecks.targets(graph, bound, Relation.REFERS_TO));
                assertEquals("int ( * ) [ n ]", parameter.typeSpelling());
                assertTrue(DirectiveLifecycleChecks.targets(graph, parameter, Relation.HAS_TYPE).isEmpty());
                final var use = assertInstanceOf(Variable.class,
                    assertInstanceOf(ExpressionStatement.class, f.body().statements().getFirst()).expression().orElseThrow());
                assertEquals(List.of(parameter), DirectiveLifecycleChecks.targets(graph, use, Relation.REFERS_TO));
                final var g = unit.functions().getLast();
                final var p = g.parameters().getFirst();
                final var read = assertInstanceOf(Variable.class,
                    assertInstanceOf(ExpressionStatement.class, g.body().statements().getFirst()).expression().orElseThrow());
                assertEquals(List.of(p), DirectiveLifecycleChecks.targets(graph, read, Relation.REFERS_TO));
                assertSame(type(graph, p), type(graph, read));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void malformedRecursiveParameterAndMissingBaseTypeRecoverAtNextDeclaration() throws Exception {
        for (final String source : List.of("void f(int (*p)[3; int tail;", "void f((*p)[3]); int tail;")) {
            try (var parser = new Parser(Language.CPP03)) {
                final var original = parser.parse(source);
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var nodes = ((TranslationUnit) graph.root()).declarations();
                    final var error = assertInstanceOf(ErrorDeclaration.class, nodes.getFirst());
                    assertEquals("expectedToken", error.code());
                    final boolean missingBracket = source.contains("[3;");
                    assertEquals(missingBracket ? List.of("RIGHT_BRACKET", "SEMICOLON") : List.of("type name", "LEFT_PAREN"),
                        error.parameters());
                    assertEquals(missingBracket ? source.indexOf(';') : source.indexOf("((") + 1,
                        error.diagnosticFragment().orElseThrow().begin().offset());
                    assertEquals("tail", assertInstanceOf(Declaration.class, nodes.getLast()).declarators().getFirst().name());
                    assertEquals(1, DiagnosticCollector.collect(graph).size());
                    assertTrue(graph.treeNodes().stream().noneMatch(Parameter.class::isInstance));
                }
            }
        }
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse("void f(int (*)[0]); int tail;");
            final var unit = (TranslationUnit) graph.root();
            final var p = unit.functions().getFirst().parameters().getFirst();
            assertTrue(p.declarator().isPresent());
            assertTrue(DirectiveLifecycleChecks.targets(graph, p, Relation.HAS_TYPE).isEmpty());
            assertEquals("type.invalidArrayBound", DiagnosticCollector.collect(graph).getFirst().code());
            assertEquals("tail", assertInstanceOf(Declaration.class, unit.declarations().getLast()).declarators().getFirst().name());
        }
    }

    @Test
    void macroAbstractGroupingAndStructuralReplacementKeepOneParentAndNoInventedName() throws Exception {
        final String source = "#define PTR (*)\nvoid f(int PTR[3]);";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(source));
            final var root = (TranslationUnit) graph.root();
            final var p = root.functions().getFirst().parameters().getFirst();
            final var shape = p.declarator().orElseThrow();
            final var group = shape.group().orElseThrow();
            assertEquals("PTR", text(source, group));
            assertTrue(p.name().isEmpty());
            assertPointerToArray(graph, type(graph, p), 3);
            final var replacement = new ParameterDeclarator(null, List.of(new PointerSpecifier(null, false)), null, List.of());
            final var changed = assertInstanceOf(TranslationUnit.class,
                com.kniazkov.cpg.algorithms.NodeReplacer.replace(root, java.util.Map.of(shape, replacement)).orElseThrow());
            assertSame(replacement, changed.functions().getFirst().parameters().getFirst().declarator().orElseThrow());
            assertTrue(changed.functions().getFirst().parameters().getFirst().name().isEmpty());
            assertTrue(com.kniazkov.cpg.algorithms.NodeReplacer.replace(root, java.util.Map.of(shape, group)).isEmpty());
        }
    }

    @Test
    void nestedParenthesesPreserveAbstractShapeWithoutChangingCanonicalType() throws Exception {
        final String source = "void f(int (((*p)))[3], int (((*)))[3], int (*(*q)[2])[3]);";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(source));
            final var params = ((TranslationUnit) graph.root()).functions().getFirst().parameters();
            final var pointer = type(graph, params.getFirst());
            assertSame(pointer, type(graph, params.get(1)));
            assertPointerToArray(graph, pointer, 3);
            for (final var parameter : params.subList(0, 2)) {
                final var shape = parameter.declarator().orElseThrow();
                final var group = shape.group().orElseThrow();
                final var middle = group.group().orElseThrow();
                final var inner = middle.group().orElseThrow();
                assertTrue(inner.group().isEmpty());
                assertSame(group, graph.parent(middle).orElseThrow());
                assertSame(middle, graph.parent(inner).orElseThrow());
                assertEquals(parameter.name().isPresent() ? "(*p)" : "(*)", text(source, inner));
            }
            final var q = type(graph, params.getLast());
            assertEquals(ComputedType.Kind.POINTER, q.kind());
            final var innerArray = element(graph, q);
            assertEquals(ComputedType.Kind.ARRAY, innerArray.kind());
            assertEquals(BigInteger.TWO, innerArray.arrayBound().orElseThrow());
            assertSame(pointer, element(graph, innerArray));
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        }
    }

    private static ComputedType type(final Graph graph, final Node node) { return CppCvQualifierTest.type(graph, node); }
    private static ComputedType element(final Graph graph, final ComputedType type) { return CppCvQualifierTest.element(graph, type); }
    private static String text(final String source, final Node node) { return CppMacroArgumentCountStatementTest.text(source, node); }
    private static void assertPointerToArray(final Graph graph, final ComputedType type, final int bound) {
        assertEquals(ComputedType.Kind.POINTER, type.kind());
        final var array = element(graph, type);
        assertEquals(ComputedType.Kind.ARRAY, array.kind());
        assertEquals(BigInteger.valueOf(bound), array.arrayBound().orElseThrow());
        assertEquals(ComputedType.Kind.INT, element(graph, array).kind());
    }
}
