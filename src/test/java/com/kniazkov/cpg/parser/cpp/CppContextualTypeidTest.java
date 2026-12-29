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
import com.kniazkov.cpg.parser.SourceProvider;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.CvQualifiers;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.ErrorExpression;
import com.kniazkov.cpg.tree.ErrorStatement;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.Grouping;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.MemberCall;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.Subscript;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import com.kniazkov.cpg.tree.cpp.AmbiguousTypeid;
import com.kniazkov.cpg.tree.cpp.Typeid;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CppContextualTypeidTest {
    @Test
    void exactFixturePreservesTypeIdsExpressionsShadowingAndOuterPostfix() throws Exception {
        final String source = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/lookup/contextual-typeid.cpp"));
        for (final var configuration : List.of(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build(),
            ParserConfiguration.builder(Language.CPP03).build(),
            ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.REFERS_TO, AnalysisResult.HAS_TYPE,
                AnalysisResult.CONSTANTS).build())) {
            try (var parser = new Parser(configuration)) {
                final Graph original = parser.parse(new StringSource("fixture.cpp", source));
                for (final Graph graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var unit = (TranslationUnit) graph.root();
                    final var alias = ((Declaration) unit.declarations().getFirst()).declarators().getFirst();
                    final var f = unit.functions().getLast();
                    final var body = f.body().statements();
                    final var first = expression(body.getFirst());
                    final var pointer = assertInstanceOf(Typeid.class, expression(body.get(1)));
                    final var qualified = assertInstanceOf(Typeid.class, expression(body.get(2)));
                    final var recursive = assertInstanceOf(Typeid.class, expression(body.get(3)));
                    final var x = expression(body.get(4));
                    final var grouped = assertInstanceOf(Typeid.class, expression(body.get(5)));
                    final var subscript = expression(body.get(6));
                    final var member = assertInstanceOf(MemberCall.class, expression(body.get(7)));
                    final var inner = ((Block) body.get(8)).statements();
                    final var local = ((Declaration) inner.getFirst()).declarators().getFirst();
                    final var shadow = expression(inner.getLast());
                    final var call = expression(body.get(9));
                    // With abstract function suffixes, g() now also has a
                    // genuine written type-id interpretation. Only category
                    // resolution can commit the existing expression call.
                    final var callOwner = call instanceof AmbiguousTypeid choice
                        ? choice.expressionAlternative() : assertInstanceOf(Typeid.class, call);
                    assertEquals("typeid(T)", text(source, first));
                    assertEquals("int*", text(source, pointer.typeId().orElseThrow()));
                    assertEquals("const T*", text(source, qualified.typeId().orElseThrow()));
                    assertEquals(CvQualifiers.CONST, qualified.typeId().orElseThrow().baseQualifiers());
                    assertEquals("int (*)[3]", text(source, recursive.typeId().orElseThrow()));
                    assertEquals("(x)", text(source, grouped.expression().orElseThrow()));
                    assertInstanceOf(Grouping.class, grouped.expression().orElseThrow());
                    assertEquals("typeid(T).name()", text(source, member));
                    assertEquals("name", member.name());
                    assertEquals("typeid(T)", text(source, member.receiver()));
                    assertEquals("typeid(T)", text(source, shadow));
                    assertEquals("g()", text(source, callOwner.expression().orElseThrow()));
                    for (final Node owner : List.of(first, pointer, qualified, recursive, x, grouped, subscript,
                        member.receiver(), shadow, callOwner)) assertNoResultOrFlow(graph, owner);
                    assertTrue(DirectiveLifecycleChecks.targets(graph, member, Relation.CALLS).isEmpty());
                    assertTrue(DirectiveLifecycleChecks.targets(graph, callOwner.expression().orElseThrow(), Relation.CALLS).isEmpty());
                    if (configuration.analysisMode() == ParserConfiguration.AnalysisMode.SYNTAX_ONLY) {
                        for (final Node ambiguous : List.of(first, x, subscript, member.receiver(), shadow, call)) {
                            final var choice = assertInstanceOf(AmbiguousTypeid.class, ambiguous);
                            assertEquals(choice.fragment(), choice.typeAlternative().fragment());
                            assertEquals(choice.fragment(), choice.expressionAlternative().fragment());
                            assertNoSemantics(graph, choice);
                        }
                    } else {
                        assertInstanceOf(Typeid.class, call);
                        assertTypeBinding(graph, (Typeid) first, alias);
                        assertTypeBinding(graph, (Typeid) member.receiver(), alias);
                        assertValueBinding(graph, (Typeid) x, f.parameters().getFirst());
                        assertValueBinding(graph, (Typeid) shadow, local);
                        final var sub = assertInstanceOf(Subscript.class, ((Typeid) subscript).expression().orElseThrow());
                        assertEquals(List.of(f.parameters().getLast()), DirectiveLifecycleChecks.targets(graph, sub.left(), Relation.REFERS_TO));
                        assertEquals(ComputedType.Kind.POINTER, CppCvQualifierTest.type(graph, pointer.typeId().orElseThrow()).kind());
                        final var constPointer = CppCvQualifierTest.type(graph, qualified.typeId().orElseThrow());
                        assertEquals(CvQualifiers.CONST, CppCvQualifierTest.element(graph, constPointer).qualifiers());
                        final var nested = CppCvQualifierTest.type(graph, recursive.typeId().orElseThrow());
                        assertEquals(ComputedType.Kind.ARRAY, CppCvQualifierTest.element(graph, nested).kind());
                    }
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
    }

    @Test
    void unknownAndProvedInvalidTypeNeverRetryAnExpression() throws Exception {
        final String source = "typedef int T; int g(){return 1;} int f(){typeid(T[0]); typeid(U*); typeid(U[g()]); typeid(U); return g();}";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(source));
            final var unit = (TranslationUnit) graph.root();
            final var body = unit.functions().getLast().body().statements();
            final var invalid = assertInstanceOf(Typeid.class, expression(body.getFirst()));
            final var alias = ((Declaration) unit.declarations().getFirst()).declarators().getFirst();
            assertTypeBinding(graph, invalid, alias);
            assertTrue(DirectiveLifecycleChecks.targets(graph, invalid.typeId().orElseThrow(), Relation.HAS_TYPE).isEmpty());
            final var reports = DiagnosticCollector.collect(graph);
            assertEquals(1, reports.size());
            assertEquals("type.invalidArrayBound", reports.getFirst().code());
            final var explicit = assertInstanceOf(Typeid.class, expression(body.get(1)));
            assertEquals("U*", text(source, explicit.typeId().orElseThrow()));
            assertTrue(DirectiveLifecycleChecks.targets(graph, explicit.typeId().orElseThrow(), Relation.HAS_TYPE).isEmpty());
            assertTrue(DirectiveLifecycleChecks.targets(graph, explicit.typeId().orElseThrow().typeIdentifier().orElseThrow(), Relation.REFERS_TO).isEmpty());
            final var unknownArray = assertInstanceOf(AmbiguousTypeid.class, expression(body.get(2)));
            final var unknown = assertInstanceOf(AmbiguousTypeid.class, expression(body.get(3)));
            assertEquals("U[g()]", text(source, unknownArray.typeAlternative().typeId().orElseThrow()));
            assertInstanceOf(Subscript.class, unknownArray.expressionAlternative().expression().orElseThrow());
            assertEquals("typeid(U)", text(source, unknown));
            assertNoSemantics(graph, unknownArray);
            assertNoSemantics(graph, unknown);
            final var later = ((Return) body.getLast()).expression().orElseThrow();
            assertEquals(List.of(unit.functions().getFirst()), DirectiveLifecycleChecks.targets(graph, later, Relation.CALLS));
            assertNoResultOrFlow(graph, invalid);
            assertNoResultOrFlow(graph, explicit);
        }
    }

    @Test
    void nestedAndControlledLookupsAndUnmodeledExpressionCallsStayHonest() throws Exception {
        final String source = """
            typedef int T;
            int g(){return 1;}
            class C { int n; };
            int f(int *p, C *object){
                T*x=p;
                if(T*y=p){typeid(T); typeid(y);}
                {int *T; typeid(T[1]);}
                typeid(typeid(T))+2;
                typeid(*object);
                typeid(g());
                return g();
            }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(source));
            final var unit = (TranslationUnit) graph.root();
            final var alias = ((Declaration) unit.declarations().getFirst()).declarators().getFirst();
            final var f = unit.functions().getLast();
            final var body = f.body().statements();
            final var branch = (com.kniazkov.cpg.tree.If) body.get(1);
            final var controlled = ((Block) branch.thenBranch()).statements();
            assertTypeBinding(graph, (Typeid) expression(controlled.getFirst()), alias);
            assertValueBinding(graph, (Typeid) expression(controlled.getLast()), branch.conditionDeclaration().orElseThrow().declarators().getFirst());
            final var inner = ((Block) body.get(2)).statements();
            final var local = ((Declaration) inner.getFirst()).declarators().getFirst();
            final var operand = assertInstanceOf(Subscript.class, ((Typeid) expression(inner.getLast())).expression().orElseThrow());
            assertEquals(List.of(local), DirectiveLifecycleChecks.targets(graph, operand.left(), Relation.REFERS_TO));
            final var added = assertInstanceOf(Addition.class, expression(body.get(3)));
            final var outer = assertInstanceOf(Typeid.class, added.left());
            final var nested = assertInstanceOf(Typeid.class, outer.expression().orElseThrow());
            assertTypeBinding(graph, nested, alias);
            assertEquals("typeid(typeid(T))+2", text(source, added));
            final var dereferenced = assertInstanceOf(Typeid.class, expression(body.get(4)));
            assertEquals("*object", text(source, dereferenced.expression().orElseThrow()));
            final var call = assertInstanceOf(Typeid.class, expression(body.get(5)));
            final var actualOperand = assertInstanceOf(NamedCall.class, call.expression().orElseThrow());
            assertEquals("g()", text(source, actualOperand));
            assertTrue(DirectiveLifecycleChecks.targets(graph, actualOperand, Relation.CALLS).isEmpty());
            assertTrue(graph.edges(actualOperand).stream().noneMatch(e -> e.relation().isDataFlow() || e.relation().name().startsWith("CFG_")));
            final var actual = ((Return) body.getLast()).expression().orElseThrow();
            assertEquals(List.of(unit.functions().getFirst()), DirectiveLifecycleChecks.targets(graph, actual, Relation.CALLS));
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            assertNoResultOrFlow(graph, nested);
            assertNoResultOrFlow(graph, outer);
            assertNoResultOrFlow(graph, call);
            assertNoResultOrFlow(graph, dereferenced);
        }
    }

    @Test
    void macroIncludedAndRangelessOperandsKeepRealOrigins() throws Exception {
        final var configuration = ParserConfiguration.builder(Language.CPP03)
            .sourceProvider(SourceProvider.inMemory(Map.of("types.h", "typedef int T;\n", "operand.h", "T\n", "unknown.h", "U\n"))).build();
        final String source = "#include \"types.h\"\n#define TY T\nvoid f(){typeid(TY); typeid(\n"
            + "#include \"operand.h\"\n).name(); typeid(\n#include \"unknown.h\"\n); return;}\n";
        try (var parser = new Parser(configuration)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("main.cpp", source)));
            final var unit = (TranslationUnit) graph.root();
            final var alias = ((Declaration) unit.declarations().getFirst()).declarators().getFirst();
            final var body = unit.functions().getFirst().body().statements();
            final var macro = assertInstanceOf(Typeid.class, expression(body.getFirst()));
            final var name = macro.typeId().orElseThrow().typeIdentifier().orElseThrow();
            assertEquals("TY", text(source, name));
            assertEquals(1, DirectiveLifecycleChecks.targets(graph, name, Relation.HAS_MACRO_EXPANSION).size());
            assertTypeBinding(graph, macro, alias);
            final var member = assertInstanceOf(MemberCall.class, expression(body.get(1)));
            final var crossed = assertInstanceOf(Typeid.class, member.receiver());
            assertTrue(crossed.fragment().isEmpty());
            final var typeName = crossed.typeId().orElseThrow().typeIdentifier().orElseThrow();
            assertEquals("operand.h", typeName.fragment().orElseThrow().source().name());
            assertEquals(1, DirectiveLifecycleChecks.targets(graph, typeName, Relation.FROM_INCLUDE).size());
            assertTypeBinding(graph, crossed, alias);
            assertEquals("name", member.name());
            assertTrue(DirectiveLifecycleChecks.targets(graph, member, Relation.CALLS).isEmpty());
            final var unknown = assertInstanceOf(AmbiguousTypeid.class, expression(body.get(2)));
            assertTrue(unknown.fragment().isEmpty());
            assertTrue(unknown.typeAlternative().fragment().isEmpty());
            assertTrue(unknown.expressionAlternative().fragment().isEmpty());
            final var raw = unknown.typeAlternative().typeId().orElseThrow().typeIdentifier().orElseThrow();
            assertEquals("unknown.h", raw.fragment().orElseThrow().source().name());
            assertEquals(1, DirectiveLifecycleChecks.targets(graph, raw, Relation.FROM_INCLUDE).size());
            assertNoSemantics(graph, unknown);
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        }
    }

    @Test
    void malformedFormsAndRawDiscardedArgumentsPreserveRecoveryBoundaries() throws Exception {
        final String source = "typedef int T; int f(){typeid(T x);return 2;} int g(){typeid(int x);return 3;} int h(){typeid();return 4;}";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(source));
            final var functions = ((TranslationUnit) graph.root()).functions();
            assertInstanceOf(ErrorStatement.class, functions.getFirst().body().statements().getFirst());
            assertInstanceOf(ErrorStatement.class, functions.get(1).body().statements().getFirst());
            final var empty = assertInstanceOf(Typeid.class, expression(functions.getLast().body().statements().getFirst()));
            assertInstanceOf(ErrorExpression.class, empty.expression().orElseThrow());
            for (int i = 0; i < functions.size(); i++) {
                assertEquals(i + 2, ((IntegerLiteral) ((Return) functions.get(i).body().statements().getLast()).expression().orElseThrow()).value());
            }
            final var reports = DiagnosticCollector.collect(graph);
            assertEquals(3, reports.size());
            assertEquals("x", text(source, reports.getFirst()));
            assertEquals("x", text(source, reports.get(1)));
            assertEquals("missingExpression", reports.getLast().code());
            final var raw = DirectiveLifecycleChecks.roundTrip(parser.parse(
                "#define F(a) 1\ntypedef int T; int f(){return F(typeid(T), typeid(T*));}"));
            final var retained = raw.treeNodes().stream().filter(Typeid.class::isInstance).map(Typeid.class::cast).toList();
            assertEquals(2, retained.size());
            assertTrue(raw.treeNodes().stream().noneMatch(AmbiguousTypeid.class::isInstance));
            final var expression = retained.stream().filter(t -> t.expression().isPresent()).findFirst().orElseThrow();
            final var name = assertInstanceOf(Variable.class, expression.expression().orElseThrow());
            assertTrue(name.property(Properties.TOKEN_ORDINAL).isEmpty());
            final var typed = retained.stream().filter(t -> t.typeId().isPresent()).findFirst().orElseThrow();
            assertTrue(typed.typeId().orElseThrow().typeIdentifier().orElseThrow().property(Properties.TOKEN_ORDINAL).isEmpty());
            assertTrue(DiagnosticCollector.collect(raw).stream().anyMatch(d -> d.code().equals("preprocessing.macroArgumentCount")));
        }
    }

    @Test
    void descriptorRejectsWrongShapesAndClonesIndependentAlternatives() throws Exception {
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build())) {
            final var graph = parser.parse("void f(){typeid(T);}");
            final var choice = (AmbiguousTypeid) expression(((TranslationUnit) graph.root()).functions().getFirst().body().statements().getFirst());
            final var builder = Typeid.TYPE.builder();
            builder.setFragment(choice.fragment().orElseThrow());
            assertFalse(builder.valid());
            assertTrue(builder.setChildren(Identifiers.CPP_TYPE_ID, List.of(choice.typeAlternative().typeId().orElseThrow())));
            assertTrue(builder.valid());
            assertFalse(builder.setChildren(Identifiers.OPERAND, List.of(choice.expressionAlternative().expression().orElseThrow())));
            final var alternative = AmbiguousTypeid.TYPE.builder();
            alternative.setFragment(choice.fragment().orElseThrow());
            assertFalse(alternative.setChildren(Identifiers.TYPE_ALTERNATIVE, List.of(choice.expressionAlternative())));
            assertTrue(alternative.setChildren(Identifiers.TYPE_ALTERNATIVE, List.of(choice.typeAlternative())));
            assertFalse(alternative.valid());
            assertFalse(alternative.setChildren(Identifiers.EXPRESSION_ALTERNATIVE, List.of(choice.typeAlternative())));
            assertTrue(alternative.setChildren(Identifiers.EXPRESSION_ALTERNATIVE, List.of(choice.expressionAlternative())));
            assertTrue(alternative.valid());
            assertNotSame(choice.typeAlternative().typeId().orElseThrow().typeIdentifier().orElseThrow(),
                choice.expressionAlternative().expression().orElseThrow());
            final var copy = assertInstanceOf(AmbiguousTypeid.class, com.kniazkov.cpg.algorithms.TreeCloner.clone(choice));
            assertNotSame(choice.typeAlternative(), copy.typeAlternative());
            assertNotSame(choice.expressionAlternative(), copy.expressionAlternative());
        }
    }

    private static Node expression(final Node statement) {
        return ((ExpressionStatement) statement).expression().orElseThrow();
    }

    private static String text(final String source, final Node node) {
        return CppMacroArgumentCountStatementTest.text(source, node);
    }

    private static void assertTypeBinding(final Graph graph, final Typeid owner, final Node declaration) {
        assertTrue(owner.expression().isEmpty());
        assertEquals(List.of(declaration), DirectiveLifecycleChecks.targets(graph,
            owner.typeId().orElseThrow().typeIdentifier().orElseThrow(), Relation.REFERS_TO));
    }

    private static void assertValueBinding(final Graph graph, final Typeid owner, final Node declaration) {
        assertTrue(owner.typeId().isEmpty());
        assertEquals(List.of(declaration), DirectiveLifecycleChecks.targets(graph,
            assertInstanceOf(Variable.class, owner.expression().orElseThrow()), Relation.REFERS_TO));
    }

    private static void assertNoResultOrFlow(final Graph graph, final Node owner) {
        assertTrue(DirectiveLifecycleChecks.targets(graph, owner, Relation.HAS_TYPE).isEmpty());
        assertTrue(graph.property(owner, Properties.CONSTANT_VALUE).isEmpty());
        assertTrue(graph.property(owner, Properties.UNSIGNED_CONSTANT_VALUE).isEmpty());
        for (final var relation : Relation.values()) {
            if (relation.isDataFlow() || relation.name().startsWith("CFG_") || relation == Relation.CALLS) {
                assertTrue(DirectiveLifecycleChecks.targets(graph, owner, relation).isEmpty());
                assertTrue(graph.incoming(owner, relation).isEmpty());
            }
        }
    }

    private static void assertNoSemantics(final Graph graph, final Node root) {
        final var pending = new ArrayDeque<Node>();
        pending.push(root);
        while (!pending.isEmpty()) {
            final var node = pending.pop();
            assertNoResultOrFlow(graph, node);
            assertTrue(DirectiveLifecycleChecks.targets(graph, node, Relation.REFERS_TO).isEmpty());
            assertTrue(DirectiveLifecycleChecks.targets(graph, node, Relation.HAS_DIAGNOSTIC).isEmpty());
            for (final var role : node.type().children()) pending.addAll(node.children(role.tag()));
        }
    }
}
