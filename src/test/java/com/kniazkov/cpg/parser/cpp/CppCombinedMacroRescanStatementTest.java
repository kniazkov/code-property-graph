/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Return;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "16.3.4/1", title = "Rescanning After Substitution", missing = {
    "Check calls with mixed physical and generated argument lists."
})
class CppCombinedMacroRescanStatementTest {
    @Test
    void aliasConsumesPhysicalArgumentAndRetainsBothActivationsAfterJson() throws Exception {
        final String source = """
            #define APPLY(x) ((x) + 1)
            #define ALIAS APPLY
            int f() { return ALIAS(2); }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final Graph before = parser.parse(source);
            for (final var graph : List.of(before, GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(before)))) {
                assertEquals(List.of(), DiagnosticCollector.collect(graph));
                final var addition = graph.treeNodes().stream().filter(Addition.class::isInstance).findFirst().orElseThrow();
                final var alias = only(graph, addition, Relation.HAS_MACRO_EXPANSION);
                final var apply = only(graph, alias, Relation.NESTED_MACRO_EXPANSION);
                assertEquals("ALIAS", graph.property(alias, Properties.NAME).orElseThrow());
                assertEquals("APPLY", graph.property(apply, Properties.NAME).orElseThrow());
                assertEquals("APPLY", text(source, apply)); // Written alias replacement, not a fictitious source position.
                assertEquals("#define ALIAS APPLY", text(source, only(graph, alias, Relation.HAS_MACRO_DEFINITION)));
                assertEquals("#define APPLY(x) ((x) + 1)", text(source, only(graph, apply, Relation.HAS_MACRO_DEFINITION)));
                final var invocation = only(graph, apply, Relation.HAS_MACRO_INVOCATION);
                assertEquals("ALIAS(2)", text(source, invocation));
                final var argument = only(graph, invocation, Relation.HAS_MACRO_ARGUMENT);
                assertEquals("2", text(source, argument));
                final var values = graph.treeNodes().stream().filter(IntegerLiteral.class::isInstance)
                    .map(IntegerLiteral.class::cast).toList();
                assertEquals(List.of(1, 2), values.stream().map(IntegerLiteral::value).sorted().toList());
                final var two = values.stream().filter(item -> item.value() == 2).findFirst().orElseThrow();
                assertSame(argument, only(graph, two, Relation.MACRO_ARGUMENT_ORIGIN));
            }
        }
    }

    @Test
    void bridgesATailProducedByFunctionReplacementWithoutDroppingPrefixOrSuffix() {
        final String source = """
            #define TARGET(x) (x)
            #define START() 1 + TARGET
            int f() { return START()(4) + 8; }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            assertEquals(List.of(), DiagnosticCollector.collect(graph));
            assertEquals(List.of(1, 4, 8), graph.treeNodes().stream().filter(IntegerLiteral.class::isInstance)
                .map(IntegerLiteral.class::cast).map(IntegerLiteral::value).sorted().toList());
            assertEquals(2, graph.treeNodes().stream().filter(Addition.class::isInstance).count());
        }
    }

    @Test
    void malformedAliasStopsAtRecoveryBoundaryAndPreservesFollowingDirective() {
        final String source = """
            #define APPLY(x) (x)
            #define ALIAS APPLY
            int f() { return ALIAS(2;
            #define AFTER 8
            }
            int tail() { return AFTER; }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            final var diagnostics = DiagnosticCollector.collect(graph);
            assertEquals(1, diagnostics.size());
            assertEquals("preprocessing.unterminatedMacroInvocation", diagnostics.getFirst().code());
            assertEquals("ALIAS(2", text(source, diagnostics.getFirst()));
            final var tail = ((TranslationUnit) graph.root()).functions().getLast();
            assertEquals("tail", tail.name());
            final var value = ((Return) tail.body().statements().getFirst()).expression().orElseThrow();
            assertEquals(8, assertInstanceOf(IntegerLiteral.class, value).value());
        }
    }

    @Test
    void emptyReplacementKeepsFollowingTokenAndGeneratedHashCannotRegisterDirective() {
        final String directives = "#define HASH #\nHASH define NOT_A_MACRO 3\n";
        final var result = CppPreprocessor.scan(new StringSource("hash.cpp", directives));
        assertEquals(1, result.occurrences().size());
        assertTrue(!result.macros().containsKey("NOT_A_MACRO"));
        assertEquals(CppToken.Kind.HASH, result.expansions().getFirst().tokens().getFirst().kind());

        final String source = "#define EMPTY\nint f() { return EMPTY (4); }\n";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            assertEquals(List.of(), DiagnosticCollector.collect(graph));
            assertEquals(List.of(4), graph.treeNodes().stream().filter(IntegerLiteral.class::isInstance)
                .map(IntegerLiteral.class::cast).map(IntegerLiteral::value).toList());
        }
    }

    @Test
    void nestedPrescanKeepsSeparateInvocationAncestryAfterJson() throws Exception {
        final String source = """
            #define PLUS(x) ((x) + 1)
            int f() { return PLUS(PLUS(2)); }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(original)))) {
                assertEquals(List.of(), DiagnosticCollector.collect(graph));
                final var outer = only(graph, graph.root(), Relation.HAS_MACRO_EXPANSION);
                final var inner = only(graph, outer, Relation.NESTED_MACRO_EXPANSION);
                assertEquals("PLUS(PLUS(2))", text(source, only(graph, outer, Relation.HAS_MACRO_INVOCATION)));
                final var innerCall = only(graph, inner, Relation.HAS_MACRO_INVOCATION);
                assertEquals("PLUS(2)", text(source, innerCall));
                assertEquals("2", text(source, only(graph, innerCall, Relation.HAS_MACRO_ARGUMENT)));
                final var additions = graph.treeNodes().stream().filter(Addition.class::isInstance).toList();
                assertEquals(2, additions.size());
                assertEquals(additions.getFirst().fragment(), additions.getLast().fragment());
                assertEquals(4, graph.treeNodes().stream().filter(IntegerLiteral.class::isInstance)
                    .map(IntegerLiteral.class::cast).mapToInt(IntegerLiteral::value).sum());
            }
        }
    }

    @Test
    void rescansMixedOperatorsBeforePhysicalTailAndKeepsTheStringToken() {
        final String source = """
            #define N 4
            #define pN APPLY
            #define APPLY(x) x
            #define MIX(x) x + p ## x
            #define GENERATED MIX(N)
            #define PAIR(x) #x, x
            #define STRINGS PAIR(N)
            int f() { return GENERATED(8); }
            int use(const char *, int);
            int g() { return use(STRINGS); }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            assertEquals(List.of(), DiagnosticCollector.collect(graph));
            assertEquals(List.of(4, 4, 8), graph.treeNodes().stream().filter(IntegerLiteral.class::isInstance)
                .map(IntegerLiteral.class::cast).map(IntegerLiteral::value).sorted().toList());
            assertEquals(List.of("N"), graph.treeNodes().stream()
                .filter(com.kniazkov.cpg.tree.StringLiteral.class::isInstance)
                .map(com.kniazkov.cpg.tree.StringLiteral.class::cast)
                .map(com.kniazkov.cpg.tree.StringLiteral::value).toList());
        }
    }

    private static Node only(final Graph graph, final Node node, final Relation relation) {
        return CppFunctionMacroExpansionStatementTest.only(graph, node, relation);
    }

    private static String text(final String source, final Node node) {
        return CppMacroArgumentCountStatementTest.text(source, node);
    }
}
