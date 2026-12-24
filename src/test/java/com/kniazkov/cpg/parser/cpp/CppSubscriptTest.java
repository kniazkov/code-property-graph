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
import com.kniazkov.cpg.tree.Assignment;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.CvQualifiers;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Dereference;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.Grouping;
import com.kniazkov.cpg.tree.ImplicitConversion;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.Subscript;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import com.kniazkov.cpg.tree.cpp.Sizeof;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CppSubscriptTest {
    @Test
    void exactTwoDimensionalFixtureRetainsArrayRowAndElementWithTwoConsumerConversions() throws Exception {
        final String source = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/declarators/subscript.cpp"));
        assertEquals("int a[2][3]; int f() { return a[1][2]; }\n", source);
        for (final var configuration : List.of(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build(),
            ParserConfiguration.builder(Language.CPP03).build())) {
            try (var parser = new Parser(configuration)) {
                final var original = parser.parse(source);
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var unit = (TranslationUnit) graph.root();
                    final var a = item(unit.declarations().getFirst());
                    final var outer = assertInstanceOf(Subscript.class,
                        assertInstanceOf(Return.class, unit.functions().getFirst().body().statements().getFirst()).expression().orElseThrow());
                    final var inner = assertInstanceOf(Subscript.class, outer.left());
                    final var name = assertInstanceOf(Variable.class, inner.left());
                    assertEquals("a", name.name());
                    assertEquals(1, assertInstanceOf(IntegerLiteral.class, inner.right()).value());
                    assertEquals(2, assertInstanceOf(IntegerLiteral.class, outer.right()).value());
                    assertEquals("a[1]", text(source, inner));
                    assertEquals("a[1][2]", text(source, outer));
                    assertSame(outer, graph.parent(inner).orElseThrow());
                    assertSame(inner, graph.parent(name).orElseThrow());
                    if (configuration.analysisMode() == ParserConfiguration.AnalysisMode.SYNTAX_ONLY) {
                        for (final Node node : List.of(name, inner, outer)) {
                            assertTrue(DirectiveLifecycleChecks.targets(graph, node, Relation.HAS_TYPE).isEmpty());
                            assertTrue(DirectiveLifecycleChecks.targets(graph, node, Relation.HAS_CONVERSION).isEmpty());
                        }
                    } else {
                        final var array = type(graph, a);
                        assertArray(array, 2);
                        final var row = element(graph, array);
                        assertArray(row, 3);
                        assertSame(array, type(graph, name));
                        assertSame(row, type(graph, inner));
                        assertSame(element(graph, row), type(graph, outer));
                        assertEquals(ComputedType.Kind.INT, type(graph, outer).kind());
                        assertEquals(List.of(a), DirectiveLifecycleChecks.targets(graph, name, Relation.REFERS_TO));
                        assertDecay(graph, inner, name, row);
                        assertDecay(graph, outer, inner, element(graph, row));
                    }
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
    }

    @Test
    void commutedGroupedAndPointerOperandsUseCanonicalRowsWithoutInventingBounds() throws Exception {
        final String source = "int a[2][3]; int (*p)[3]; int *q; extern int u[]; void f(){ a[1]; 1[a]; (a)[1]; p[1]; q[2]; u[0]; a[99]; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var unit = (TranslationUnit) graph.root();
                final var a = type(graph, item(unit.declarations().get(0)));
                final var p = type(graph, item(unit.declarations().get(1)));
                final var q = type(graph, item(unit.declarations().get(2)));
                final var u = type(graph, item(unit.declarations().get(3)));
                assertArray(u, null);
                final var row = element(graph, a);
                final var scalar = element(graph, row);
                final var uses = unit.functions().getFirst().body().statements().stream()
                    .map(node -> assertInstanceOf(Subscript.class, assertInstanceOf(ExpressionStatement.class, node).expression().orElseThrow())).toList();
                assertEquals("1[a]", text(source, uses.get(1)));
                assertInstanceOf(IntegerLiteral.class, uses.get(1).left());
                assertInstanceOf(Variable.class, uses.get(1).right());
                assertInstanceOf(Grouping.class, uses.get(2).left());
                for (int index : List.of(0, 1, 2, 3, 6)) {
                    assertSame(row, type(graph, uses.get(index)));
                }
                assertSame(p, assertDecay(graph, uses.get(0), uses.get(0).left(), row));
                assertSame(p, assertDecay(graph, uses.get(1), uses.get(1).right(), row));
                assertSame(p, assertDecay(graph, uses.get(2), uses.get(2).left(), row));
                assertTrue(DirectiveLifecycleChecks.targets(graph, uses.get(3), Relation.HAS_CONVERSION).isEmpty());
                assertTrue(DirectiveLifecycleChecks.targets(graph, uses.get(4), Relation.HAS_CONVERSION).isEmpty());
                assertSame(scalar, type(graph, uses.get(4)));
                assertSame(scalar, type(graph, uses.get(5)));
                assertSame(q, assertDecay(graph, uses.get(5), uses.get(5).left(), scalar));
                assertArray(type(graph, uses.get(5).left()), null);
                assertTrue(DiagnosticCollector.collect(graph).isEmpty()); // No UB or value claim for a[99].
                assertTrue(graph.property(uses.getLast(), Properties.CONSTANT_VALUE).isEmpty());
            }
        }
    }

    @Test
    void knownInvalidOperandsHaveExactDiagnosticsAndUnknownNamesAreNotGuessed() throws Exception {
        final String source = "int a[2]; int scalar; int *p,*q; void *v; int (*incomplete)[]; "
            + "void f(){ a[1.0]; scalar[1]; p[q]; v[0]; incomplete[0]; unknown[1]; a[0]; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var statements = ((TranslationUnit) graph.root()).functions().getFirst().body().statements();
                final var uses = statements.stream().map(node -> assertInstanceOf(Subscript.class,
                    assertInstanceOf(ExpressionStatement.class, node).expression().orElseThrow())).toList();
                final var diagnostics = DiagnosticCollector.collect(graph);
                assertEquals(5, diagnostics.size());
                assertTrue(diagnostics.stream().allMatch(item -> item.code().equals("type.invalidSubscript")));
                assertEquals(List.of("NON_INTEGRAL_INDEX", "NO_ARRAY_OR_POINTER", "TWO_ADDRESS_OPERANDS", "VOID_ELEMENT", "INCOMPLETE_ELEMENT"),
                    diagnostics.stream().map(item -> item.parameters().getFirst()).toList());
                assertEquals(List.of("1.0", "scalar[1]", "p[q]", "v", "incomplete"), diagnostics.stream().map(item -> text(source, item)).toList());
                for (final var invalid : uses.subList(0, 6)) {
                    assertTrue(DirectiveLifecycleChecks.targets(graph, invalid, Relation.HAS_TYPE).isEmpty());
                    assertTrue(DirectiveLifecycleChecks.targets(graph, invalid, Relation.HAS_CONVERSION).isEmpty());
                }
                assertEquals(ComputedType.Kind.INT, type(graph, uses.getLast()).kind());
                assertTrue(com.kniazkov.cpg.analysis.DiagnosticMessages.forLocale(java.util.Locale.ENGLISH)
                    .format(diagnostics.getFirst()).startsWith("Invalid built-in subscript"));
                assertTrue(com.kniazkov.cpg.analysis.DiagnosticMessages.forLocale(java.util.Locale.forLanguageTag("ru"))
                    .format(diagnostics.getFirst()).startsWith("Недопустимая встроенная индексация"));
            }
        }
    }

    @Test
    void sizeofKeepsTheRowTypeAndDoesNotExecuteEitherIndexOperand() throws Exception {
        final String source = "int a[2][3]; int f(int i){ sizeof(a); sizeof(a[++i]); return i; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(source));
            final var f = ((TranslationUnit) graph.root()).functions().getFirst();
            final var statements = f.body().statements();
            final var whole = assertInstanceOf(Sizeof.class, assertInstanceOf(ExpressionStatement.class, statements.getFirst()).expression().orElseThrow());
            final var row = assertInstanceOf(Sizeof.class, assertInstanceOf(ExpressionStatement.class, statements.get(1)).expression().orElseThrow());
            assertEquals(BigInteger.valueOf(24), graph.property(whole, Properties.UNSIGNED_CONSTANT_VALUE).orElseThrow());
            assertEquals(BigInteger.valueOf(12), graph.property(row, Properties.UNSIGNED_CONSTANT_VALUE).orElseThrow());
            final var group = assertInstanceOf(Grouping.class, row.expression().orElseThrow());
            final var subscript = assertInstanceOf(Subscript.class, group.expression());
            assertArray(type(graph, subscript), 3);
            assertDecay(graph, subscript, subscript.left(), type(graph, subscript));
            assertTrue(DirectiveLifecycleChecks.targets(graph, row, Relation.HAS_CONVERSION).isEmpty());
            assertTrue(DirectiveLifecycleChecks.targets(graph, whole, Relation.HAS_CONVERSION).isEmpty());
            final var increment = assertInstanceOf(com.kniazkov.cpg.tree.PreIncrement.class, subscript.right());
            for (final Node operand : List.of(group, subscript, subscript.left(), increment, increment.operand())) {
                for (final Relation relation : Relation.values()) {
                    if (relation.name().startsWith("CFG_") || relation.name().startsWith("DFG_")) {
                        assertTrue(graph.incoming(operand, relation).isEmpty(), relation.name());
                        assertTrue(DirectiveLifecycleChecks.targets(graph, operand, relation).isEmpty(), relation.name());
                    }
                }
            }
            final var read = assertInstanceOf(Return.class, statements.getLast()).expression().orElseThrow();
            assertEquals(Set.of(f.parameters().getFirst()), graph.incoming(read, Relation.DFG_READ));
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        }
    }

    @Test
    void digraphConstAndPointerElementsRetainTypeButNoFabricatedIndexedWrite() throws Exception {
        final String source = "extern const int a[2]; int *p[2]; int f(){ int i=1; a<:i:>; *p[0]; int b[2]; b[i]=3; return i; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(source));
            final var unit = (TranslationUnit) graph.root();
            final var f = unit.functions().getFirst();
            final var statements = f.body().statements();
            final var i = item(statements.getFirst());
            final var digraph = assertInstanceOf(Subscript.class, assertInstanceOf(ExpressionStatement.class, statements.get(1)).expression().orElseThrow());
            assertEquals("a<:i:>", text(source, digraph));
            assertEquals(CvQualifiers.CONST, type(graph, digraph).qualifiers());
            assertDecay(graph, digraph, digraph.left(), type(graph, digraph));
            final var dereference = assertInstanceOf(Dereference.class, assertInstanceOf(ExpressionStatement.class, statements.get(2)).expression().orElseThrow());
            final var pointer = assertInstanceOf(Subscript.class, dereference.operand());
            assertEquals(ComputedType.Kind.POINTER, type(graph, pointer).kind());
            assertSame(type(graph, dereference), element(graph, type(graph, pointer)));
            final var assignment = assertInstanceOf(Assignment.class, assertInstanceOf(ExpressionStatement.class, statements.get(4)).expression().orElseThrow());
            final var target = assertInstanceOf(Subscript.class, assignment.left());
            assertEquals(ComputedType.Kind.INT, type(graph, target).kind());
            assertTrue(DirectiveLifecycleChecks.targets(graph, assignment, Relation.HAS_TYPE).isEmpty());
            assertTrue(graph.incoming(assignment, Relation.DFG_WRITE).isEmpty());
            assertTrue(graph.incoming(target, Relation.DFG_WRITE).isEmpty());
            assertEquals(Set.of(i), graph.incoming(target.right(), Relation.DFG_READ));
            assertTrue(graph.incoming(target.left(), Relation.DFG_READ).isEmpty());
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        }
    }

    @Test
    void missingBracketRecoversAtNextStatementAndReplacementPreservesWrittenOperandOrder() throws Exception {
        final String source = "int a[2]; int f(){ a[1; return 1[a]; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(source));
            final var unit = (TranslationUnit) graph.root();
            final var statements = unit.functions().getFirst().body().statements();
            final var error = assertInstanceOf(com.kniazkov.cpg.tree.ErrorStatement.class, statements.getFirst());
            assertEquals("expectedToken", error.code());
            assertEquals(List.of("RIGHT_BRACKET", "SEMICOLON"), error.parameters());
            assertEquals(source.indexOf(';', source.indexOf("a[1")), error.diagnosticFragment().orElseThrow().begin().offset());
            final var recovered = assertInstanceOf(Subscript.class, assertInstanceOf(Return.class, statements.getLast()).expression().orElseThrow());
            assertEquals("1[a]", text(source, recovered));
            assertEquals(ComputedType.Kind.INT, type(graph, recovered).kind());
            assertEquals(1, DiagnosticCollector.collect(graph).size());
            final var replacement = new IntegerLiteral(null, 0);
            final var changed = assertInstanceOf(TranslationUnit.class,
                com.kniazkov.cpg.algorithms.NodeReplacer.replace(unit, java.util.Map.of(recovered.left(), replacement)).orElseThrow());
            final var replaced = assertInstanceOf(Subscript.class, assertInstanceOf(Return.class,
                changed.functions().getFirst().body().statements().getLast()).expression().orElseThrow());
            assertSame(replacement, replaced.left());
            assertSame(recovered.right(), replaced.right());
        }
    }

    @Test
    void scalarCommutativityAndIntegralIndexKindsDoNotInventElementValues() throws Exception {
        final String source = "int a[3]; class C {}; C object; C *p; int f(short i){ a[true]; a['\\1']; a[1U]; a[1L]; a[1UL]; a[i]; object[1]; p[1]; return a[1]==1[a]; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var unit = (TranslationUnit) graph.root();
                final var array = item(unit.declarations().getFirst());
                final var statements = unit.functions().getFirst().body().statements();
                final var element = element(graph, type(graph, array));
                for (int index = 0; index < 6; index++) {
                    final var use = assertInstanceOf(Subscript.class,
                        assertInstanceOf(ExpressionStatement.class, statements.get(index)).expression().orElseThrow());
                    assertSame(element, type(graph, use));
                    assertDecay(graph, use, use.left(), element);
                }
                for (int index = 6; index < 8; index++) {
                    final var use = assertInstanceOf(Subscript.class,
                        assertInstanceOf(ExpressionStatement.class, statements.get(index)).expression().orElseThrow());
                    assertTrue(DirectiveLifecycleChecks.targets(graph, use, Relation.HAS_TYPE).isEmpty());
                    assertTrue(DirectiveLifecycleChecks.targets(graph, use, Relation.HAS_CONVERSION).isEmpty());
                }
                final var equality = assertInstanceOf(com.kniazkov.cpg.tree.EqualTo.class,
                    assertInstanceOf(Return.class, statements.getLast()).expression().orElseThrow());
                final var left = assertInstanceOf(Subscript.class, equality.left());
                final var right = assertInstanceOf(Subscript.class, equality.right());
                assertSame(element, type(graph, left));
                assertSame(element, type(graph, right));
                assertSame(assertDecay(graph, left, left.left(), element), assertDecay(graph, right, right.right(), element));
                assertEquals(List.of(array), DirectiveLifecycleChecks.targets(graph, left.left(), Relation.REFERS_TO));
                assertEquals(List.of(array), DirectiveLifecycleChecks.targets(graph, right.right(), Relation.REFERS_TO));
                assertEquals(1, assertInstanceOf(IntegerLiteral.class, left.right()).value());
                assertEquals(1, assertInstanceOf(IntegerLiteral.class, right.left()).value());
                assertEquals(ComputedType.Kind.BOOL, type(graph, equality).kind());
                assertTrue(graph.property(left, Properties.CONSTANT_VALUE).isEmpty());
                assertTrue(graph.property(right, Properties.CONSTANT_VALUE).isEmpty());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void reanalysisDoesNotDuplicateConsumerLocalDecay() throws Exception {
        try (var parser = new Parser(Language.CPP03);
             var workers = java.util.concurrent.Executors.newSingleThreadExecutor()) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse("int a[2][3]; int f(){return a[1][2];}"));
            final var analyzed = com.kniazkov.cpg.analysis.GraphPassGroup.run(graph,
                List.of(new com.kniazkov.cpg.analysis.ExpressionTypePass()), workers);
            final var outer = assertInstanceOf(Subscript.class, assertInstanceOf(Return.class,
                ((TranslationUnit) analyzed.root()).functions().getFirst().body().statements().getFirst()).expression().orElseThrow());
            final var inner = assertInstanceOf(Subscript.class, outer.left());
            assertDecay(analyzed, inner, inner.left(), type(analyzed, inner));
            assertDecay(analyzed, outer, inner, type(analyzed, outer));
            assertEquals(ComputedType.Kind.INT, type(analyzed, outer).kind());
        }
    }

    private static Declarator item(final Node node) { return assertInstanceOf(Declaration.class, node).declarators().getFirst(); }
    private static ComputedType type(final Graph graph, final Node node) { return CppCvQualifierTest.type(graph, node); }
    private static ComputedType element(final Graph graph, final ComputedType type) { return CppCvQualifierTest.element(graph, type); }
    private static String text(final String source, final Node node) { return CppMacroArgumentCountStatementTest.text(source, node); }
    private static void assertArray(final ComputedType type, final Integer bound) {
        assertEquals(ComputedType.Kind.ARRAY, type.kind());
        assertEquals(bound == null ? null : BigInteger.valueOf(bound), type.arrayBound().orElse(null));
    }
    private static ComputedType assertDecay(final Graph graph, final Subscript site, final Node source, final ComputedType element) {
        final var conversions = DirectiveLifecycleChecks.targets(graph, site, Relation.HAS_CONVERSION);
        assertEquals(1, conversions.size());
        final var conversion = assertInstanceOf(ImplicitConversion.class, conversions.getFirst());
        assertEquals(List.of(source), DirectiveLifecycleChecks.targets(graph, conversion, Relation.CONVERSION_SOURCE));
        final var pointer = type(graph, conversion);
        assertEquals(ComputedType.Kind.POINTER, pointer.kind());
        assertSame(element, element(graph, pointer));
        return pointer;
    }
}
