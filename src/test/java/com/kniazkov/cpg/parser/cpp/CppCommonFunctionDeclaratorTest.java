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
import com.kniazkov.cpg.tree.*;
import com.kniazkov.cpg.tree.cpp.AmbiguousStatement;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

final class CppCommonFunctionDeclaratorTest {
    @Test
    void actualNameAdjacentModifierDistinguishesCallableObjectAndAlias() throws Exception {
        final String source = "typedef int T; int *g(int); int (*good())[3]; int (*fp)(int); "
            + "typedef int F(int); T f(int); int run(){int local(int);g(1);good();fp(1);local(2);return f(1);}";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var unit = (TranslationUnit) graph.root();
                final var functions = unit.functions();
                assertEquals(List.of("g", "good", "f", "run"), functions.stream().map(Function::name).toList());
                final var g = functions.get(0);
                final var good = functions.get(1);
                final var f = functions.get(2);
                final var run = functions.get(3);
                final var local = assertInstanceOf(Function.class, run.body().statements().getFirst());
                final var fp = assertInstanceOf(Declaration.class, unit.declarations().get(3)).declarators().getFirst();
                final var alias = assertInstanceOf(Declaration.class, unit.declarations().get(4)).declarators().getFirst();
                final var typeAlias = assertInstanceOf(Declaration.class, unit.declarations().getFirst()).declarators().getFirst();
                assertEquals("fp", fp.name());
                assertEquals("F", alias.name());
                assertEquals("TYPE_ALIAS", graph.property(alias, Properties.DECLARATION_KIND).orElseThrow());
                assertEquals("DEFINITION", graph.property(fp, Properties.DECLARATION_KIND).orElseThrow());
                assertEquals(List.of(PointerSpecifier.class, FunctionSuffix.class),
                    g.declarator().orElseThrow().modifiers().stream().map(Object::getClass).toList());
                assertEquals(List.of(ArraySpecifier.class, PointerSpecifier.class, FunctionSuffix.class),
                    good.declarator().orElseThrow().modifiers().stream().map(Object::getClass).toList());
                assertEquals("int *", g.returnTypeName());
                assertNull(good.returnTypeName());
                assertNull(good.normalizedReturnType());
                assertEquals("int", good.baseSpelling().orElseThrow());
                final var goodResult = CppParameterAdjustmentTest.type(graph, good);
                assertEquals(ComputedType.Kind.POINTER, goodResult.kind());
                assertEquals(ComputedType.Kind.ARRAY, CppParameterAdjustmentTest.element(graph, goodResult).kind());
                assertSame(goodResult, graph.functionSignature(graph.functionType(good).orElseThrow()).orElseThrow().result());
                final var pointer = CppParameterAdjustmentTest.type(graph, fp);
                assertEquals(ComputedType.Kind.POINTER, pointer.kind());
                assertSame(graph.functionType(f).orElseThrow(), CppParameterAdjustmentTest.element(graph, pointer));
                assertSame(graph.functionType(f).orElseThrow(), CppParameterAdjustmentTest.type(graph, alias));
                assertEquals("T", f.returnTypeName());
                assertEquals(List.of(typeAlias), targets(graph, f.typeIdentifier().orElseThrow(), Relation.REFERS_TO));
                assertEquals(1, targets(graph, f, Relation.HAS_TYPE).size());
                assertEquals("(*good())[3]", text(source, good.declarator().orElseThrow()));
                assertEquals("local(int)", text(source, local.declarator().orElseThrow()));
                assertEquals("int local(int);", text(source, local));
                assertEquals(List.of(local), targets(graph, graph.scope(run.body()).orElseThrow(), Relation.DECLARES));
                for (final Function function : List.of(g, good, f, run, local)) {
                    final var shape = function.declarator().orElseThrow();
                    assertSame(function, graph.parent(shape).orElseThrow());
                    assertTrue(shape.property(Properties.NAME).isEmpty());
                    assertTrue(function.children(Identifiers.FUNCTION_SUFFIX).isEmpty());
                    assertTrue(function.children(Identifiers.PARAMETER).isEmpty());
                    assertSame(shape.modifiers().getLast(), function.suffix().orElseThrow());
                    assertEquals(1, graph.incoming(function, Relation.DECLARES).size());
                    function.parameters().forEach(parameter ->
                        assertSame(function.suffix().orElseThrow(), graph.parent(parameter).orElseThrow()));
                }
                for (final var namedCall : graph.treeNodes().stream().filter(NamedCall.class::isInstance)
                    .map(NamedCall.class::cast).toList()) {
                    final Function expected = switch (namedCall.name()) {
                        case "g" -> g;
                        case "good" -> good;
                        case "local" -> local;
                        case "f" -> f;
                        default -> null;
                    };
                    assertEquals(expected == null ? List.of() : List.of(expected),
                        targets(graph, namedCall, Relation.CALLS), namedCall.name());
                }
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void actualParameterScopeAndReturnedPrototypeRemainIndependentInDefinitionAndMethod() throws Exception {
        final String source = "int other; int (*maker(int n))(int other){n;other;return 0;} "
            + "class C{public:int (*m(int p) const)(int q){p;return 0;}};";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw, DirectiveLifecycleChecks.roundTrip(raw))) {
                final var unit = (TranslationUnit) graph.root();
                final var other = assertInstanceOf(Declaration.class, unit.declarations().getFirst()).declarators().getFirst();
                final var maker = unit.functions().getFirst();
                final var method = assertInstanceOf(Function.class, unit.classes().getFirst().members().getLast());
                assertTrue(method.isMethodConst());
                assertEquals("(int p)", text(source, method.suffix().orElseThrow()));
                assertEquals("(*m(int p) const)(int q)", text(source, method.declarator().orElseThrow()));
                for (final var function : List.of(maker, method)) {
                    final var shape = function.declarator().orElseThrow();
                    final var returned = assertInstanceOf(FunctionSuffix.class, shape.modifiers().getFirst());
                    final var actual = function.suffix().orElseThrow();
                    assertNotSame(returned, actual);
                    final var ownParameter = function.parameters().getFirst();
                    final var foreignParameter = returned.parameters().getFirst();
                    final var ownScope = graph.scope(function).orElseThrow();
                    final var foreignScope = graph.scope(returned).orElseThrow();
                    assertNotSame(ownScope, foreignScope);
                    assertEquals(List.of(ownParameter), targets(graph, ownScope, Relation.DECLARES));
                    assertEquals(List.of(foreignParameter), targets(graph, foreignScope, Relation.DECLARES));
                    assertEquals("DEFINITION", graph.property(ownParameter, Properties.DECLARATION_KIND).orElseThrow());
                    assertEquals("DECLARATION_ONLY", graph.property(foreignParameter, Properties.DECLARATION_KIND).orElseThrow());
                    final var read = assertInstanceOf(ExpressionStatement.class, function.body().statements().getFirst()).expression().orElseThrow();
                    assertEquals(List.of(ownParameter), targets(graph, read, Relation.REFERS_TO));
                    assertEquals(Set.of(ownParameter), graph.incoming(read, Relation.DFG_READ));
                    final var result = CppParameterAdjustmentTest.type(graph, function);
                    assertEquals(ComputedType.Kind.POINTER, result.kind());
                    final var inner = graph.functionSignature(CppParameterAdjustmentTest.element(graph, result)).orElseThrow();
                    assertEquals(List.of(CppParameterAdjustmentTest.type(graph, foreignParameter)), inner.parameters());
                    assertEquals(ComputedType.Kind.INT, inner.result().kind());
                    if (function.isMethodConst()) {
                        assertTrue(graph.functionType(function).isEmpty()); // Method qualification is still deferred.
                    } else {
                        assertSame(result, graph.functionSignature(graph.functionType(function).orElseThrow()).orElseThrow().result());
                    }
                }
                final var externalRead = assertInstanceOf(ExpressionStatement.class, maker.body().statements().get(1)).expression().orElseThrow();
                assertEquals(List.of(other), targets(graph, externalRead, Relation.REFERS_TO));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void recursiveBlockDefinitionRecoversAndKeepsFollowingLocalPrototypeAndDeclaration() {
        final String source = "int outer(){int (*bad(int n))(int){return 0;} int local(int);int tail;return local(1);} int after(){return 2;}";
        try (var parser = new Parser(Language.CPP03)) {
            final Graph graph = parser.parse(source);
            final var unit = (TranslationUnit) graph.root();
            assertEquals(List.of("outer", "after"), unit.functions().stream().map(Function::name).toList());
            final var body = unit.functions().getFirst().body().statements();
            assertEquals("int (*bad(int n))(int){return 0;}", text(source, assertInstanceOf(ErrorStatement.class, body.getFirst())));
            final var local = assertInstanceOf(Function.class, body.get(1));
            assertEquals("local", local.name());
            assertEquals("tail", assertInstanceOf(Declaration.class, body.get(2)).declarators().getFirst().name());
            assertEquals(List.of(local), targets(graph, assertInstanceOf(Return.class, body.getLast()).expression().orElseThrow(), Relation.CALLS));
            final var diagnostics = DiagnosticCollector.collect(graph);
            assertEquals(1, diagnostics.size());
            assertEquals("syntax.blockFunctionDefinition", diagnostics.getFirst().code());
            assertEquals("{", text(source, diagnostics.getFirst()));
            assertThrows(CppParser.SyntaxException.class, () -> CppParser.parse(CppLexer.lex(new StringSource(source))));
        }
    }

    @Test
    void contextualAlternativesDoNotBindAnUnprovedLocalFunctionOrLeakParameter() throws Exception {
        final String source = "typedef int T; typedef int X; int f(int); "
            + "int type(){T *f(X);return f(1);} "
            + "int value(){int T;int X;T *f(X);return f(1);} "
            + "int unknown(){Unknown *f(X);return f(1);}";
        try (var syntax = CppDeclarationTest.syntaxParser(); var parser = new Parser(Language.CPP03)) {
            final Graph raw = syntax.parse(source);
            final var graph = parser.parse(source);
            final var clone = Graph.builder().setRoot(TreeCloner.clone(raw.root())).create();
            assertEquals(GraphSerializer.serialize(raw), GraphSerializer.serialize(clone));
            CppDeclarationTest.roundTrip(raw);
            for (final var checked : List.of(graph, DirectiveLifecycleChecks.roundTrip(graph))) {
                final var functions = ((TranslationUnit) checked.root()).functions();
                final var outer = functions.getFirst();
                final var type = functions.get(1).body().statements();
                final var value = functions.get(2).body().statements();
                final var unknown = functions.get(3).body().statements();
                final var local = assertInstanceOf(Function.class, type.getFirst());
                assertInstanceOf(ExpressionStatement.class, value.get(2));
                final var ambiguous = assertInstanceOf(AmbiguousStatement.class, unknown.getFirst());
                final var candidate = assertInstanceOf(Function.class, ambiguous.declarationAlternative());
                assertTrue(checked.incoming(candidate, Relation.DECLARES).isEmpty());
                assertEquals(List.of(local), targets(checked, assertInstanceOf(Return.class, type.getLast()).expression().orElseThrow(), Relation.CALLS));
                assertEquals(List.of(outer), targets(checked, assertInstanceOf(Return.class, value.getLast()).expression().orElseThrow(), Relation.CALLS));
                assertTrue(targets(checked, assertInstanceOf(Return.class, unknown.getLast()).expression().orElseThrow(), Relation.CALLS).isEmpty());
            }
        }
    }

    @Test
    void controlledPrototypeDoesNotEscapeAndOuterBodyCannotRedeclareParameter() throws Exception {
        final String source = "int outer(int p){if(1) int local(int);int p(int);return local(1);}";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            for (final var checked : List.of(graph, DirectiveLifecycleChecks.roundTrip(graph))) {
                final var outer = ((TranslationUnit) checked.root()).functions().getFirst();
                final var statements = outer.body().statements();
                final var local = assertInstanceOf(Function.class, assertInstanceOf(If.class, statements.getFirst()).thenBranch());
                final var implicit = checked.incoming(local, Relation.DECLARES).stream().findFirst().orElseThrow();
                assertNotSame(checked.scope(outer.body()).orElseThrow(), implicit);
                assertEquals(List.of(implicit), targets(checked, checked.scope(local).orElseThrow(), Relation.PARENT_SCOPE));
                assertTrue(targets(checked, assertInstanceOf(Return.class, statements.getLast()).expression().orElseThrow(), Relation.CALLS).isEmpty());
                assertEquals(List.of(com.kniazkov.cpg.analysis.DiagnosticCodes.PARAMETER_REDECLARATION),
                    DiagnosticCollector.collect(checked).stream().map(Diagnostic::code).toList());
            }
        }
    }

    @Test
    void oldSuffixJsonStillWorksAndRecursiveHeaderCannotHaveTwoParameterOwners() throws Exception {
        final var old = new Function(null, "f", "int",
            new FunctionSuffix(null, List.of(new Parameter(null, "int", "int", "x")), null, null), false,
            null, NameOrder.ABSENT, "int", null, null);
        for (final var graph : CppDeclarationTest.roundTrip(Graph.builder().setRoot(old).create())) {
            final var function = assertInstanceOf(Function.class, graph.root());
            assertTrue(function.declarator().isEmpty());
            assertSame(function, graph.parent(function.suffix().orElseThrow()).orElseThrow());
            assertEquals("x", function.parameters().getFirst().name().orElseThrow());
        }
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final Graph raw = parser.parse("static const int *g(int);");
            final var function = ((TranslationUnit) raw.root()).functions().getFirst();
            assertEquals(StorageClass.STATIC, function.storageClass().orElseThrow());
            assertEquals("static const int", function.declSpecifierSpelling().orElseThrow());
            assertEquals("const int", function.baseSpelling().orElseThrow());
            assertEquals("const int *", function.returnTypeName());
            final var builder = (Function.FunctionBuilder) Function.TYPE.builder();
            function.properties().forEach((key, value) -> copyProperty(builder, key, value));
            assertTrue(builder.setChildren(Identifiers.DECLARATOR, List.of(function.declarator().orElseThrow())));
            assertTrue(builder.valid());
            assertTrue(builder.setChildren(Identifiers.FUNCTION_SUFFIX, List.of(function.suffix().orElseThrow())));
            assertFalse(builder.valid());
        }
    }

    private static <T> void copyProperty(final Builder builder, final Property<T> key, final Object value) {
        assertTrue(builder.setProperty(key, key.valueType().cast(value)));
    }

    private static List<Node> targets(final Graph graph, final Node node, final Relation relation) {
        return DirectiveLifecycleChecks.targets(graph, node, relation);
    }

    private static String text(final String source, final Node node) {
        return CppFunctionSuffixTest.text(source, node);
    }
}
