/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.analysis.AnalysisPipeline;
import com.kniazkov.cpg.analysis.CppAlternativeResolver;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.analysis.GraphTreeReplacer;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.AlternativeNode;
import com.kniazkov.cpg.tree.AmbiguousCondition;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.ErrorExpression;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.If;
import com.kniazkov.cpg.tree.Grouping;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Multiplication;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import com.kniazkov.cpg.tree.cpp.AmbiguousNew;
import com.kniazkov.cpg.tree.cpp.AmbiguousSizeof;
import com.kniazkov.cpg.tree.cpp.AmbiguousStatement;
import com.kniazkov.cpg.tree.cpp.AmbiguousTypeid;
import com.kniazkov.cpg.tree.cpp.NewExpression;
import com.kniazkov.cpg.tree.cpp.Sizeof;
import com.kniazkov.cpg.tree.cpp.Typeid;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(90)
class CppNestedAmbiguitySnapshotTest {
    private static final String HEAD = "typedef int T; int f(){";
    private static final String BLOCK = "{T *a;{int T,b;T*b;}T*c;}";
    private static final String TAIL = "return 0;}";
    private static final ParserConfiguration FULL = ParserConfiguration.builder(Language.CPP03).build();

    @Test
    void exactIssueFixtureUsesActualScopedEntitiesAndSurvivesJson() throws Exception {
        final String source = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/lookup/nested-ambiguity.cpp"));
        assertEquals("typedef int T; int f() { T *a; { int T, b; T * b; } T *c; return 0; }\n", source);
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("nested-ambiguity.cpp", source));
            for (final var graph : List.of(original, roundTrip(original))) {
                final var unit = (TranslationUnit) graph.root();
                final var alias = ((Declaration) unit.declarations().getFirst()).declarators().getFirst();
                final var body = unit.functions().getFirst().body().statements();
                assertEquals("T", text(source, alias));
                assertEquals(4, body.size());
                final var first = assertInstanceOf(Declaration.class, body.getFirst());
                final var block = assertInstanceOf(Block.class, body.get(1));
                final var last = assertInstanceOf(Declaration.class, body.get(2));
                assertEquals("T *a;", text(source, first));
                assertEquals("T *c;", text(source, last));
                assertEquals("*a", text(source, first.declarators().getFirst()));
                assertEquals("*c", text(source, last.declarators().getFirst()));
                final var product = verifyBlock(graph, List.of(first, block, last), alias, source);
                assertEquals("T * b", text(source, product));
                assertEquals(0, ((IntegerLiteral) ((Return) body.getLast()).expression().orElseThrow()).value());
                assertTrue(graph.treeNodes().stream().noneMatch(AlternativeNode.class::isInstance));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                assertParents(graph);
            }
        }
    }

    @Test
    void independentSectionsHaveExactLinearCandidateAndNodeGrowthAndFreshIndexes() throws Exception {
        try (var syntax = new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build());
             var workers = Executors.newSingleThreadExecutor()) {
            final int base = syntax.parse(HEAD + TAIL).treeNodes().size();
            // The stable overhead is one actual function clause plus its
            // recursive declarator owner. Per-section linear growth is unchanged.
            assertEquals(9, base);
            for (final int count : List.of(10, 100, 1000)) {
                final String source = HEAD + BLOCK.repeat(count) + TAIL;
                final Graph input = syntax.parse(new StringSource("independent.cpp", source));
                final var choices = input.treeNodes().stream().filter(AlternativeNode.class::isInstance)
                    .map(AlternativeNode.class::cast).toList();
                assertEquals(3 * count, choices.size());
                assertEquals(6L * count, choices.stream().mapToLong(choice -> choice.alternatives().size()).sum());
                assertEquals(base + 32 * count, input.treeNodes().size());
                assertTrue(choices.stream().allMatch(AmbiguousStatement.class::isInstance));
                final var oldNodes = assertParents(input);
                final Graph resolved = CppAlternativeResolver.resolve(input);
                assertEquals(base + 17 * count, resolved.treeNodes().size());
                assertTrue(resolved.treeNodes().stream().noneMatch(AlternativeNode.class::isInstance));
                final var resolvedNodes = assertParents(resolved);
                assertEquals(base + 32 * count, input.treeNodes().size());
                assertEquals(oldNodes.size(), assertParents(input).size());

                final var before = ((TranslationUnit) input.root()).functions().getFirst().body().statements();
                final var after = ((TranslationUnit) resolved.root()).functions().getFirst().body().statements();
                assertEquals(count + 1, after.size());
                for (int i = 0; i < count; i++) {
                    final var oldBlock = (Block) before.get(i);
                    final var newBlock = (Block) after.get(i);
                    final var oldOuter = oldBlock.statements();
                    final var newOuter = newBlock.statements();
                    final var oldA = (AmbiguousStatement) oldOuter.getFirst();
                    final var oldC = (AmbiguousStatement) oldOuter.getLast();
                    final var oldInner = (Block) oldOuter.get(1);
                    final var oldProduct = (AmbiguousStatement) oldInner.statements().getLast();
                    final var newInner = (Block) newOuter.get(1);
                    assertSame(oldA.declaration(), newOuter.getFirst());
                    assertSame(oldProduct.expression(), newInner.statements().getLast());
                    assertSame(oldC.declaration(), newOuter.getLast());
                    assertSame(oldA, input.parent(oldA.declaration()).orElseThrow());
                    assertSame(oldProduct, input.parent(oldProduct.expression()).orElseThrow());
                    assertSame(oldC, input.parent(oldC.declaration()).orElseThrow());
                    for (final Node rejected : List.of(oldA.expression(), oldProduct.declaration(), oldC.expression())) {
                        assertTrue(identityNodes(rejected).stream().noneMatch(resolvedNodes::contains));
                    }
                }
                assertSame(resolved, CppAlternativeResolver.resolve(resolved));

                // Keep the largest growth test structural; JSON and fresh
                // semantic indexing are separately exercised at 10 and 100.
                if (count <= 100) {
                    final Graph copiedInput = roundTrip(input);
                    final Graph copiedResolved = CppAlternativeResolver.resolve(copiedInput);
                    assertEquals(input.treeNodes().size(), copiedInput.treeNodes().size());
                    assertEquals(resolved.treeNodes().size(), copiedResolved.treeNodes().size());
                    final Graph checked = analyze(copiedResolved, workers);
                    final Graph rechecked = analyze(copiedResolved, workers);
                    for (final Graph graph : List.of(checked, rechecked, roundTrip(checked))) {
                        final var unit = (TranslationUnit) graph.root();
                        final var alias = ((Declaration) unit.declarations().getFirst()).declarators().getFirst();
                        final var body = unit.functions().getFirst().body().statements();
                        final Set<Node> locals = Collections.newSetFromMap(new IdentityHashMap<>());
                        for (int i = 0; i < count; i++) {
                            final var inner = ((Block) body.get(i)).statements();
                            final var product = verifyBlock(graph, inner, alias, source);
                            final var shadow = ((Declaration) ((Block) inner.get(1)).statements().getFirst()).declarators().getFirst();
                            assertTrue(locals.add(shadow));
                            assertSame(shadow, DirectiveLifecycleChecks.targets(graph, product.left(), Relation.REFERS_TO).getFirst());
                        }
                        assertEquals(count, locals.size());
                        assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                        assertParents(graph);
                    }
                    assertTrue(copiedResolved.nodes().stream().allMatch(node -> copiedResolved.edges(node).isEmpty()));
                }
            }
        }
    }

    @Test
    void nestedMixedChoicesPreserveImmutableSnapshotAndRecomputeOnlyActualDiagnostics() throws Exception {
        final String source = "typedef int T; int f(int *p){int x; T*a; {int T,b; T*b; typeid(T);}"
            + " if(T*y=p+sizeof(T)){typeid(y); new(T)(x); sizeof(typeid(T));} T*c;"
            + " typeid(U); sizeof(T[0]); T * ; return 0;}";
        try (var parser = new Parser(Language.CPP03);
             var syntax = new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build());
             var workers = Executors.newSingleThreadExecutor()) {
            final Graph input = syntax.parse(new StringSource("mixed.cpp", source));
            final var choices = input.treeNodes().stream().filter(AlternativeNode.class::isInstance)
                .map(AlternativeNode.class::cast).toList();
            assertEquals(12, choices.size());
            assertEquals(3L, choices.stream().filter(AmbiguousStatement.class::isInstance).count());
            assertEquals(1L, choices.stream().filter(AmbiguousCondition.class::isInstance).count());
            assertEquals(3L, choices.stream().filter(AmbiguousSizeof.class::isInstance).count());
            assertEquals(4L, choices.stream().filter(AmbiguousTypeid.class::isInstance).count());
            assertEquals(1L, choices.stream().filter(AmbiguousNew.class::isInstance).count());
            assertParents(input);
            final var condition = choices.stream().filter(AmbiguousCondition.class::isInstance)
                .map(AmbiguousCondition.class::cast).findFirst().orElseThrow();
            final var rejected = condition.expression();
            final var picked = condition.declaration();
            final var speculative = new Diagnostic(rejected.fragment().orElseThrow(), Diagnostic.Phase.SEMANTIC,
                Diagnostic.Severity.ERROR, "test.speculative", List.of("rejected"));
            final var stale = new Diagnostic(picked.fragment().orElseThrow(), Diagnostic.Phase.SEMANTIC,
                Diagnostic.Severity.ERROR, "test.stale", List.of("selected"));
            final Graph marked = input.edit().addEdge(rejected, speculative, Relation.HAS_DIAGNOSTIC)
                .addEdge(picked, stale, Relation.HAS_DIAGNOSTIC)
                .addEdge(rejected, picked, Relation.REFERS_TO).addProperty(rejected, Properties.CONSTANT_VALUE, 999).create();
            final String before = GraphSerializer.serialize(marked);
            assertEquals(List.of("missingExpression"), DiagnosticCollector.collect(marked).stream().map(Diagnostic::code).toList());
            final Graph resolved = CppAlternativeResolver.resolve(marked);
            assertEquals(before, GraphSerializer.serialize(marked));
            assertSame(condition, marked.parent(rejected).orElseThrow());
            assertEquals(List.of(speculative), DirectiveLifecycleChecks.targets(marked, rejected, Relation.HAS_DIAGNOSTIC));
            assertEquals(999, marked.property(rejected, Properties.CONSTANT_VALUE).orElseThrow());
            final var remaining = resolved.treeNodes().stream().filter(AlternativeNode.class::isInstance).toList();
            assertEquals(1, remaining.size());
            final var unknown = assertInstanceOf(AmbiguousTypeid.class, remaining.getFirst());
            assertEquals("typeid(U)", text(source, unknown));
            final var resolvedNodes = assertParents(resolved);
            assertTrue(identityNodes(rejected).stream().noneMatch(resolvedNodes::contains));
            assertFalse(resolved.nodes().contains(speculative));
            assertFalse(resolved.nodes().contains(stale));
            assertTrue(resolved.property(rejected, Properties.CONSTANT_VALUE).isEmpty());
            assertTrue(resolved.incoming(picked, Relation.REFERS_TO).isEmpty());
            assertSame(resolved, CppAlternativeResolver.resolve(resolved));

            final Graph copied = roundTrip(marked);
            assertEquals(List.of("missingExpression"), DiagnosticCollector.collect(copied).stream().map(Diagnostic::code).toList());
            final Graph fresh = analyze(resolved, workers);
            final Graph freshAgain = analyze(resolved, workers);
            final Graph copiedFresh = analyze(CppAlternativeResolver.resolve(copied), workers);
            for (final Graph graph : List.of(fresh, freshAgain, copiedFresh, roundTrip(fresh), parser.parse(source))) {
                assertMixed(graph, source);
                final var unit = (TranslationUnit) graph.root();
                final var product = assertInstanceOf(Multiplication.class, expression(
                    ((Block) unit.functions().getFirst().body().statements().get(2)).statements().get(1)));
                final String graphBefore = GraphSerializer.serialize(graph);
                // Reusing the right occurrence as the left would give it two
                // parents/roles. Reject the edit and leave the analyzed input intact.
                assertTrue(GraphTreeReplacer.replace(graph, Map.of(product.left(), product.right())).isEmpty());
                assertEquals(graphBefore, GraphSerializer.serialize(graph));
            }
            assertEquals(before, GraphSerializer.serialize(marked));
        }
    }

    private static void assertMixed(final Graph graph, final String source) {
        final var unit = (TranslationUnit) graph.root();
        final var alias = ((Declaration) unit.declarations().getFirst()).declarators().getFirst();
        final var body = unit.functions().getFirst().body().statements();
        final var a = assertInstanceOf(Declaration.class, body.get(1));
        final var c = assertInstanceOf(Declaration.class, body.get(4));
        final var inner = (Block) body.get(2);
        verifyBlock(graph, List.of(a, inner, c), alias, source);
        final var shadow = ((Declaration) inner.statements().getFirst()).declarators().getFirst();
        final var innerTypeid = assertInstanceOf(Typeid.class, expression(inner.statements().getLast()));
        assertEquals(List.of(shadow), DirectiveLifecycleChecks.targets(graph, innerTypeid.expression().orElseThrow(), Relation.REFERS_TO));

        final var branch = assertInstanceOf(If.class, body.get(3));
        final var y = branch.conditionDeclaration().orElseThrow().declarators().getFirst();
        final var initializer = assertInstanceOf(Addition.class, y.initializer().orElseThrow());
        final var size = assertInstanceOf(Sizeof.class, initializer.right());
        assertEquals(List.of(alias), DirectiveLifecycleChecks.targets(graph, size.typeId().orElseThrow().typeIdentifier().orElseThrow(), Relation.REFERS_TO));
        final var controlled = ((Block) branch.thenBranch()).statements();
        final var typedY = assertInstanceOf(Typeid.class, expression(controlled.getFirst()));
        assertEquals(List.of(y), DirectiveLifecycleChecks.targets(graph, typedY.expression().orElseThrow(), Relation.REFERS_TO));
        final var allocated = assertInstanceOf(NewExpression.class, expression(controlled.get(1)));
        final var x = ((Declaration) body.getFirst()).declarators().getFirst();
        assertEquals(List.of(alias), DirectiveLifecycleChecks.targets(graph, allocated.target().typeIdentifier().orElseThrow(), Relation.REFERS_TO));
        assertEquals(List.of(x), DirectiveLifecycleChecks.targets(graph, allocated.initializer().orElseThrow().arguments().getFirst(), Relation.REFERS_TO));
        final var grouped = assertInstanceOf(Grouping.class, ((Sizeof) expression(controlled.getLast())).expression().orElseThrow());
        final var nested = assertInstanceOf(Typeid.class, grouped.expression());
        assertEquals(List.of(alias), DirectiveLifecycleChecks.targets(graph, nested.typeId().orElseThrow().typeIdentifier().orElseThrow(), Relation.REFERS_TO));
        final var unknown = assertInstanceOf(AmbiguousTypeid.class, expression(body.get(5)));
        assertEquals("typeid(U)", text(source, unknown));
        for (final Node node : identityNodes(unknown)) {
            assertTrue(DirectiveLifecycleChecks.targets(graph, node, Relation.REFERS_TO).isEmpty());
            assertTrue(DirectiveLifecycleChecks.targets(graph, node, Relation.HAS_TYPE).isEmpty());
            assertTrue(DirectiveLifecycleChecks.targets(graph, node, Relation.HAS_DIAGNOSTIC).isEmpty());
        }
        final var invalid = assertInstanceOf(Sizeof.class, expression(body.get(6)));
        assertTrue(invalid.typeId().isPresent());
        assertTrue(graph.property(invalid, Properties.UNSIGNED_CONSTANT_VALUE).isEmpty());
        final var missing = assertInstanceOf(ErrorExpression.class, ((Multiplication) expression(body.get(7))).right());
        assertEquals("missingExpression", missing.code());
        final var reports = DiagnosticCollector.collect(graph);
        assertEquals(List.of("type.invalidArrayBound", "missingExpression"), reports.stream().map(Diagnostic::code).toList());
        assertEquals("0", text(source, reports.getFirst()));
        final var missingRange = reports.getLast().fragment().orElseThrow();
        assertEquals(missingRange.begin(), missingRange.end());
        assertEquals(source.indexOf(';', source.lastIndexOf("T * ;")), missingRange.begin().offset());
        assertEquals(0, ((IntegerLiteral) ((Return) body.getLast()).expression().orElseThrow()).value());
        assertParents(graph);
    }

    private static Multiplication verifyBlock(final Graph graph, final List<? extends Node> outer, final Declarator alias, final String source) {
        final var a = assertInstanceOf(Declaration.class, outer.getFirst());
        final var c = assertInstanceOf(Declaration.class, outer.getLast());
        final var inner = assertInstanceOf(Block.class, outer.get(1));
        final var locals = assertInstanceOf(Declaration.class, inner.statements().getFirst()).declarators();
        final var product = assertInstanceOf(Multiplication.class, expression(inner.statements().get(1)));
        final var left = assertInstanceOf(Variable.class, product.left());
        final var right = assertInstanceOf(Variable.class, product.right());
        assertEquals("T", text(source, left));
        assertEquals("b", text(source, right));
        assertEquals("T", text(source, locals.getFirst()));
        assertEquals("b", text(source, locals.getLast()));
        assertEquals(List.of(locals.getFirst()), DirectiveLifecycleChecks.targets(graph, left, Relation.REFERS_TO));
        assertEquals(List.of(locals.getLast()), DirectiveLifecycleChecks.targets(graph, right, Relation.REFERS_TO));
        assertTrue(locals.getFirst().fragment().orElseThrow().begin().offset() < left.fragment().orElseThrow().begin().offset());
        assertTrue(locals.getLast().fragment().orElseThrow().begin().offset() < right.fragment().orElseThrow().begin().offset());
        final var aliasType = CppCvQualifierTest.type(graph, alias);
        for (final var declaration : List.of(a, c)) {
            final var name = declaration.typeIdentifier().orElseThrow();
            assertEquals("T", text(source, name));
            assertEquals(List.of(alias), DirectiveLifecycleChecks.targets(graph, name, Relation.REFERS_TO));
            final var pointer = CppCvQualifierTest.type(graph, declaration.declarators().getFirst());
            assertEquals(ComputedType.Kind.POINTER, pointer.kind());
            assertSame(aliasType, CppCvQualifierTest.element(graph, pointer));
        }
        return product;
    }

    private static Graph analyze(final Graph syntax, final java.util.concurrent.ExecutorService workers) throws InterruptedException {
        return AnalysisPipeline.forLanguage(Language.CPP03).run(syntax, FULL, workers);
    }

    private static Graph roundTrip(final Graph graph) throws Exception {
        return GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph));
    }

    private static Node expression(final Node statement) {
        return ((ExpressionStatement) statement).expression().orElseThrow();
    }

    private static String text(final String source, final Node node) {
        return CppMacroArgumentCountStatementTest.text(source, node);
    }

    private static Set<Node> identityNodes(final Node root) {
        final Set<Node> result = Collections.newSetFromMap(new IdentityHashMap<>());
        final var pending = new ArrayDeque<Node>();
        pending.push(root);
        while (!pending.isEmpty()) {
            final var node = pending.pop();
            assertTrue(result.add(node), "each occurrence must be structurally unique");
            for (final var role : node.type().children()) pending.addAll(node.children(role.tag()));
        }
        return result;
    }

    private static Set<Node> assertParents(final Graph graph) {
        final var nodes = identityNodes(graph.root());
        assertEquals(nodes.size(), graph.treeNodes().size());
        assertTrue(graph.parent(graph.root()).isEmpty());
        for (final Node node : nodes) {
            for (final var role : node.type().children()) {
                for (final Node child : node.children(role.tag())) assertSame(node, graph.parent(child).orElseThrow());
            }
        }
        return nodes;
    }
}
