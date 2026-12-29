/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.algorithms.NodeReplacer;
import com.kniazkov.cpg.algorithms.TreeCloner;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.*;
import com.kniazkov.cpg.tree.cpp.CppTypeId;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CppRecursiveFunctionDeclaratorTest {
    @Test
    void namedRecursiveFunctionAndArrayLayersKeepWrittenOrderAndOneName() throws Exception {
        final String source = "int (*fp)(int); int (*a[2])(int); int (&r)(int); "
            + "typedef int F(int); int (*good())[3]; int (*mixed[2])(int)[3]; "
            + "int bad[2](int); int alsoBad(int)[2]; int plain[2];";
        for (final var config : configurations()) {
            try (var parser = new Parser(config)) {
                final var raw = parser.parse(new StringSource("functions.cpp", source));
                for (final var graph : List.of(raw, DirectiveLifecycleChecks.roundTrip(raw))) {
                    final var nodes = ((TranslationUnit) graph.root()).declarations();
                    final var items = nodes.stream().map(n -> n instanceof Function function ? function : item(n)).toList();
                    assertEquals(List.of("fp", "a", "r", "F", "good", "mixed", "bad", "alsoBad", "plain"),
                        items.stream().map(n -> n.property(Properties.NAME).orElseThrow()).toList());
                    final var fp = assertInstanceOf(Declarator.class, items.get(0));
                    final var a = assertInstanceOf(Declarator.class, items.get(1));
                    final var r = assertInstanceOf(Declarator.class, items.get(2));
                    final var alias = assertInstanceOf(Declarator.class, items.get(3));
                    final var good = assertInstanceOf(Function.class, items.get(4));
                    final var mixed = assertInstanceOf(Declarator.class, items.get(5));
                    final var bad = assertInstanceOf(Declarator.class, items.get(6));
                    final var alsoBad = assertInstanceOf(Function.class, items.get(7));
                    final var plain = assertInstanceOf(Declarator.class, items.get(8));
                    final var goodShape = good.declarator().orElseThrow();
                    final var badShape = alsoBad.declarator().orElseThrow();
                    assertLayers(fp, FunctionSuffix.class, PointerSpecifier.class);
                    assertLayers(a, FunctionSuffix.class, PointerSpecifier.class, ArraySpecifier.class);
                    assertLayers(r, FunctionSuffix.class, ReferenceSpecifier.class);
                    assertLayers(alias, FunctionSuffix.class);
                    assertEquals(List.of(ArraySpecifier.class, PointerSpecifier.class, FunctionSuffix.class),
                        goodShape.modifiers().stream().map(Object::getClass).toList());
                    assertLayers(mixed, ArraySpecifier.class, FunctionSuffix.class, PointerSpecifier.class, ArraySpecifier.class);
                    assertLayers(bad, FunctionSuffix.class, ArraySpecifier.class);
                    assertEquals(List.of(ArraySpecifier.class, FunctionSuffix.class),
                        badShape.modifiers().stream().map(Object::getClass).toList());
                    assertEquals("(*fp)", text(source, fp.group().orElseThrow()));
                    assertEquals("(*a[2])", text(source, a.group().orElseThrow()));
                    assertEquals("[2]", text(source, a.group().orElseThrow().arrays().getFirst()));
                    assertEquals("(int)", text(source, fp.suffixes().getFirst()));
                    assertSame(fp, graph.parent(fp.suffixes().getFirst()).orElseThrow());
                    assertEquals("(*good())", text(source, goodShape.group().orElseThrow()));
                    assertEquals("()", text(source, goodShape.group().orElseThrow().suffixes().getFirst()));
                    assertEquals(List.of("(int)", "[3]"), mixed.suffixes().stream().map(n -> text(source, n)).toList());
                    assertEquals(List.of("[2]", "(int)"), bad.suffixes().stream().map(n -> text(source, n)).toList());
                    assertEquals(List.of("(int)", "[2]"), badShape.suffixes().stream().map(n -> text(source, n)).toList());
                    assertEquals(List.of(bad.suffixes().getFirst()), bad.arrays());
                    assertEquals(List.of(), bad.children(Identifiers.ARRAY_SPECIFIER));
                    assertEquals(bad.suffixes(), bad.children(Identifiers.DECLARATOR_SUFFIX));
                    assertEquals(plain.arrays(), plain.children(Identifiers.ARRAY_SPECIFIER));
                    assertEquals(List.of(), plain.children(Identifiers.DECLARATOR_SUFFIX));
                    assertTrue(nodes.stream().filter(Declaration.class::isInstance).map(Declaration.class::cast)
                        .filter(Declaration::isTypedef).anyMatch(d -> d.declarators().contains(alias)));
                    for (final var item : items.subList(0, 8)) {
                        if (config.analysisMode() != ParserConfiguration.AnalysisMode.SYNTAX_ONLY && (item == fp || item == a)) {
                            final var pointer = CppParameterAdjustmentTest.type(graph, fp);
                            assertEquals(ComputedType.Kind.POINTER, pointer.kind());
                            assertEquals(ComputedType.Kind.FUNCTION, CppParameterAdjustmentTest.element(graph, pointer).kind());
                            final var array = CppParameterAdjustmentTest.type(graph, a);
                            assertEquals(ComputedType.Kind.ARRAY, array.kind());
                            assertSame(pointer, CppParameterAdjustmentTest.element(graph, array));
                        } else if (config.analysisMode() != ParserConfiguration.AnalysisMode.SYNTAX_ONLY && item == r) {
                            final var refType = CppParameterAdjustmentTest.type(graph, r);
                            assertEquals(ComputedType.Kind.REFERENCE, refType.kind());
                            assertSame(CppParameterAdjustmentTest.element(graph, CppParameterAdjustmentTest.type(graph, fp)),
                                CppParameterAdjustmentTest.element(graph, refType));
                        } else if (config.analysisMode() != ParserConfiguration.AnalysisMode.SYNTAX_ONLY && item == alias) {
                            final var functionType = CppParameterAdjustmentTest.type(graph, alias);
                            assertSame(CppParameterAdjustmentTest.element(graph, CppParameterAdjustmentTest.type(graph, fp)), functionType);
                            assertEquals(1, graph.functionSignature(functionType).orElseThrow().parameters().size());
                        } else if (config.analysisMode() != ParserConfiguration.AnalysisMode.SYNTAX_ONLY && item == good) {
                            final var pointer = CppParameterAdjustmentTest.type(graph, good);
                            assertEquals(ComputedType.Kind.POINTER, pointer.kind());
                            final var array = CppParameterAdjustmentTest.element(graph, pointer);
                            assertEquals(ComputedType.Kind.ARRAY, array.kind());
                            assertEquals(java.math.BigInteger.valueOf(3), array.arrayBound().orElseThrow());
                            assertSame(pointer, graph.functionSignature(graph.functionType(good).orElseThrow()).orElseThrow().result());
                        } else {
                            assertTrue(targets(graph, item, Relation.HAS_TYPE).isEmpty());
                        }
                        if (item instanceof Declarator declaration) {
                            assertTrue(declaration.group().stream().allMatch(g -> g.property(Properties.NAME).isEmpty()));
                        } else {
                            final var shape = ((Function) item).declarator().orElseThrow();
                            assertTrue(shape.property(Properties.NAME).isEmpty());
                            assertTrue(shape.group().stream().allMatch(g -> g.property(Properties.NAME).isEmpty()));
                        }
                    }
                    final var errors = DiagnosticCollector.collect(graph);
                    if (config.analysisMode() == ParserConfiguration.AnalysisMode.SYNTAX_ONLY) {
                        assertTrue(errors.isEmpty(), source);
                    } else {
                        assertEquals(List.of("type.invalidFunctionResult", "type.invalidArrayElement", "type.invalidFunctionResult"),
                            errors.stream().map(Diagnostic::code).toList());
                        assertEquals(List.of(List.of("ARRAY_RESULT"), List.of("FUNCTION_ELEMENT"), List.of("ARRAY_RESULT")),
                            errors.stream().map(Diagnostic::parameters).toList());
                        assertEquals(List.of("[3]", "[2]", "[2]"), errors.stream().map(n -> text(source,n)).toList());
                    }
                    if (config.analysisMode() != ParserConfiguration.AnalysisMode.SYNTAX_ONLY) {
                        assertEquals("DECLARATION_ONLY", graph.property(good, Properties.DECLARATION_KIND).orElseThrow());
                        assertEquals("TYPE_ALIAS", graph.property(alias, Properties.DECLARATION_KIND).orElseThrow());
                        assertEquals(1, targets(graph, plain, Relation.HAS_TYPE).size());
                    }
                }
            }
        }
    }

    @Test
    void namedAndAbstractClausesHaveExactRangesAndKeepOrdinaryParameterProjection() throws Exception {
        final String source = "void f(int g(int), int(*p)(int), int (*)(void), int (*q)(...), "
            + "int (*r)(int,...), int (*s)(int...), int (int), int (), int (void)); "
            + "int test(){ sizeof(int (*)(int)); sizeof(int (int)); return 0; }";
        for (final var config : configurations()) {
            try (var parser = new Parser(config)) {
                final var raw = parser.parse(new StringSource("abstract.cpp", source));
                for (final var graph : List.of(raw, DirectiveLifecycleChecks.roundTrip(raw))) {
                    final var unit = (TranslationUnit) graph.root();
                    final var parameters = unit.functions().getFirst().parameters();
                    assertEquals(9, parameters.size());
                    assertEquals(List.of("g", "p", "", "q", "r", "s", "", "", ""),
                        parameters.stream().map(p -> p.name().orElse("")).toList());
                    final var clauses = parameters.stream().map(p -> assertInstanceOf(FunctionSuffix.class,
                        p.declarator().orElseThrow().suffixes().getFirst())).toList();
                    assertEquals(List.of("(int)", "(int)", "(void)", "(...)", "(int,...)", "(int...)", "(int)", "()", "(void)"),
                        clauses.stream().map(c -> text(source, c)).toList());
                    assertTrue(clauses.get(2).writtenVoid().isPresent());
                    assertTrue(clauses.get(8).writtenVoid().isPresent());
                    assertFalse(clauses.get(7).writtenVoid().isPresent());
                    assertTrue(clauses.get(3).ellipsis().isPresent());
                    assertTrue(clauses.get(4).ellipsis().orElseThrow().precededByComma());
                    assertFalse(clauses.get(5).ellipsis().orElseThrow().precededByComma());
                    for (int i = 0; i < clauses.size(); i++) {
                        final var shape = parameters.get(i).declarator().orElseThrow();
                        final var clause = clauses.get(i);
                        assertSame(shape, graph.parent(clause).orElseThrow());
                        assertTrue(shape.property(Properties.NAME).isEmpty());
                        final boolean known = config.analysisMode() != ParserConfiguration.AnalysisMode.SYNTAX_ONLY
                            && !clauses.get(i).ellipsis().isPresent();
                        if (known) {
                            final var adjusted = assertInstanceOf(ComputedType.class,
                                targets(graph, parameters.get(i), Relation.HAS_TYPE).getFirst());
                            assertEquals(ComputedType.Kind.POINTER, adjusted.kind());
                            final var element = assertInstanceOf(ComputedType.class, targets(graph, adjusted, Relation.TYPE_ELEMENT).getFirst());
                            assertEquals(ComputedType.Kind.FUNCTION, element.kind());
                            final var signature = graph.functionSignature(element).orElseThrow();
                            assertEquals(clause.parameters().size(), signature.parameters().size());
                            final var written = graph.parameterWrittenType(parameters.get(i)).orElseThrow();
                            assertSame(parameters.get(i).declarator().orElseThrow().modifiers().getLast() instanceof FunctionSuffix
                                ? element : adjusted, written);
                        } else {
                            assertTrue(targets(graph, parameters.get(i), Relation.HAS_TYPE).isEmpty());
                        }
                        for (final var parameter : clause.parameters()) {
                            assertTrue(parameter.name().isEmpty());
                            assertSame(clause, graph.parent(parameter).orElseThrow());
                            if (config.analysisMode() != ParserConfiguration.AnalysisMode.SYNTAX_ONLY) {
                                assertEquals(1, targets(graph, parameter, Relation.HAS_TYPE).size());
                            }
                        }
                    }
                    if (config.analysisMode() != ParserConfiguration.AnalysisMode.SYNTAX_ONLY) {
                        assertSame(targets(graph, parameters.get(0), Relation.HAS_TYPE).getFirst(),
                            targets(graph, parameters.get(1), Relation.HAS_TYPE).getFirst());
                        assertSame(targets(graph, parameters.get(0), Relation.HAS_TYPE).getFirst(),
                            targets(graph, parameters.get(6), Relation.HAS_TYPE).getFirst());
                        assertSame(targets(graph, parameters.get(2), Relation.HAS_TYPE).getFirst(),
                            targets(graph, parameters.get(7), Relation.HAS_TYPE).getFirst());
                        assertSame(targets(graph, parameters.get(2), Relation.HAS_TYPE).getFirst(),
                            targets(graph, parameters.get(8), Relation.HAS_TYPE).getFirst());
                    }
                    final var targets = graph.treeNodes().stream().filter(CppTypeId.class::isInstance).map(CppTypeId.class::cast).toList();
                    assertEquals(List.of("int (*)(int)", "int (int)"), targets.stream().map(t -> text(source, t)).sorted().toList());
                    assertTrue(targets.stream().allMatch(t -> t.declarator().orElseThrow().modifiers().stream()
                        .anyMatch(FunctionSuffix.class::isInstance)));
                    for (final var target : targets) {
                        if (config.analysisMode() != ParserConfiguration.AnalysisMode.SYNTAX_ONLY
                            && text(source, target).equals("int (*)(int)")) {
                            assertSame(CppParameterAdjustmentTest.type(graph, parameters.get(1)),
                                CppParameterAdjustmentTest.type(graph, target));
                        } else {
                            assertTrue(targets(graph, target, Relation.HAS_TYPE).isEmpty());
                        }
                    }
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty(), source);
                }
            }
        }
    }

    @Test
    void prototypeNamesStayInTheirOwnScopesAndNeverHideExternalNames() throws Exception {
        final String source = "int nested; int (*fp)(int nested); "
            + "void f(int (*callback)(int inner), int outer){ nested; inner; outer; callback; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(new StringSource("scope.cpp", source));
            for (final var graph : List.of(raw, DirectiveLifecycleChecks.roundTrip(raw))) {
                final var unit = (TranslationUnit) graph.root();
                final var external = item(unit.declarations().getFirst());
                final var fp = item(unit.declarations().get(1));
                final var function = unit.functions().getFirst();
                final var callback = function.parameters().getFirst();
                final var outer = function.parameters().getLast();
                final var firstClause = assertInstanceOf(FunctionSuffix.class, fp.suffixes().getFirst());
                final var nestedClause = assertInstanceOf(FunctionSuffix.class, callback.declarator().orElseThrow().suffixes().getFirst());
                final var inner = nestedClause.parameters().getFirst();
                final var local = firstClause.parameters().getFirst();
                final var unitScope = graph.scope(unit).orElseThrow();
                final var functionScope = graph.scope(function).orElseThrow();
                final var firstScope = graph.scope(firstClause).orElseThrow();
                final var nestedScope = graph.scope(nestedClause).orElseThrow();
                assertNotSame(unitScope, firstScope);
                assertNotSame(functionScope, nestedScope);
                assertEquals(List.of(local), targets(graph, firstScope, Relation.DECLARES));
                assertEquals(List.of(inner), targets(graph, nestedScope, Relation.DECLARES));
                assertEquals(java.util.Set.of(firstScope), graph.incoming(local, Relation.DECLARES));
                assertEquals(java.util.Set.of(nestedScope), graph.incoming(inner, Relation.DECLARES));
                assertEquals(List.of(unitScope), targets(graph, firstScope, Relation.PARENT_SCOPE));
                assertEquals(List.of(functionScope), targets(graph, nestedScope, Relation.PARENT_SCOPE));
                assertEquals("DECLARATION_ONLY", graph.property(inner, Properties.DECLARATION_KIND).orElseThrow());
                final var reads = function.body().statements().stream().map(s ->
                    assertInstanceOf(ExpressionStatement.class, s).expression().orElseThrow()).toList();
                assertEquals(List.of(external), targets(graph, reads.get(0), Relation.REFERS_TO));
                assertEquals(List.of(), targets(graph, reads.get(1), Relation.REFERS_TO));
                assertEquals(List.of(outer), targets(graph, reads.get(2), Relation.REFERS_TO));
                assertEquals(List.of(callback), targets(graph, reads.get(3), Relation.REFERS_TO));
                // A proved function-pointer parameter is real local storage;
                // its nested prototype's parameter must never become a local seed.
                assertEquals(java.util.Set.of(callback), graph.incoming(reads.get(3), Relation.DFG_READ));
                assertTrue(graph.incoming(reads.get(1), Relation.DFG_READ).isEmpty());
                assertEquals(java.util.Set.of(outer), graph.incoming(reads.get(2), Relation.DFG_READ));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty(), source);
            }
        }
    }

    @Test
    void includedFunctionShapedParameterHasOnlyItsActualPhysicalRange() throws Exception {
        final String source = "int (*fp)(\n#include \"parameters.h\"\n);";
        final String header = "int g(int)\n";
        final var config = ParserConfiguration.builder(Language.CPP03)
            .sourceProvider(com.kniazkov.cpg.parser.SourceProvider.inMemory(Map.of("parameters.h", header))).build();
        try (var parser = new Parser(config)) {
            final var raw = parser.parse(new StringSource("main.cpp", source));
            for (final var graph : List.of(raw, DirectiveLifecycleChecks.roundTrip(raw))) {
                final var fp = item(((TranslationUnit) graph.root()).declarations().getFirst());
                final var clause = assertInstanceOf(FunctionSuffix.class, fp.suffixes().getFirst());
                assertTrue(clause.fragment().isEmpty());
                final var parameter = clause.parameters().getFirst();
                assertEquals("g", parameter.name().orElseThrow());
                final var nested = assertInstanceOf(FunctionSuffix.class,
                    parameter.declarator().orElseThrow().suffixes().getFirst());
                assertEquals("(int)", text(header, nested));
                assertTrue(nested.fragment().orElseThrow().source().name().endsWith("parameters.h"));
                assertSame(parameter.declarator().orElseThrow(), graph.parent(nested).orElseThrow());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void earlierPrototypeParameterShadowsAliasOnlyInsideItsOwnClause() throws Exception {
        final String source = "typedef int T; int (*f)(int T, int (*p)[sizeof(T)]); "
            + "int run(){ sizeof(T); return 0; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("shadow.cpp", source));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var unit = (TranslationUnit) graph.root();
                final var alias = item(unit.declarations().getFirst());
                final var f = item(unit.declarations().get(1));
                final var clause = assertInstanceOf(FunctionSuffix.class, f.suffixes().getFirst());
                final var first = clause.parameters().getFirst();
                final var shape = clause.parameters().getLast().declarator().orElseThrow();
                final var inner = assertInstanceOf(com.kniazkov.cpg.tree.cpp.Sizeof.class, shape.arrays().getFirst().bound().orElseThrow());
                assertEquals(List.of(first), targets(graph, assertInstanceOf(Grouping.class, inner.expression().orElseThrow()).expression(), Relation.REFERS_TO));
                final var outer = assertInstanceOf(com.kniazkov.cpg.tree.cpp.Sizeof.class,
                    assertInstanceOf(ExpressionStatement.class, unit.functions().getFirst().body().statements().getFirst()).expression().orElseThrow());
                assertEquals(List.of(alias), targets(graph, outer.typeId().orElseThrow().typeIdentifier().orElseThrow(), Relation.REFERS_TO));
            }
        }
    }

    @Test
    void cvAndReferencePrefixesRemainSeparateFromFunctionSuffixes() throws Exception {
        final String source = "const int (*const p)(int); extern int (&r)(int); void f(int &g(int), int (*const q)(int));";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(new StringSource("qualifiers.cpp", source));
            for (final var graph : List.of(raw, DirectiveLifecycleChecks.roundTrip(raw))) {
                final var unit = (TranslationUnit) graph.root();
                final var group = assertInstanceOf(Declaration.class, unit.declarations().getFirst());
                assertTrue(group.isConst());
                final var p = group.declarators().getFirst();
                assertEquals(CvQualifiers.CONST, assertInstanceOf(PointerSpecifier.class, p.modifiers().getLast()).qualifiers());
                assertLayers(p, FunctionSuffix.class, PointerSpecifier.class);
                assertLayers(item(unit.declarations().get(1)), FunctionSuffix.class, ReferenceSpecifier.class);
                final var parameters = unit.functions().getFirst().parameters();
                assertEquals(List.of(ReferenceSpecifier.class, FunctionSuffix.class),
                    parameters.getFirst().declarator().orElseThrow().modifiers().stream().map(Object::getClass).toList());
                assertEquals(CvQualifiers.CONST, assertInstanceOf(PointerSpecifier.class,
                    parameters.getLast().declarator().orElseThrow().modifiers().getLast()).qualifiers());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                assertTrue(targets(graph, p, Relation.HAS_TYPE).isEmpty());
                final var returningReference = CppParameterAdjustmentTest.type(graph, parameters.getFirst());
                assertEquals(ComputedType.Kind.POINTER, returningReference.kind());
                final var refSignature = graph.functionSignature(CppParameterAdjustmentTest.element(graph, returningReference)).orElseThrow();
                assertEquals(ComputedType.Kind.REFERENCE, refSignature.result().kind());
                assertEquals(ComputedType.Kind.INT, CppParameterAdjustmentTest.element(graph, refSignature.result()).kind());
                final var actual = assertInstanceOf(ComputedType.class,
                    targets(graph, parameters.getLast(), Relation.HAS_TYPE).getFirst());
                assertEquals(ComputedType.Kind.POINTER, actual.kind());
                assertEquals(CvQualifiers.CONST, actual.qualifiers());
                final var functionType = assertInstanceOf(ComputedType.class, targets(graph, actual, Relation.TYPE_ELEMENT).getFirst());
                assertEquals(ComputedType.Kind.FUNCTION, functionType.kind());
                assertEquals(ComputedType.Kind.INT, graph.functionSignature(functionType).orElseThrow().result().kind());
            }
        }
    }

    @Test
    void missingDelimitersAndInvalidClausesRecoverFollowingCompleteDeclarations() throws Exception {
        for (final String prefix : List.of("int (*bad)(int; ", "int (*bad)(int\n", "int (*bad)(...,int); ",
            "int (*bad)(void x); ", "int (*bad[2)(int); ")) {
            final String source = prefix + "int tail;";
            try (var parser = new Parser(Language.CPP03)) {
                final var raw = parser.parse(new StringSource("bad.cpp", source));
                for (final var graph : List.of(raw, DirectiveLifecycleChecks.roundTrip(raw))) {
                    final var nodes = ((TranslationUnit) graph.root()).declarations();
                    assertEquals("tail", assertInstanceOf(Declaration.class, nodes.getLast(), source).declarators().getFirst().name(), source);
                    assertEquals(1, DiagnosticCollector.collect(graph).size(), source);
                    assertTrue(graph.treeNodes().stream().noneMatch(FunctionSuffix.class::isInstance), source);
                }
            }
        }
    }

    @Test
    void mixedSuffixRoleIsImmutableAndReplacementDoesNotReorderOrDuplicateChildren() throws Exception {
        final String source = "int invalid[2](int); int old[3];";
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var raw = parser.parse(new StringSource("replace.cpp", source));
            final var root = (TranslationUnit) raw.root();
            final var old = item(root.declarations().getLast());
            final var mixed = item(root.declarations().getFirst());
            final var array = mixed.arrays().getFirst();
            final var function = assertInstanceOf(FunctionSuffix.class, mixed.suffixes().getLast());
            final var replacement = new FunctionSuffix(null, List.of(), new VoidParameterClause(null), null);
            final var changed = assertInstanceOf(TranslationUnit.class,
                NodeReplacer.replace(root, Map.of(function, replacement)).orElseThrow());
            final var result = item(changed.declarations().getFirst());
            assertEquals(List.of(array, replacement), result.suffixes());
            final var changedArray = assertInstanceOf(TranslationUnit.class,
                NodeReplacer.replace(root, Map.of(array, replacement)).orElseThrow());
            assertEquals(List.of(replacement, function), item(changedArray.declarations().getFirst()).suffixes());
            assertEquals(List.of(array), result.arrays());
            assertTrue(NodeReplacer.replace(root, Map.of(function, mixed)).isEmpty());
            assertThrows(UnsupportedOperationException.class, () -> result.suffixes().clear());
            assertThrows(UnsupportedOperationException.class, () -> result.arrays().clear());
            final var clone = Graph.builder().setRoot(TreeCloner.clone(root)).create();
            assertEquals(GraphSerializer.serialize(raw), GraphSerializer.serialize(clone));
            final var legacy = Graph.builder().setRoot(old).create();
            CppDeclarationTest.roundTrip(legacy);
            final var builder = (Declarator.DeclaratorBuilder) Declarator.TYPE.builder();
            builder.setName("bad");
            assertTrue(builder.setChildren(Identifiers.ARRAY_SPECIFIER, List.of(array)));
            assertFalse(builder.setChildren(Identifiers.DECLARATOR_SUFFIX, List.of(function)));
        }
    }

    private static List<ParserConfiguration> configurations() {
        return List.of(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build(),
            ParserConfiguration.builder(Language.CPP03).build());
    }

    private static Declarator item(final Node node) {
        return assertInstanceOf(Declaration.class, node).declarators().getFirst();
    }

    private static void assertLayers(final Declarator declarator, final Class<?>... expected) {
        assertEquals(List.of(expected), declarator.modifiers().stream().map(Object::getClass).toList(), declarator.name());
    }

    private static List<Node> targets(final Graph graph, final Node source, final Relation relation) {
        return DirectiveLifecycleChecks.targets(graph, source, relation);
    }

    private static String text(final String source, final Node node) {
        return CppMacroArgumentCountStatementTest.text(source, node);
    }
}
