/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.parser.TranslationUnitOptions;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.AddressOf;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.Grouping;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.PointerSpecifier;
import com.kniazkov.cpg.tree.PreIncrement;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import com.kniazkov.cpg.tree.cpp.Sizeof;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CppSizeofTest {
    @Test
    void exactFixtureDistinguishesTypeAndUnevaluatedExpressionWithTargetDependentValues() throws Exception {
        final String source = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/declarators/sizeof.cpp"));
        assertEquals("int f(int x) { return sizeof(int*) + sizeof(++x); }\n", source);
        for (final var configuration : List.of(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build(),
            ParserConfiguration.builder(Language.CPP03).build())) {
            try (var parser = new Parser(configuration)) {
                for (final var model : List.of(CppTargetDataModel.ILP32, CppTargetDataModel.LP64)) {
                    final var original = parser.parse(new StringSource("fixture.cpp", source),
                        TranslationUnitOptions.DEFAULT.withCppDataModel(model));
                    for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                        final var f = ((TranslationUnit) graph.root()).functions().getFirst();
                        final var x = f.parameters().getFirst();
                        final var sum = assertInstanceOf(Addition.class,
                            assertInstanceOf(Return.class, f.body().statements().getFirst()).expression().orElseThrow());
                        final var left = assertInstanceOf(Sizeof.class, sum.left());
                        final var right = assertInstanceOf(Sizeof.class, sum.right());
                        final var type = left.typeId().orElseThrow();
                        assertTrue(left.expression().isEmpty());
                        assertTrue(right.typeId().isEmpty());
                        assertEquals("sizeof(int*)", text(source, left));
                        assertEquals("int*", text(source, type));
                        assertEquals("sizeof(++x)", text(source, right));
                        assertEquals("(++x)", text(source, right.expression().orElseThrow()));
                        final var star = assertInstanceOf(PointerSpecifier.class, type.declarator().orElseThrow().modifiers().getFirst());
                        assertEquals("*", text(source, star));
                        assertSame(left, graph.parent(type).orElseThrow());
                        assertTrue(type.property(Properties.NAME).isEmpty());
                        assertTrue(graph.incoming(type, Relation.DECLARES).isEmpty());
                        final var group = assertInstanceOf(Grouping.class, right.expression().orElseThrow());
                        final var increment = assertInstanceOf(PreIncrement.class, group.expression());
                        final var read = assertInstanceOf(Variable.class, increment.operand());
                        assertEquals("++x", text(source, increment));
                        assertEquals("x", read.name());
                        if (configuration.analysisMode() == ParserConfiguration.AnalysisMode.SYNTAX_ONLY) {
                            assertTrue(DirectiveLifecycleChecks.targets(graph, left, Relation.HAS_TYPE).isEmpty());
                            assertTrue(graph.property(left, Properties.UNSIGNED_CONSTANT_VALUE).isEmpty());
                        } else {
                            final var pointer = type(graph, type);
                            assertEquals(ComputedType.Kind.POINTER, pointer.kind());
                            assertSame(type(graph, x), CppCvQualifierTest.element(graph, pointer));
                            assertEquals(List.of(x), DirectiveLifecycleChecks.targets(graph, read, Relation.REFERS_TO));
                            assertSame(type(graph, x), type(graph, increment));
                            final var kind = model == CppTargetDataModel.LP64 ? ComputedType.Kind.UNSIGNED_LONG : ComputedType.Kind.UNSIGNED_INT;
                            assertEquals(kind, type(graph, left).kind());
                            assertSame(type(graph, left), type(graph, right));
                            assertSize(graph, left, model.pointerBits() / model.charBits());
                            assertSize(graph, right, model.intBits() / model.charBits());
                            assertSize(graph, sum, (model.pointerBits() + model.intBits()) / model.charBits());
                            for (final Node unevaluated : List.of(type, star, group, increment, read)) {
                                assertNoExecution(graph, unevaluated);
                            }
                        }
                        assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                    }
                }
            }
        }
    }

    @Test
    void knownArrayAndPointerSizesUseExactDimensionsAndNoArrayDecay() throws Exception {
        final String source = "int a[2][3]; int f(){ sizeof(int); sizeof a; sizeof(int[3]); sizeof(int (*)[3]); sizeof(int[2][3]); return 1; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(source));
            final var unit = (TranslationUnit) graph.root();
            final var statements = unit.functions().getFirst().body().statements();
            final var sizes = statements.subList(0, 5).stream().map(item -> assertInstanceOf(Sizeof.class,
                assertInstanceOf(ExpressionStatement.class, item).expression().orElseThrow())).toList();
            assertSize(graph, sizes.get(0), 4);
            assertSize(graph, sizes.get(1), 24);
            assertSize(graph, sizes.get(2), 12);
            assertSize(graph, sizes.get(3), 8);
            assertSize(graph, sizes.get(4), 24);
            final var a = assertInstanceOf(Declaration.class, unit.declarations().getFirst()).declarators().getFirst();
            assertEquals(List.of(a), DirectiveLifecycleChecks.targets(graph, sizes.get(1).expression().orElseThrow(), Relation.REFERS_TO));
            assertTrue(DirectiveLifecycleChecks.targets(graph, sizes.get(1).expression().orElseThrow(), Relation.HAS_TYPE).isEmpty());
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        }
    }

    @Test
    void voidIncompleteAndUnrepresentableSizeDiagnoseOperandWithoutDuplicateErrors() throws Exception {
        final String source = "extern int a[]; int f(){ sizeof(void); sizeof a; sizeof(int[18446744073709551615UL]); sizeof(int[0]); return 1; } int tail;";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var unit = (TranslationUnit) graph.root();
                final var diagnostics = DiagnosticCollector.collect(graph);
                assertEquals(List.of("type.invalidSizeof", "type.invalidSizeof", "type.invalidSizeof", "type.invalidArrayBound"),
                    diagnostics.stream().map(item -> item.code()).toList());
                assertEquals(List.of("VOID", "INCOMPLETE_ARRAY", "UNREPRESENTABLE_SIZE", "ZERO"),
                    diagnostics.stream().map(item -> item.parameters().getFirst()).toList());
                assertEquals(List.of("void", "a", "int[18446744073709551615UL]", "0"),
                    diagnostics.stream().map(item -> text(source, item)).toList());
                assertTrue(com.kniazkov.cpg.analysis.DiagnosticMessages.forLocale(java.util.Locale.ENGLISH)
                    .format(diagnostics.getFirst()).startsWith("Invalid sizeof operand"));
                assertTrue(com.kniazkov.cpg.analysis.DiagnosticMessages.forLocale(java.util.Locale.forLanguageTag("ru"))
                    .format(diagnostics.getFirst()).startsWith("Недопустимый операнд sizeof"));
                for (final var statement : unit.functions().getFirst().body().statements().subList(0, 4)) {
                    final var size = assertInstanceOf(Sizeof.class, assertInstanceOf(ExpressionStatement.class, statement).expression().orElseThrow());
                    assertTrue(DirectiveLifecycleChecks.targets(graph, size, Relation.HAS_TYPE).isEmpty());
                    assertTrue(graph.property(size, Properties.UNSIGNED_CONSTANT_VALUE).isEmpty());
                }
                assertEquals("tail", assertInstanceOf(Declaration.class, unit.declarations().getLast()).declarators().getFirst().name());
            }
        }
    }

    @Test
    void unevaluatedAddressAndCallDoNotPolluteExecutedCallOrReachingDefinitions() throws Exception {
        final String source = "int g(){return 1;} int f(){int x=1; sizeof(&x); sizeof(g()); return x+g(); }";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(source));
            final var unit = (TranslationUnit) graph.root();
            final var g = unit.functions().getFirst();
            final var f = unit.functions().getLast();
            final var statements = f.body().statements();
            final var x = assertInstanceOf(Declaration.class, statements.getFirst()).declarators().getFirst();
            final var addressSize = assertInstanceOf(Sizeof.class, assertInstanceOf(ExpressionStatement.class, statements.get(1)).expression().orElseThrow());
            final var callSize = assertInstanceOf(Sizeof.class, assertInstanceOf(ExpressionStatement.class, statements.get(2)).expression().orElseThrow());
            final var address = assertInstanceOf(AddressOf.class, assertInstanceOf(Grouping.class, addressSize.expression().orElseThrow()).expression());
            final var hiddenCall = assertInstanceOf(NamedCall.class, assertInstanceOf(Grouping.class, callSize.expression().orElseThrow()).expression());
            assertSize(graph, addressSize, 8);
            assertSize(graph, callSize, 4);
            assertTrue(DirectiveLifecycleChecks.targets(graph, hiddenCall, Relation.CALLS).isEmpty());
            assertEquals(ComputedType.Kind.INT, type(graph, hiddenCall).kind());
            assertNoExecution(graph, hiddenCall);
            assertNoExecution(graph, address);
            assertNoExecution(graph, address.operand());
            final var sum = assertInstanceOf(Addition.class, assertInstanceOf(Return.class, statements.getLast()).expression().orElseThrow());
            assertEquals(Set.of(x), graph.incoming(sum.left(), Relation.DFG_READ));
            assertEquals(List.of(g), DirectiveLifecycleChecks.targets(graph, sum.right(), Relation.CALLS));
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        }
    }

    @Test
    void selectedConstantsObtainTypeEvidenceButCustomAndUnknownLayoutsRemainUnknown() throws Exception {
        final var constants = ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.CONSTANTS).build();
        final String source = "int g(){return 1;} int f(int x){ sizeof(bool); sizeof(float); sizeof(x); sizeof(g()); return 0; }";
        for (final var model : List.of(CppTargetDataModel.LP64, new CppTargetDataModel(8, 16, 32, 64, 32, true))) {
            try (var parser = new Parser(constants)) {
                final var graph = parser.parse(new StringSource("sizeof.cpp", source), TranslationUnitOptions.DEFAULT.withCppDataModel(model));
                final var f = ((TranslationUnit) graph.root()).functions().getLast();
                final var statements = f.body().statements();
                final var sizes = statements.subList(0, 4).stream().map(item -> assertInstanceOf(Sizeof.class,
                    assertInstanceOf(ExpressionStatement.class, item).expression().orElseThrow())).toList();
                for (int index = 0; index < 2; index++) {
                    assertTrue(graph.property(sizes.get(index), Properties.UNSIGNED_CONSTANT_VALUE).isEmpty());
                }
                if (model == CppTargetDataModel.LP64) {
                    assertSize(graph, sizes.get(2), 4);
                    assertSize(graph, sizes.get(3), 4);
                } else {
                    for (final var size : sizes) {
                        assertTrue(DirectiveLifecycleChecks.targets(graph, size, Relation.HAS_TYPE).isEmpty());
                        assertTrue(graph.property(size, Properties.UNSIGNED_CONSTANT_VALUE).isEmpty());
                    }
                }
                assertTrue(graph.treeNodes().stream().filter(NamedCall.class::isInstance)
                    .allMatch(node -> DirectiveLifecycleChecks.targets(graph, node, Relation.CALLS).isEmpty()));
            }
        }
    }

    @Test
    void mutuallyExclusiveOperandsAndReplacementKeepActualStructure() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse("int f(int x){ return sizeof(int*)+sizeof x; }");
            final var root = (TranslationUnit) graph.root();
            final var sum = assertInstanceOf(Addition.class,
                assertInstanceOf(Return.class, root.functions().getFirst().body().statements().getFirst()).expression().orElseThrow());
            final var left = assertInstanceOf(Sizeof.class, sum.left());
            final var right = assertInstanceOf(Sizeof.class, sum.right());
            final var typeId = left.typeId().orElseThrow();
            final var expression = right.expression().orElseThrow();
            final var builder = Sizeof.TYPE.builder();
            assertTrue(builder.setChildren(com.kniazkov.cpg.tree.Identifiers.CPP_TYPE_ID, List.of(typeId)));
            assertFalse(builder.setChildren(com.kniazkov.cpg.tree.Identifiers.OPERAND, List.of(expression)));
            assertTrue(builder.valid());
            assertThrows(IllegalArgumentException.class, () -> new Sizeof(null, expression, typeId));
            final var replacement = new com.kniazkov.cpg.tree.cpp.CppTypeId(null, "int", "int", com.kniazkov.cpg.tree.CvQualifiers.NONE, null);
            final var changed = assertInstanceOf(TranslationUnit.class, com.kniazkov.cpg.algorithms.NodeReplacer.replace(
                root, java.util.Map.of(typeId, replacement)).orElseThrow());
            final var changedSum = assertInstanceOf(Addition.class, assertInstanceOf(Return.class,
                changed.functions().getFirst().body().statements().getFirst()).expression().orElseThrow());
            assertSame(replacement, assertInstanceOf(Sizeof.class, changedSum.left()).typeId().orElseThrow());
            assertSame(typeId, left.typeId().orElseThrow());
            assertTrue(com.kniazkov.cpg.algorithms.NodeReplacer.replace(root, java.util.Map.of(typeId, expression)).isEmpty());
        }
    }

    @Test
    void malformedTypeIdRecoversAndIdentifierParenthesesRemainExpressionSyntax() throws Exception {
        final String source = "int T; int f(){ sizeof(int x); sizeof(T); return 1; } int tail;";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var unit = (TranslationUnit) graph.root();
                final var statements = unit.functions().getFirst().body().statements();
                final var error = assertInstanceOf(com.kniazkov.cpg.tree.ErrorStatement.class, statements.getFirst());
                assertEquals("expectedToken", error.code());
                assertEquals(List.of("abstract declarator", "IDENTIFIER"), error.parameters());
                assertEquals(source.indexOf("x)"), error.diagnosticFragment().orElseThrow().begin().offset());
                final var size = assertInstanceOf(Sizeof.class, assertInstanceOf(ExpressionStatement.class, statements.get(1)).expression().orElseThrow());
                final var operand = assertInstanceOf(Variable.class, assertInstanceOf(Grouping.class, size.expression().orElseThrow()).expression());
                assertTrue(size.typeId().isEmpty());
                final var t = assertInstanceOf(Declaration.class, unit.declarations().getFirst()).declarators().getFirst();
                assertEquals(List.of(t), DirectiveLifecycleChecks.targets(graph, operand, Relation.REFERS_TO));
                assertSize(graph, size, 4);
                assertInstanceOf(Return.class, statements.getLast());
                assertEquals("tail", assertInstanceOf(Declaration.class, unit.declarations().getLast()).declarators().getFirst().name());
                assertEquals(1, DiagnosticCollector.collect(graph).size());
            }
        }
    }

    private static ComputedType type(final Graph graph, final Node node) { return CppCvQualifierTest.type(graph, node); }
    private static String text(final String source, final Node node) { return CppMacroArgumentCountStatementTest.text(source, node); }
    private static void assertSize(final Graph graph, final Node node, final int size) {
        assertEquals(BigInteger.valueOf(size), graph.property(node, Properties.UNSIGNED_CONSTANT_VALUE).orElseThrow());
    }
    private static void assertNoExecution(final Graph graph, final Node node) {
        for (final Relation relation : Relation.values()) {
            if (relation.name().startsWith("CFG_") || relation.name().startsWith("DFG_") || relation == Relation.CALLS) {
                assertTrue(graph.incoming(node, relation).isEmpty(), relation.name());
                assertTrue(DirectiveLifecycleChecks.targets(graph, node, relation).isEmpty(), relation.name());
            }
        }
    }
}
