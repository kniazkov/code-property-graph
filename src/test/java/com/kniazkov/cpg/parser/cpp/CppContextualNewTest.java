/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.analysis.DiagnosticCodes;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.parser.SourceProvider;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.ErrorExpression;
import com.kniazkov.cpg.tree.ErrorStatement;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.Grouping;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.Subscript;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import com.kniazkov.cpg.tree.cpp.AmbiguousNew;
import com.kniazkov.cpg.tree.cpp.NewExpression;
import com.kniazkov.cpg.tree.cpp.NewInitializer;
import com.kniazkov.cpg.tree.cpp.OpaquePlacementNew;
import com.kniazkov.cpg.tree.cpp.PlacementGroup;
import com.kniazkov.cpg.tree.cpp.PlacementNewCandidate;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CppContextualNewTest {
    @Test
    void typeOnlyAndLongerPlacementKeepActualPrefixAndPreciseDiagnostic() throws Exception {
        final String source = """
            typedef int T; typedef int U; int x; void *p;
            int typed(){new(T)(int*); new(T)(x)(1)+2; new(T)(U); return 3;}
            int value(){new(p)(int*); new(p)(T)(1); return 4;}
            """;
        for (final var configuration : List.of(ParserConfiguration.builder(Language.CPP03).build(),
            ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.REFERS_TO, AnalysisResult.HAS_TYPE,
                AnalysisResult.CONSTANTS).build())) {
            try (var parser = new Parser(configuration)) {
                final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(source));
                final var unit = (TranslationUnit) graph.root();
                final var alias = ((Declaration) unit.declarations().getFirst()).declarators().getFirst();
                final var x = ((Declaration) unit.declarations().get(2)).declarators().getFirst();
                final var body = unit.functions().getFirst().body().statements();
                final var invalid = assertInstanceOf(ErrorExpression.class, expression(body.getFirst()));
                assertError(source, graph, invalid, DiagnosticCodes.INVALID_NEW_INITIALIZER, "int", "new(T)(int*)");
                assertEquals(List.of("(", "int", "*", ")"), invalid.parameters());
                final var prefix = assertInstanceOf(NewExpression.class, invalid.children("recoveredArgument").getFirst());
                assertEquals("new(T)", text(source, prefix));
                assertTrue(prefix.initializer().isEmpty());
                assertType(graph, prefix, alias);

                final var addition = assertInstanceOf(Addition.class, expression(body.get(1)));
                assertEquals("new(T)(x)(1)+2", text(source, addition));
                final var postfix = assertInstanceOf(ErrorExpression.class, addition.left());
                assertError(source, graph, postfix, DiagnosticCodes.NEW_TYPE_POSTFIX, "(", "new(T)(x)(1)");
                assertEquals(List.of("(", "1", ")"), postfix.parameters());
                final var suffix = postfix.recoveryRange().orElseThrow();
                assertEquals("(1)", source.substring(suffix.begin().offset(), suffix.end().offset()));
                final var initialized = assertInstanceOf(NewExpression.class, postfix.children("recoveredArgument").getFirst());
                assertEquals("new(T)(x)", text(source, initialized));
                assertEquals(List.of(x), DirectiveLifecycleChecks.targets(graph,
                    initialized.initializer().orElseThrow().arguments().getFirst(), Relation.REFERS_TO));
                assertType(graph, initialized, alias);
                assertEquals(2, assertInstanceOf(IntegerLiteral.class, addition.right()).value());

                final var semanticResidual = assertInstanceOf(NewExpression.class, expression(body.get(2)));
                assertType(graph, semanticResidual, alias);
                final var use = semanticResidual.initializer().orElseThrow().arguments().getFirst();
                assertInstanceOf(Variable.class, use);
                assertTrue(DirectiveLifecycleChecks.targets(graph, use, Relation.REFERS_TO).isEmpty());
                assertTrue(DirectiveLifecycleChecks.targets(graph, use, Relation.HAS_TYPE).isEmpty());
                assertEquals(3, ((IntegerLiteral) ((Return) body.getLast()).expression().orElseThrow()).value());

                final var valueBody = unit.functions().get(1).body().statements();
                final var typeOnlyPlacement = assertInstanceOf(ErrorExpression.class, expression(valueBody.getFirst()));
                assertError(source, graph, typeOnlyPlacement, DiagnosticCodes.UNSUPPORTED_PLACEMENT_NEW, "p", "new(p)(int*)");
                final var opaque = opaque(typeOnlyPlacement);
                assertEquals("(p)", text(source, opaque.placementGroup()));
                assertEquals("(int*)", text(source, opaque.targetGroup()));
                assertTrue(opaque.initializerGroup().isEmpty());
                final var withThird = assertInstanceOf(ErrorExpression.class, expression(valueBody.get(1)));
                assertError(source, graph, withThird, DiagnosticCodes.UNSUPPORTED_PLACEMENT_NEW, "p", "new(p)(T)(1)");
                assertEquals(List.of("new", "(", "p", ")", "(", "T", ")", "(", "1", ")"), withThird.parameters());
                assertEquals("(1)", text(source, opaque(withThird).initializerGroup().orElseThrow()));
                assertNoSemantics(graph, opaque(withThird));
                assertEquals(4, ((IntegerLiteral) ((Return) valueBody.getLast()).expression().orElseThrow()).value());
                assertEquals(4, DiagnosticCollector.collect(graph).size());
            }
        }
    }

    @Test
    void unknownKeepsActualIndependentCandidateRangesAndNoSemanticFacts() throws Exception {
        final String source = "int f(){new(U)(V); new(U)(int*); new(U)(V)(1)+2; return 3;}";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(source));
            final var body = ((TranslationUnit) graph.root()).functions().getFirst().body().statements();
            final var ordinary = assertInstanceOf(AmbiguousNew.class, expression(body.getFirst()));
            final var only = assertInstanceOf(AmbiguousNew.class, expression(body.get(1)));
            final var addition = assertInstanceOf(Addition.class, expression(body.get(2)));
            final var longer = assertInstanceOf(AmbiguousNew.class, addition.left());
            assertEquals("new(U)(V)", text(source, ordinary));
            assertEquals("new(U)(int*)", text(source, only));
            assertEquals("new(U)(V)(1)+2", text(source, addition));
            assertEquals("new(U)(V)(1)", text(source, longer));
            assertEquals("new(U)(V)", text(source, longer.typePrefix()));
            assertEquals("new(U)", text(source, only.typePrefix()));
            assertEquals(DiagnosticCodes.INVALID_NEW_INITIALIZER, ((ErrorExpression) only.typeAlternative()).code());
            assertEquals(DiagnosticCodes.NEW_TYPE_POSTFIX, ((ErrorExpression) longer.typeAlternative()).code());
            for (final var choice : List.of(ordinary, only, longer)) {
                final var actual = choice.placementAlternative();
                final var type = choice.typePrefix();
                assertEquals("(U)", text(source, actual.placement()));
                assertNotSame(type.target().typeIdentifier().orElseThrow(),
                    ((Grouping) actual.placement()).expression());
                assertSame(choice, graph.parent(actual).orElseThrow());
                assertSame(choice, graph.parent(choice.typeAlternative()).orElseThrow());
                assertNoSemantics(graph, choice);
                assertEquals("(U)", text(source, opaque(actual.opaqueError()).placementGroup()));
            }
            assertEquals("int*", text(source, only.placementAlternative().target()));
            assertTrue(ordinary.placementAlternative().initializer().isEmpty());
            assertEquals("(1)", text(source, longer.placementAlternative().initializer().orElseThrow()));
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            assertEquals(2, assertInstanceOf(IntegerLiteral.class, addition.right()).value());
            assertEquals(3, ((IntegerLiteral) ((Return) body.getLast()).expression().orElseThrow()).value());

            final var builder = AmbiguousNew.TYPE.builder();
            builder.setFragment(ordinary.fragment().orElseThrow());
            assertFalse(builder.setChildren(Identifiers.TYPE_ALTERNATIVE, List.of(ordinary.placementAlternative())));
            assertTrue(builder.setChildren(Identifiers.TYPE_ALTERNATIVE, List.of(ordinary.typeAlternative())));
            assertFalse(builder.valid());
            assertTrue(builder.setChildren(Identifiers.PLACEMENT_ALTERNATIVE, List.of(ordinary.placementAlternative())));
            assertTrue(builder.valid());
            final var omitted = new NewExpression(ordinary.fragment().orElseThrow(), ordinary.typePrefix().target(), null);
            assertFalse(builder.setChildren(Identifiers.TYPE_ALTERNATIVE, List.of(omitted)));
            final var placementBuilder = PlacementNewCandidate.TYPE.builder();
            assertFalse(placementBuilder.setChildren(Identifiers.CPP_TYPE_ID, List.of(ordinary.typePrefix())));
            assertTrue(placementBuilder.setChildren(Identifiers.PLACEMENT_OPERAND,
                List.of(ordinary.placementAlternative().placement())));
            assertTrue(placementBuilder.setChildren(Identifiers.CPP_TYPE_ID, List.of(ordinary.placementAlternative().target())));
            assertTrue(placementBuilder.setChildren(Identifiers.OPAQUE_ERROR, List.of(ordinary.placementAlternative().opaqueError())));
            assertTrue(placementBuilder.valid());
            assertTrue(placementBuilder.setChildren(Identifiers.INITIALIZER,
                List.of(longer.placementAlternative().initializer().orElseThrow())));
            assertFalse(placementBuilder.valid());
            final var copied = assertInstanceOf(AmbiguousNew.class, com.kniazkov.cpg.algorithms.TreeCloner.clone(ordinary));
            assertNotSame(ordinary.typePrefix(), copied.typePrefix());
            assertNotSame(ordinary.placementAlternative().target(), copied.placementAlternative().target());
            final var groupBuilder = OpaquePlacementNew.TYPE.builder();
            final var groups = opaque(longer.placementAlternative().opaqueError()).children(Identifiers.PLACEMENT_GROUP);
            assertFalse(groupBuilder.setChildren(Identifiers.PLACEMENT_GROUP, List.of(groups.getFirst())));
            assertFalse(groupBuilder.setChildren(Identifiers.PLACEMENT_GROUP, List.of(groups.getFirst(), ordinary.typePrefix())));
            assertTrue(groupBuilder.setChildren(Identifiers.PLACEMENT_GROUP, groups));
            assertTrue(groupBuilder.valid());
            final var rangeless = new PlacementGroup(null);
            assertTrue(groupBuilder.setChildren(Identifiers.PLACEMENT_GROUP, List.of(groups.getFirst(), groups.get(1), rangeless)));
            assertTrue(((OpaquePlacementNew) groupBuilder.create()).initializerGroup().isPresent());
            assertTrue(((OpaquePlacementNew) groupBuilder.create()).initializerGroup().orElseThrow().fragment().isEmpty());
        }
    }

    @Test
    void valuePlacementRetainsGroupMetadataAcrossMacroAndInclude() throws Exception {
        final var configuration = ParserConfiguration.builder(Language.CPP03)
            .sourceProvider(SourceProvider.inMemory(Map.of("target.h", "(T)\n", "index.h", "1\n"))).build();
        final String source = "typedef int T; void *p[2];\n#define P p\n"
            + "void f(){new(P[\n#include \"index.h\"\n])\n#include \"target.h\"\n(1); return;}\n"
            + "void g(){new(U[\n#include \"index.h\"\n])\n#include \"target.h\"\n(1); return;}\n";
        try (var parser = new Parser(configuration)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("main.cpp", source)));
            final var unit = (TranslationUnit) graph.root();
            final var error = assertInstanceOf(ErrorExpression.class, expression(unit.functions().getFirst().body().statements().getFirst()));
            assertEquals(DiagnosticCodes.UNSUPPORTED_PLACEMENT_NEW, error.code());
            assertTrue(error.fragment().isEmpty());
            assertEquals(List.of("new", "(", "p", "[", "1", "]", ")", "(", "T", ")", "(", "1", ")"), error.parameters());
            final var diagnostic = error.diagnosticFragment().orElseThrow();
            assertEquals("P", source.substring(diagnostic.begin().offset(), diagnostic.end().offset()));
            final var location = error.children(Identifiers.ERROR_LOCATION).getFirst();
            assertEquals(1, DirectiveLifecycleChecks.targets(graph, location, Relation.HAS_MACRO_EXPANSION).size());
            final var metadata = opaque(error);
            assertTrue(metadata.placementGroup().fragment().isEmpty());
            final var target = metadata.targetGroup().fragment().orElseThrow();
            assertEquals("target.h", target.source().name());
            assertEquals(0, target.begin().offset());
            assertEquals(3, target.end().offset());
            assertEquals(1, DirectiveLifecycleChecks.targets(graph, metadata.targetGroup(), Relation.FROM_INCLUDE).size());
            assertEquals("(1)", text(source, metadata.initializerGroup().orElseThrow()));
            assertNoSemantics(graph, metadata);

            final var unknown = assertInstanceOf(AmbiguousNew.class, expression(unit.functions().get(1).body().statements().getFirst()));
            assertTrue(unknown.fragment().isEmpty());
            assertInstanceOf(Subscript.class, unknown.placementAlternative().placement().expression());
            final var second = unknown.placementAlternative().target().typeIdentifier().orElseThrow();
            assertEquals("target.h", second.fragment().orElseThrow().source().name());
            assertEquals(1, DirectiveLifecycleChecks.targets(graph, second, Relation.FROM_INCLUDE).size());
            assertEquals("(1)", text(source, unknown.placementAlternative().initializer().orElseThrow()));
            assertTrue(opaque(unknown.placementAlternative().opaqueError()).placementGroup().fragment().isEmpty());
            assertNoSemantics(graph, unknown);
            assertEquals(1, DiagnosticCollector.collect(graph).size());
        }
    }

    @Test
    void malformedThirdKeepsBoundedRecoveryAndNextSyntax() throws Exception {
        final String source = """
            typedef int T; int x; void *p;
            int typed(){new(T)(x)(1,); return 2;}
            int value(){new(p)(T)(1,); return 3;}
            int unknown(){new(U)(V)(1,); return 4;}
            int unclosed(){new(p)(T)(1; return 5;}
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(source));
            final var functions = ((TranslationUnit) graph.root()).functions();
            final var typed = assertInstanceOf(ErrorExpression.class, expression(functions.getFirst().body().statements().getFirst()));
            assertError(source, graph, typed, DiagnosticCodes.NEW_TYPE_POSTFIX, "(", "new(T)(x)(1,)");
            final var value = assertInstanceOf(ErrorExpression.class, expression(functions.get(1).body().statements().getFirst()));
            assertError(source, graph, value, DiagnosticCodes.INVALID_NEW_INITIALIZER, ")", "new(p)(T)(1,)");
            assertEquals("(1,)", text(source, opaque(value).initializerGroup().orElseThrow()));
            final var unknown = assertInstanceOf(AmbiguousNew.class, expression(functions.get(2).body().statements().getFirst()));
            final var candidate = unknown.placementAlternative().initializer().orElseThrow();
            assertInstanceOf(ErrorExpression.class, candidate.arguments().getFirst());
            assertNoSemantics(graph, unknown);
            assertInstanceOf(ErrorStatement.class, functions.getLast().body().statements().getFirst());
            for (int i = 0; i < functions.size(); i++) {
                assertEquals(i + 2, ((IntegerLiteral) ((Return) functions.get(i).body().statements().getLast()).expression().orElseThrow()).value());
            }
            assertEquals(3, DiagnosticCollector.collect(graph).size());
        }
    }

    @Test
    void discardedMacroArgumentsNeverCommitTrialOrdinalsOrPlacementSemantics() throws Exception {
        final String source = "#define F(a) 1\ntypedef int T; int f(){return F(new(T)(x),2);}";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(source));
            final var errors = graph.treeNodes().stream().filter(ErrorExpression.class::isInstance)
                .map(ErrorExpression.class::cast).toList();
            final var discarded = errors.stream().filter(e -> e.code().equals(DiagnosticCodes.UNSUPPORTED_NEW_AMBIGUITY))
                .findFirst().orElseThrow();
            assertEquals(List.of("new", "(", "T", ")", "(", "x", ")"), discarded.parameters());
            assertTrue(discarded.children("recoveredArgument").isEmpty());
            assertTrue(discarded.property(Properties.TOKEN_ORDINAL).isEmpty());
            assertTrue(graph.treeNodes().stream().noneMatch(AmbiguousNew.class::isInstance));
            assertTrue(graph.treeNodes().stream().noneMatch(PlacementNewCandidate.class::isInstance));
            assertTrue(graph.treeNodes().stream().noneMatch(OpaquePlacementNew.class::isInstance));
            assertTrue(DiagnosticCollector.collect(graph).stream().anyMatch(d -> d.code().equals("preprocessing.macroArgumentCount")));
        }
    }

    private static Node expression(final Node node) {
        return ((ExpressionStatement) node).expression().orElseThrow();
    }

    private static String text(final String source, final Node node) {
        return CppMacroArgumentCountStatementTest.text(source, node);
    }

    private static OpaquePlacementNew opaque(final ErrorExpression error) {
        return assertInstanceOf(OpaquePlacementNew.class, error.children("recoveredArgument").getFirst());
    }

    private static void assertType(final Graph graph, final NewExpression owner, final Node alias) {
        assertEquals(List.of(alias), DirectiveLifecycleChecks.targets(graph,
            owner.target().typeIdentifier().orElseThrow(), Relation.REFERS_TO));
        assertTrue(CppCvQualifierTest.type(graph, owner.target()).kind() == ComputedType.Kind.INT);
        assertTrue(DirectiveLifecycleChecks.targets(graph, owner, Relation.HAS_TYPE).isEmpty());
    }

    private static void assertError(final String source, final Graph graph, final ErrorExpression error,
                                    final String code, final String first, final String complete) {
        assertEquals(code, error.code());
        assertEquals(complete, text(source, error));
        final var location = error.diagnosticFragment().orElseThrow();
        assertEquals(first, source.substring(location.begin().offset(), location.end().offset()));
        assertTrue(DirectiveLifecycleChecks.targets(graph, error, Relation.HAS_TYPE).isEmpty());
        assertTrue(graph.property(error, Properties.UNSIGNED_CONSTANT_VALUE).isEmpty());
        assertTrue(graph.edges(error).stream().noneMatch(e -> e.relation().isDataFlow()
            || e.relation().name().startsWith("CFG_") || e.relation() == Relation.CALLS));
    }

    private static void assertNoSemantics(final Graph graph, final Node root) {
        final var pending = new ArrayDeque<Node>();
        pending.push(root);
        while (!pending.isEmpty()) {
            final var node = pending.pop();
            assertTrue(graph.edges(node).stream().noneMatch(e -> e.relation() == Relation.REFERS_TO
                || e.relation() == Relation.HAS_TYPE || e.relation() == Relation.CALLS || e.relation() == Relation.HAS_DIAGNOSTIC
                || e.relation().isDataFlow() || e.relation().name().startsWith("CFG_")));
            assertTrue(graph.property(node, Properties.CONSTANT_VALUE).isEmpty());
            assertTrue(graph.property(node, Properties.UNSIGNED_CONSTANT_VALUE).isEmpty());
            for (final var role : node.type().children()) pending.addAll(node.children(role.tag()));
        }
    }
}
