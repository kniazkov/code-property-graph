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

@Statement(corpus = "cpp/03", id = "16.3.4/1", title = "Rescanning After Substitution")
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

    @Test
    void continuesAnOpenGeneratedListAcrossEachRootEntryPointAfterJson() throws Exception {
        final String source = """
            #define ADD(x,y) x + y
            #define PREFIX ADD(4,
            #define START(x) ADD(x,
            #define ALIAS START
            #define HALF ADD(4 +
            int first() { return PREFIX 6) + 9; }
            int direct() { return START(4) 6); }
            int bridged() { return ALIAS(4) 6); }
            int mixed() { return HALF 2, (6)); }
            int tail() { return 7; }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var parsed = parser.parse(source);
            for (final var graph : List.of(parsed, GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(parsed)))) {
                assertEquals(List.of(), DiagnosticCollector.collect(graph));
                final var functions = ((TranslationUnit) graph.root()).functions();
                assertEquals(List.of("first", "direct", "bridged", "mixed", "tail"), functions.stream()
                    .map(function -> function.name()).toList());
                assertEquals(List.of(2, 4, 4, 4, 4, 6, 6, 6, 6, 7, 9), graph.treeNodes().stream()
                    .filter(IntegerLiteral.class::isInstance).map(IntegerLiteral.class::cast)
                    .map(IntegerLiteral::value).sorted().toList());
                final var invocations = graph.nodes().stream().filter(com.kniazkov.cpg.tree.cpp.MacroInvocation.class::isInstance)
                    .map(com.kniazkov.cpg.tree.cpp.MacroInvocation.class::cast).filter(call -> call.name().equals("ADD")).toList();
                assertEquals(4, invocations.size());
                final var first = invocations.stream().filter(call -> text(source, call).equals("PREFIX 6)")).findFirst().orElseThrow();
                final var args = graph.edges(first).stream().filter(e -> e.relation() == Relation.HAS_MACRO_ARGUMENT)
                    .map(e -> e.node()).sorted(java.util.Comparator.comparingInt(node -> graph.property(node,
                        com.kniazkov.cpg.tree.cpp.MacroOrigin.TOKEN_INDEX).orElseThrow())).toList();
                assertEquals(List.of("4", "6"), args.stream().map(arg -> graph.property(arg, Properties.NAME).orElseThrow()).toList());
                assertTrue(args.getFirst().fragment().isEmpty());
                assertEquals("6", text(source, args.getLast()));
                final var written4 = only(graph, only(graph, args.getFirst(), Relation.HAS_MACRO_TOKEN),
                    Relation.MACRO_TOKEN_ORIGIN);
                final var written6 = only(graph, only(graph, args.getLast(), Relation.HAS_MACRO_TOKEN),
                    Relation.MACRO_TOKEN_ORIGIN);
                assertEquals("4", text(source, written4));
                assertEquals(2, written4.fragment().orElseThrow().begin().line());
                assertEquals("6", text(source, written6));
                assertEquals(6, written6.fragment().orElseThrow().begin().line());
                final var mixed = invocations.stream().filter(call -> text(source, call).equals("HALF 2, (6))"))
                    .findFirst().orElseThrow();
                final var aggregate = graph.edges(mixed).stream().filter(e -> e.relation() == Relation.HAS_MACRO_ARGUMENT)
                    .map(e -> e.node()).filter(arg -> graph.property(arg, Properties.NAME).orElseThrow().contains("+")).findFirst().orElseThrow();
                assertTrue(aggregate.fragment().isEmpty());
                final var pieces = graph.edges(aggregate).stream().filter(e -> e.relation() == Relation.HAS_MACRO_TOKEN)
                    .map(e -> e.node()).sorted(java.util.Comparator.comparingInt(node -> graph.property(node,
                        com.kniazkov.cpg.tree.cpp.MacroOrigin.TOKEN_INDEX).orElseThrow())).toList();
                assertEquals(List.of("4", "+", "2"), pieces.stream().map(piece -> text(source, piece)).toList());
                assertEquals(List.of(5, 5, 9), pieces.stream().map(piece -> piece.fragment().orElseThrow().begin().line()).toList());
            }
        }
    }

    @Test
    void usesRawAndPrescannedPhysicalSuffixWithoutConsumingFollowingSyntax() throws Exception {
        final String source = """
            #define ARG 4
            #define pARG 16
            #define p4 99
            #define MIX(x,y) x + y + p ## y
            #define OPEN MIX(1,
            #define BOTH(x,y) #x, y
            #define QUOTED BOTH(AR
            int use(const char *, int);
            int pasted() { return OPEN ARG) + 8; }
            int strings() { return use(QUOTED G, ARG)); }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final Graph parsed = parser.parse(source);
            for (final var graph : List.of(parsed, GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(parsed)))) {
                assertEquals(List.of(), DiagnosticCollector.collect(graph));
                assertEquals(List.of(1, 4, 4, 8, 16), graph.treeNodes().stream().filter(IntegerLiteral.class::isInstance)
                    .map(IntegerLiteral.class::cast).map(IntegerLiteral::value).sorted().toList());
                assertEquals(List.of("AR G"), graph.treeNodes().stream()
                    .filter(com.kniazkov.cpg.tree.StringLiteral.class::isInstance)
                    .map(com.kniazkov.cpg.tree.StringLiteral.class::cast)
                    .map(com.kniazkov.cpg.tree.StringLiteral::value).toList());
                final var pasted = graph.nodes().stream().filter(com.kniazkov.cpg.tree.cpp.MacroOrigin.MacroExpansion.class::isInstance)
                    .filter(node -> graph.property(node, Properties.NAME).orElseThrow().equals("pARG")).findFirst().orElseThrow();
                final var token = only(graph, pasted, Relation.HAS_MACRO_TOKEN);
                final var origins = graph.edges(token).stream().filter(e -> e.relation() == Relation.MACRO_TOKEN_ORIGIN)
                    .map(e -> text(source, e.node())).toList();
                assertTrue(origins.containsAll(List.of("p", "ARG", "16")), origins.toString());
                final var quoted = graph.nodes().stream().filter(com.kniazkov.cpg.tree.cpp.MacroInvocation.class::isInstance)
                    .map(com.kniazkov.cpg.tree.cpp.MacroInvocation.class::cast).filter(call -> call.name().equals("BOTH")).findFirst().orElseThrow();
                final var raw = graph.edges(quoted).stream().filter(e -> e.relation() == Relation.HAS_MACRO_ARGUMENT)
                    .map(e -> e.node()).filter(arg -> graph.property(arg, Properties.NAME).orElseThrow().equals("AR G"))
                    .findFirst().orElseThrow();
                assertTrue(raw.fragment().isEmpty());
                assertEquals(List.of("AR", "G"), graph.edges(raw).stream().filter(e -> e.relation() == Relation.HAS_MACRO_TOKEN)
                    .map(e -> e.node()).sorted(java.util.Comparator.comparingInt(node -> graph.property(node,
                        com.kniazkov.cpg.tree.cpp.MacroOrigin.TOKEN_INDEX).orElseThrow()))
                    .map(node -> text(source, node)).toList());
            }
        }
    }

    @Test
    void malformedMixedListsLeaveTheNextDeclarationAndDirectiveIntact() {
        final String source = """
            #define ADD(x,y) x+y
            #define PREFIX ADD(4,
            #define CAT(a,b) a ## b
            #define BROKEN CAT(+,
            int wrong() { return PREFIX 6,7); }
            int invalid() { return BROKEN *); }
            int unclosed() { return PREFIX 9;
            #define AFTER 8
            }
            int tail() { return AFTER; }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            assertEquals(List.of("preprocessing.macroArgumentCount", "preprocessing.invalidTokenPaste",
                "preprocessing.unterminatedMacroInvocation"), DiagnosticCollector.collect(graph).stream()
                .map(diagnostic -> diagnostic.code()).toList());
            assertEquals(List.of("wrong", "invalid", "unclosed", "tail"), ((TranslationUnit) graph.root()).functions()
                .stream().map(function -> function.name()).toList());
            assertEquals(List.of(8), graph.treeNodes().stream().filter(IntegerLiteral.class::isInstance)
                .map(IntegerLiteral.class::cast).map(IntegerLiteral::value).toList());
        }
    }

    @Test
    void failedPhysicalLookaheadDoesNotConsumeALaterSourceLine() {
        final String source = """
            #define ADD(x,y) x+y
            #define PREFIX ADD(4,
            int missing() { return PREFIX 9
            ; }
            int tail() { return 7; }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            final var diagnostics = DiagnosticCollector.collect(graph);
            assertEquals(List.of("preprocessing.unterminatedMacroInvocation"), diagnostics.stream()
                .map(diagnostic -> diagnostic.code()).toList());
            assertEquals("PREFIX 9", text(source, diagnostics.getFirst()));
            assertEquals(List.of("missing", "tail"), ((TranslationUnit) graph.root()).functions()
                .stream().map(function -> function.name()).toList());
            assertEquals(List.of(7), graph.treeNodes().stream().filter(IntegerLiteral.class::isInstance)
                .map(IntegerLiteral.class::cast).map(IntegerLiteral::value).toList());
        }
    }

    @Test
    void closedMultilineCallCanContainARecoveryLookingTokenInAnUnusedArgument() {
        final String source = """
            #define KEEP(x,y) x
            #define PREFIX KEEP(8,
            int first() {
                return PREFIX ignored;
                tokens) + 2;
            }
            int tail() { return 7; }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            assertEquals(List.of(), DiagnosticCollector.collect(graph));
            assertEquals(List.of(2, 7, 8), graph.treeNodes().stream().filter(IntegerLiteral.class::isInstance)
                .map(IntegerLiteral.class::cast).map(IntegerLiteral::value).sorted().toList());
        }
    }

    @Test
    void handlesModeratelyDeepAndWideMixedListsWithIndependentPhysicalCursors() {
        final String source = "#define ADD(x,y) x+y\n#define PREFIX ADD(4,\n"
            + "int deep() { return PREFIX " + "(".repeat(48) + "6" + ")".repeat(49) + "; }\n"
            + "int broad() { return " + "PREFIX 6) + ".repeat(31) + "PREFIX 6); }\n";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            assertEquals(List.of(), DiagnosticCollector.collect(graph));
            final var values = graph.treeNodes().stream().filter(IntegerLiteral.class::isInstance)
                .map(IntegerLiteral.class::cast).map(IntegerLiteral::value).toList();
            assertEquals(33, values.stream().filter(value -> value == 4).count());
            assertEquals(33, values.stream().filter(value -> value == 6).count());
            assertEquals(66, values.size());
        }
    }

    @Test
    void continuesMixedListsOnlyInsideTheCurrentWrittenArgumentAfterJson() throws Exception {
        final String source = """
            #define ADD(x,y) x + y
            #define PREFIX ADD(4,
            #define START(x) ADD(x,
            #define HALF ADD(4 +
            #define WRAP(x) (x)
            #define ARG 4
            #define pARG 16
            #define p4 99
            #define MIX(x,y) x+y+p ## y
            #define OPEN MIX(1,
            #define BOTH(x,y) #x,y
            #define QUOTED BOTH(AR
            #define PASS(x) x
            int first() { return WRAP((PREFIX 6))); }
            int direct() { return WRAP((START(4) 6))); }
            int half() { return WRAP((HALF 2, (6)))); }
            int pasted() { return WRAP((OPEN ARG))) + 8; }
            int use(const char *,int);
            int strings() { return PASS((use(QUOTED G, ARG)))); }
            int tail() { return 9; }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var before = parser.parse(source);
            for (final var graph : List.of(before, GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(before)))) {
                assertEquals(List.of(), DiagnosticCollector.collect(graph));
                assertEquals(List.of(1, 2, 4, 4, 4, 4, 4, 6, 6, 6, 8, 9, 16), graph.treeNodes().stream()
                    .filter(IntegerLiteral.class::isInstance).map(IntegerLiteral.class::cast)
                    .map(IntegerLiteral::value).sorted().toList());
                assertEquals(List.of("AR G"), graph.treeNodes().stream()
                    .filter(com.kniazkov.cpg.tree.StringLiteral.class::isInstance)
                    .map(com.kniazkov.cpg.tree.StringLiteral.class::cast)
                    .map(com.kniazkov.cpg.tree.StringLiteral::value).toList());
                final var invocations = graph.nodes().stream().filter(com.kniazkov.cpg.tree.cpp.MacroInvocation.class::isInstance)
                    .map(com.kniazkov.cpg.tree.cpp.MacroInvocation.class::cast).toList();
                final var additions = invocations.stream().filter(call -> call.name().equals("ADD")).toList();
                assertEquals(3, additions.size());
                for (final var call : additions) {
                    final int line = call.fragment().orElseThrow().begin().line();
                    final var second = graph.edges(call).stream().filter(edge -> edge.relation() == Relation.HAS_MACRO_ARGUMENT)
                        .map(edge -> edge.node()).filter(node -> graph.property(node,
                            com.kniazkov.cpg.tree.cpp.MacroOrigin.TOKEN_INDEX).orElseThrow() == 1).findFirst().orElseThrow();
                    final var piece = graph.edges(second).stream().filter(edge -> edge.relation() == Relation.HAS_MACRO_TOKEN)
                        .map(edge -> edge.node()).filter(node -> graph.property(node, Properties.NAME).orElseThrow().equals("6"))
                        .findFirst().orElseThrow();
                    assertEquals(line, piece.fragment().orElseThrow().begin().line());
                    final var wrap = invocations.stream().filter(node -> node.name().equals("WRAP")
                        && node.fragment().orElseThrow().begin().line() == line).findFirst().orElseThrow();
                    assertSame(only(graph, wrap, Relation.HAS_MACRO_ARGUMENT), only(graph, piece, Relation.MACRO_ARGUMENT_ORIGIN));
                    assertEquals("6", text(source, only(graph, piece, Relation.MACRO_TOKEN_ORIGIN)));
                }
                final var direct = additions.stream().filter(node -> node.fragment().orElseThrow().begin().line() == 15)
                    .findFirst().orElseThrow();
                final var start = invocations.stream().filter(node -> node.name().equals("START")).findFirst().orElseThrow();
                final var first = graph.edges(direct).stream().filter(edge -> edge.relation() == Relation.HAS_MACRO_ARGUMENT)
                    .map(edge -> edge.node()).filter(node -> graph.property(node, Properties.NAME).orElseThrow().equals("4"))
                    .findFirst().orElseThrow();
                final var four = only(graph, first, Relation.HAS_MACRO_TOKEN);
                assertSame(only(graph, start, Relation.HAS_MACRO_ARGUMENT), only(graph, four, Relation.MACRO_ARGUMENT_ORIGIN));
                assertEquals("4", text(source, only(graph, four, Relation.MACRO_TOKEN_ORIGIN)));
                assertEquals(15, four.fragment().orElseThrow().begin().line());
                final var half = additions.stream().filter(node -> node.fragment().orElseThrow().begin().line() == 16)
                    .findFirst().orElseThrow();
                final var aggregate = graph.edges(half).stream().filter(edge -> edge.relation() == Relation.HAS_MACRO_ARGUMENT)
                    .map(edge -> edge.node()).filter(node -> graph.property(node, Properties.NAME).orElseThrow().contains("+"))
                    .findFirst().orElseThrow();
                assertTrue(aggregate.fragment().isEmpty());
                final var pieces = graph.edges(aggregate).stream().filter(edge -> edge.relation() == Relation.HAS_MACRO_TOKEN)
                    .map(edge -> edge.node()).sorted(java.util.Comparator.comparingInt(node -> graph.property(node,
                        com.kniazkov.cpg.tree.cpp.MacroOrigin.TOKEN_INDEX).orElseThrow())).toList();
                assertEquals(List.of("4", "+", "2"), pieces.stream().map(piece -> text(source, piece)).toList());
                assertEquals(List.of(4, 4, 16), pieces.stream().map(piece -> piece.fragment().orElseThrow().begin().line()).toList());
            }
        }
    }

    @Test
    void malformedBoundedListsCannotBorrowSiblingOrParentDelimiters() {
        final String source = """
            #define ADD(x,y) x+y
            #define PREFIX ADD(4,
            #define START(x) ADD(x,
            #define CAT(a,b) a ## b
            #define BROKEN CAT(+,
            #define WRAP(x) x
            #define SELECT(x,y) x+y
            int wrong() { return WRAP((PREFIX 6,7)); }
            int invalid() { return WRAP((BROKEN *)); }
            int missing() { return SELECT(PREFIX, 8); }
            int missingNested() { return SELECT(START(4), 9); }
            #define AFTER 11
            int tail() { return AFTER; }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            assertEquals(List.of("preprocessing.macroArgumentCount", "preprocessing.invalidTokenPaste",
                "preprocessing.unterminatedMacroInvocation", "preprocessing.unterminatedMacroInvocation"),
                DiagnosticCollector.collect(graph).stream().map(diagnostic -> diagnostic.code()).toList());
            assertEquals(List.of("wrong", "invalid", "missing", "missingNested", "tail"),
                ((TranslationUnit) graph.root()).functions().stream().map(function -> function.name()).toList());
            assertEquals(List.of(11), graph.treeNodes().stream().filter(IntegerLiteral.class::isInstance)
                .map(IntegerLiteral.class::cast).map(IntegerLiteral::value).toList());
        }
    }

    @Test
    void independentBoundedCursorsHandleWideAndDeepPrescan() {
        final String source = "#define ADD(x,y) x+y\n#define PREFIX ADD(4,\n#define WRAP(x) (x)\n"
            + "int deep() { return WRAP((PREFIX " + "(".repeat(48) + "6" + ")".repeat(48) + "))); }\n"
            + "int broad() { return " + "WRAP((PREFIX 6))) + ".repeat(31) + "WRAP((PREFIX 6))); }\n";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            assertEquals(List.of(), DiagnosticCollector.collect(graph));
            final var values = graph.treeNodes().stream().filter(IntegerLiteral.class::isInstance)
                .map(IntegerLiteral.class::cast).map(IntegerLiteral::value).toList();
            assertEquals(33, values.stream().filter(value -> value == 4).count());
            assertEquals(33, values.stream().filter(value -> value == 6).count());
            assertEquals(66, values.size());
        }
    }

    @Test
    void boundedContinuationPreservesTheFollowingSiblingAndRawOnlyUsage() {
        final String source = """
            #define ADD(x,y) x+y
            #define PREFIX ADD(4,
            #define SUM(x,y) x+y
            #define RAW(x) #x
            int sibling() { return SUM((PREFIX 6), 9)); }
            const char* raw() { return RAW(PREFIX); }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            assertEquals(List.of(), DiagnosticCollector.collect(graph));
            assertEquals(List.of(4, 6, 9), graph.treeNodes().stream().filter(IntegerLiteral.class::isInstance)
                .map(IntegerLiteral.class::cast).map(IntegerLiteral::value).sorted().toList());
            assertEquals(List.of("PREFIX"), graph.treeNodes().stream()
                .filter(com.kniazkov.cpg.tree.StringLiteral.class::isInstance)
                .map(com.kniazkov.cpg.tree.StringLiteral.class::cast)
                .map(com.kniazkov.cpg.tree.StringLiteral::value).toList());
        }
    }

    @Test
    void directsMixedOperandsToConditionalIncludeAndLineConsumersAfterJson() throws Exception {
        final String source = """
            #define ADD(x,y) x+y
            #define PREFIX ADD(4,
            #define START(x) ADD(x,
            #define ALIAS START
            #define FLAG 99
            #define ARG 4
            #define pARG 16
            #define p4 99
            #define MIX(x,y) x+y+p ## y
            #define OPEN MIX(1,
            #if PREFIX 6) == 10 && defined(FLAG)
            int conditional() { return 1; }
            #else
            int conditional() { return 2; }
            #endif
            #if ALIAS(4) 7) == 10
            int falseBranch() { return 1; }
            #elif PREFIX 7) == 11 && defined FLAG
            int falseBranch() { return 2; }
            #endif
            #if OPEN ARG) == 21
            int operators() { return 3; }
            #endif
            #if 0
            #if PREFIX
            #error inactive
            #endif
            #include PREFIX
            #line PREFIX
            #endif
            #define STR(x) #x
            #define HEADER STR(foo
            #include HEADER.h)
            #define CAT(x,y) x ## y
            #define LINE_ARGS CAT(4,
            #line LINE_ARGS 2) "mapped.cpp"
            int line() { return __LINE__; }
            """;
        final var requests = new java.util.ArrayList<String>();
        final var provider = com.kniazkov.cpg.parser.SourceProvider.inMemory(
            java.util.Map.of("foo.h", "int header() { return 7; }"));
        try (var parser = new Parser(com.kniazkov.cpg.parser.ParserConfiguration.builder(Language.CPP03)
            .sourceProvider(path -> {
                requests.add(path);
                return provider.read(path);
            }).build())) {
            final var before = parser.parse(new StringSource("main.cpp", source));
            assertEquals(List.of("foo.h"), requests);
            for (final var graph : List.of(before, GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(before)))) {
                assertEquals(List.of(), DiagnosticCollector.collect(graph));
                final var functions = ((TranslationUnit) graph.root()).functions();
                assertEquals(List.of("conditional", "falseBranch", "operators", "header", "line"),
                    functions.stream().map(function -> function.name()).toList());
                assertEquals(List.of(1, 2, 3, 7, 42), functions.stream().map(function ->
                    assertInstanceOf(IntegerLiteral.class, assertInstanceOf(Return.class,
                        function.body().statements().getFirst()).expression().orElseThrow()).value()).toList());
                final var actual = functions.getLast().fragment().orElseThrow();
                final var presumed = com.kniazkov.cpg.graph.PresumedLocations.fragment(graph, functions.getLast()).orElseThrow();
                assertEquals("main.cpp", actual.source().name());
                assertEquals(37, actual.begin().line());
                assertEquals("mapped.cpp", presumed.source().name());
                assertEquals(42, presumed.begin().line());
                assertEquals("foo.h", functions.get(3).fragment().orElseThrow().source().name());
                final var include = graph.nodes().stream()
                    .filter(com.kniazkov.cpg.tree.cpp.DirectiveOccurrence.class::isInstance)
                    .map(com.kniazkov.cpg.tree.cpp.DirectiveOccurrence.class::cast)
                    .filter(directive -> directive.name().equals("include")
                        && directive.range().begin().line() == 33).findFirst().orElseThrow();
                assertEquals("foo.h", graph.property(include,
                    com.kniazkov.cpg.tree.cpp.DirectiveOccurrence.RESOLVED_INCLUDE_NAME).orElseThrow());
                assertTrue(graph.edges(functions.get(3)).stream().anyMatch(edge -> edge.relation() == Relation.FROM_INCLUDE
                    && edge.node() == include));
                final var firstIf = graph.nodes().stream().filter(com.kniazkov.cpg.tree.cpp.DirectiveOccurrence.class::isInstance)
                    .map(com.kniazkov.cpg.tree.cpp.DirectiveOccurrence.class::cast)
                    .filter(directive -> directive.name().equals("if") && directive.range().begin().line() == 11)
                    .findFirst().orElseThrow();
                final var prefix = only(graph, firstIf, Relation.HAS_MACRO_EXPANSION);
                final var add = only(graph, prefix, Relation.NESTED_MACRO_EXPANSION);
                assertEquals("PREFIX", graph.property(prefix, Properties.NAME).orElseThrow());
                assertEquals("ADD", graph.property(add, Properties.NAME).orElseThrow());
                final var addCall = only(graph, add, Relation.HAS_MACRO_INVOCATION);
                final var six = graph.edges(addCall).stream().filter(e -> e.relation() == Relation.HAS_MACRO_ARGUMENT)
                    .map(e -> e.node()).filter(node -> graph.property(node, Properties.NAME).orElseThrow().equals("6"))
                    .findFirst().orElseThrow();
                assertEquals("6", text(source, six));
                assertWrittenOrigin(graph, only(graph, six, Relation.HAS_MACRO_TOKEN));
                final var header = only(graph, include, Relation.HAS_MACRO_EXPANSION);
                final var str = only(graph, header, Relation.NESTED_MACRO_EXPANSION);
                final var call = only(graph, str, Relation.HAS_MACRO_INVOCATION);
                final var raw = only(graph, call, Relation.HAS_MACRO_ARGUMENT);
                assertTrue(raw.fragment().isEmpty());
                assertEquals("foo.h", graph.property(raw, Properties.NAME).orElseThrow());
                final var pieces = graph.edges(raw).stream().filter(e -> e.relation() == Relation.HAS_MACRO_TOKEN)
                    .map(e -> e.node()).sorted(java.util.Comparator.comparingInt(node -> graph.property(node,
                        com.kniazkov.cpg.tree.cpp.MacroOrigin.TOKEN_INDEX).orElseThrow())).toList();
                assertEquals(List.of("foo", ".", "h"), pieces.stream().map(piece -> text(source, piece)).toList());
                assertEquals(List.of(32, 33, 33), pieces.stream().map(piece -> piece.fragment().orElseThrow().begin().line()).toList());
                for (final var piece : pieces) {
                    assertWrittenOrigin(graph, piece);
                }
                final var lineDirective = graph.nodes().stream().filter(com.kniazkov.cpg.tree.cpp.DirectiveOccurrence.class::isInstance)
                    .map(com.kniazkov.cpg.tree.cpp.DirectiveOccurrence.class::cast)
                    .filter(directive -> directive.name().equals("line") && directive.range().begin().line() == 36)
                    .findFirst().orElseThrow();
                final var cat = only(graph, only(graph, lineDirective, Relation.HAS_MACRO_EXPANSION), Relation.NESTED_MACRO_EXPANSION);
                final var catCall = only(graph, cat, Relation.HAS_MACRO_INVOCATION);
                final var args = graph.edges(catCall).stream().filter(e -> e.relation() == Relation.HAS_MACRO_ARGUMENT)
                    .map(e -> e.node()).sorted(java.util.Comparator.comparingInt(node -> graph.property(node,
                        com.kniazkov.cpg.tree.cpp.MacroOrigin.TOKEN_INDEX).orElseThrow())).toList();
                assertEquals(List.of("4", "2"), args.stream().map(node -> graph.property(node, Properties.NAME).orElseThrow()).toList());
                assertTrue(args.getFirst().fragment().isEmpty());
                assertEquals("2", text(source, args.getLast()));
                assertEquals(36, args.getLast().fragment().orElseThrow().begin().line());
                final var second = only(graph, args.getLast(), Relation.HAS_MACRO_TOKEN);
                assertWrittenOrigin(graph, second);
            }
        }
    }

    @Test
    void incompleteDirectiveCallsRecoverAtLogicalLineWithOneDiagnosticEach() throws Exception {
        final String source = """
            #define ADD(x,y) x+y
            #define PREFIX ADD(4,
            #define STR(x) #x
            #define HEADER STR(foo
            #define CAT(x,y) x ## y
            #define LINE_ARGS CAT(4,
            #define BAD CAT(+,
            #if PREFIX 6
            #endif
            #if PREFIX 6,7)
            #endif
            #include HEADER.h
            #include HEADER.h,other)
            #line LINE_ARGS 2
            #line BAD *)
            #if 0
            #if PREFIX
            #endif
            #include HEADER
            #line LINE_ARGS
            #endif
            #define AFTER 9
            #include HEADER.h)
            #line LINE_ARGS 2)
            int tail() { return AFTER + __LINE__; }
            """;
        final var requests = new java.util.ArrayList<String>();
        final var provider = com.kniazkov.cpg.parser.SourceProvider.inMemory(
            java.util.Map.of("foo.h", "int header() { return 7; }"));
        try (var parser = new Parser(com.kniazkov.cpg.parser.ParserConfiguration.builder(Language.CPP03)
            .sourceProvider(path -> {
                requests.add(path);
                return provider.read(path);
            }).build())) {
            final var before = parser.parse(new StringSource("main.cpp", source));
            assertEquals(List.of("foo.h"), requests);
            for (final var graph : List.of(before, GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(before)))) {
                final var diagnostics = DiagnosticCollector.collect(graph);
                assertEquals(List.of("preprocessing.invalidCondition", "preprocessing.invalidCondition",
                    "preprocessing.invalidInclude", "preprocessing.invalidInclude",
                    "preprocessing.invalidLineNumber", "preprocessing.invalidLineNumber"),
                    diagnostics.stream().map(d -> d.code()).toList());
                assertEquals(List.of(8, 10, 12, 13, 14, 15), diagnostics.stream()
                    .map(d -> d.fragment().orElseThrow().begin().line()).toList());
                assertEquals(List.of("header", "tail"), ((TranslationUnit) graph.root()).functions().stream()
                    .map(function -> function.name()).toList());
                assertEquals(List.of(7, 9, 42), graph.treeNodes().stream().filter(IntegerLiteral.class::isInstance)
                    .map(IntegerLiteral.class::cast).map(IntegerLiteral::value).sorted().toList());
            }
        }
    }

    @Test
    void mixedConditionRetainsDependenciesFromTheConsumedTailAndDefinedOperand() throws Exception {
        final String source = """
            #include "unavailable.h"
            #define ADD(x,y) x+y
            #define PREFIX ADD(4,
            #if PREFIX UNKNOWN) == 4
            int first();
            #endif
            #if PREFIX 6) == 10 && !defined FLAG
            int second();
            #endif
            #if PREFIX 6) == 10
            int stable();
            #endif
            """;
        try (var parser = new Parser(com.kniazkov.cpg.parser.ParserConfiguration.builder(Language.CPP03)
            .sourceProvider(com.kniazkov.cpg.parser.SourceProvider.inMemory(java.util.Map.of())).build())) {
            final var before = parser.parse(new StringSource("main.cpp", source));
            for (final var graph : List.of(before, GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(before)))) {
                final var functions = ((TranslationUnit) graph.root()).functions();
                assertEquals(List.of("first", "second", "stable"), functions.stream().map(function -> function.name()).toList());
                assertEquals(List.of(true, true, false), functions.stream()
                    .map(function -> graph.property(function, Properties.MAY_BE_ABSENT).orElse(false)).toList());
                final var conditions = graph.nodes().stream().filter(com.kniazkov.cpg.tree.cpp.DirectiveOccurrence.class::isInstance)
                    .map(com.kniazkov.cpg.tree.cpp.DirectiveOccurrence.class::cast).filter(d -> d.name().equals("if"))
                    .sorted(java.util.Comparator.comparingInt(d -> d.range().begin().line())).toList();
                assertEquals(List.of(true, true, false), conditions.stream().map(d -> graph.property(d,
                    com.kniazkov.cpg.tree.cpp.DirectiveOccurrence.BRANCH_MAY_CHANGE).orElse(false)).toList());
            }
        }
    }

    @Test
    void directFunctionReplacementContinuesAcrossPhysicalSpliceWithinLogicalDirective() throws Exception {
        final String source = """
            #define ADD(x,y) x+y
            #define START(x) ADD(x,
            #define STR(x) #x
            #define HEAD(x) STR(x
            #define CAT(x,y) x ## y
            #define LINE(x) CAT(x,
            #if START(4) \\
            6) == 10
            int chosen() { return 1; }
            #endif
            #include HEAD(foo)\\
            .h)
            #line LINE(4) \\
            2) "spliced.cpp"
            int tail() { return __LINE__; }
            """;
        try (var parser = new Parser(com.kniazkov.cpg.parser.ParserConfiguration.builder(Language.CPP03)
            .sourceProvider(com.kniazkov.cpg.parser.SourceProvider.inMemory(
                java.util.Map.of("foo.h", "int header() { return 7; }"))).build())) {
            final var before = parser.parse(new StringSource("main.cpp", source));
            for (final var graph : List.of(before, GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(before)))) {
                assertEquals(List.of(), DiagnosticCollector.collect(graph));
                final var functions = ((TranslationUnit) graph.root()).functions();
                assertEquals(List.of("chosen", "header", "tail"), functions.stream().map(function -> function.name()).toList());
                assertEquals(List.of(1, 7, 42), functions.stream().map(function ->
                    assertInstanceOf(IntegerLiteral.class, assertInstanceOf(Return.class,
                        function.body().statements().getFirst()).expression().orElseThrow()).value()).toList());
                final var presumed = com.kniazkov.cpg.graph.PresumedLocations.fragment(graph, functions.getLast()).orElseThrow();
                assertEquals(42, presumed.begin().line());
                assertEquals("spliced.cpp", presumed.source().name());
                final var add = graph.nodes().stream().filter(com.kniazkov.cpg.tree.cpp.MacroInvocation.class::isInstance)
                    .map(com.kniazkov.cpg.tree.cpp.MacroInvocation.class::cast).filter(call -> call.name().equals("ADD"))
                    .findFirst().orElseThrow();
                final var second = graph.edges(add).stream().filter(e -> e.relation() == Relation.HAS_MACRO_ARGUMENT)
                    .map(e -> e.node()).filter(node -> graph.property(node, Properties.NAME).orElseThrow().equals("6"))
                    .findFirst().orElseThrow();
                assertEquals(8, second.fragment().orElseThrow().begin().line());
                assertEquals("6", text(source, only(graph, second, Relation.HAS_MACRO_TOKEN)));
            }
        }
    }

    private static void assertWrittenOrigin(final Graph graph, final Node piece) {
        final var range = piece.fragment().orElseThrow();
        final var origin = only(graph, piece, Relation.MACRO_TOKEN_ORIGIN).fragment().orElseThrow();
        // JSON reconstructs source metadata; compare the physical coordinates, not Java object identity.
        assertEquals(range.source().name(), origin.source().name());
        assertEquals(range.begin(), origin.begin());
        assertEquals(range.end(), origin.end());
    }

    private static Node only(final Graph graph, final Node node, final Relation relation) {
        return CppFunctionMacroExpansionStatementTest.only(graph, node, relation);
    }

    private static String text(final String source, final Node node) {
        return CppMacroArgumentCountStatementTest.text(source, node);
    }
}
