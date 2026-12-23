/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.Expression;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Grouping;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MacroBindingVectorsIT extends CliTestSupport {
    @Test
    void packagedCliRetainsBothArgumentsAndHandlesAnArgumentThatExpandsToNothing() throws Exception {
        Files.writeString(temp.resolve("main.cpp"), """
            #define SAME(x,y) x + y
            #define SAME(x,y) x   +   y
            #define EMPTY
            #define KEEP(x,y) x y
            int first() { return SAME(4, 5); }
            int second() { return KEEP(8, EMPTY); }
            """);
        final var result = run("--language", "cpp03", "main.cpp", "--json", "macros.json");
        assertEquals(0, result.status(), result.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("macros.json")));
        assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        final var functions = ((TranslationUnit) graph.root()).functions();
        final var addition = assertInstanceOf(Addition.class, assertInstanceOf(Return.class,
            functions.getFirst().body().statements().getFirst()).expression().orElseThrow());
        assertEquals(4, assertInstanceOf(IntegerLiteral.class, addition.left()).value());
        assertEquals(5, assertInstanceOf(IntegerLiteral.class, addition.right()).value());
        final var value = assertInstanceOf(IntegerLiteral.class, assertInstanceOf(Return.class,
            functions.getLast().body().statements().getFirst()).expression().orElseThrow());
        assertEquals(8, value.value());
        final var expansion = graph.edges(value).stream().filter(e -> e.relation() == Relation.HAS_MACRO_EXPANSION)
            .findFirst().orElseThrow().node();
        assertEquals("KEEP", graph.property(expansion, Properties.NAME).orElseThrow());
        assertEquals(List.of("EMPTY"), graph.edges(expansion).stream().filter(e -> e.relation() == Relation.NESTED_MACRO_EXPANSION)
            .map(e -> graph.property(e.node(), Properties.NAME).orElseThrow()).toList());
    }
    @Test
    void packagedCliRescansPlainAndMixedGeneratedInvocations() throws Exception {
        Files.writeString(temp.resolve("generated.cpp"), """
            #define N 4
            #define PLAIN(x) x
            #define DIRECT PLAIN(N)
            #define WRAP(x) (x)
            #define pN 16
            #define p4 99
            #define MIX(x) x + p ## x
            #define GENERATED MIX(N)
            #define STR(x) #x
            #define RAW_STR STR(N)
            #define CAT(a,b) a ## b
            #define RAW_CAT CAT(p,N)
            #define BOTH(x) #x, x
            #define PAIR BOTH(N)
            #define MIX2(x,y) x + 1 ## y
            #define FORMED MIX2(N,6)
            int direct() { return DIRECT; }
            int nested() { return WRAP(DIRECT); }
            int mixed() { return WRAP(GENERATED); }
            const char* rawString() { return RAW_STR; }
            int rawPaste() { return RAW_CAT; }
            int use(const char *, int);
            int strings() { return use(PAIR); }
            int formed() { return FORMED; }
            int directMixed() { return GENERATED; }
            """);
        final var result = run("--language", "cpp03", "generated.cpp", "--json", "generated.json");
        assertEquals(0, result.status(), result.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("generated.json")));
        final var functions = ((TranslationUnit) graph.root()).functions().stream()
            .filter(function -> function.bodyOptional().isPresent()).toList();
        assertEquals(List.of("direct", "nested", "mixed", "rawString", "rawPaste", "strings", "formed", "directMixed"),
            functions.stream().map(Function::name).toList());
        assertEquals(4, assertInstanceOf(IntegerLiteral.class, returned(functions.get(0))).value());
        final var group = assertInstanceOf(Grouping.class, returned(functions.get(1)));
        assertEquals(4, assertInstanceOf(IntegerLiteral.class, group.expression()).value());
        final var mixed = assertInstanceOf(Addition.class, assertInstanceOf(Grouping.class,
            returned(functions.get(2))).expression());
        assertEquals(4, assertInstanceOf(IntegerLiteral.class, mixed.left()).value());
        assertEquals(16, assertInstanceOf(IntegerLiteral.class, mixed.right()).value());
        assertEquals("N", assertInstanceOf(com.kniazkov.cpg.tree.StringLiteral.class, returned(functions.get(3))).value());
        assertEquals(16, assertInstanceOf(IntegerLiteral.class, returned(functions.get(4))).value());
        final var call = assertInstanceOf(com.kniazkov.cpg.tree.NamedCall.class, returned(functions.get(5)));
        assertEquals("N", assertInstanceOf(com.kniazkov.cpg.tree.StringLiteral.class, call.arguments().get(0)).value());
        assertEquals(4, assertInstanceOf(IntegerLiteral.class, call.arguments().get(1)).value());
        for (int index = 6; index <= 7; index++) {
            final var addition = assertInstanceOf(Addition.class, returned(functions.get(index)));
            assertEquals(4, assertInstanceOf(IntegerLiteral.class, addition.left()).value());
            assertEquals(16, assertInstanceOf(IntegerLiteral.class, addition.right()).value());
        }
    }

    @Test
    void packagedCliJoinsAnOpenReplacementWithThePhysicalArguments() throws Exception {
        Files.writeString(temp.resolve("physical.cpp"), """
            #define ADD(x,y) x + y
            #define PREFIX ADD(4,
            #define START(x) ADD(x,
            #define ALIAS START
            #define HALF ADD(4 +
            #define ARG 4
            #define pARG 16
            #define p4 99
            #define MIX(x,y) x + y + p ## y
            #define OPEN MIX(1,
            #define BOTH(x,y) #x, y
            #define QUOTED BOTH(AR
            int first() { return PREFIX 6) + 9; }
            int direct() { return START(4) 6); }
            int bridged() { return ALIAS(4) 6); }
            int mixed() { return HALF 2, (6)); }
            int use(const char *, int);
            int pasted() { return OPEN ARG) + 8; }
            int strings() { return use(QUOTED G, ARG)); }
            """);
        final var result = run("--language", "cpp03", "physical.cpp", "--json", "physical.json");
        assertEquals(0, result.status(), result.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("physical.json")));
        assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        final var functions = ((TranslationUnit) graph.root()).functions().stream()
            .filter(function -> function.bodyOptional().isPresent()).toList();
        assertEquals(List.of("first", "direct", "bridged", "mixed", "pasted", "strings"),
            functions.stream().map(Function::name).toList());
        assertEquals(List.of(1, 2, 4, 4, 4, 4, 4, 4, 6, 6, 6, 6, 8, 9, 16), graph.treeNodes().stream()
            .filter(IntegerLiteral.class::isInstance).map(IntegerLiteral.class::cast)
            .map(IntegerLiteral::value).sorted().toList());
        final var call = assertInstanceOf(com.kniazkov.cpg.tree.NamedCall.class, returned(functions.getLast()));
        assertEquals("AR G", assertInstanceOf(com.kniazkov.cpg.tree.StringLiteral.class, call.arguments().getFirst()).value());
        assertEquals(4, assertInstanceOf(IntegerLiteral.class, call.arguments().getLast()).value());
        final var first = graph.nodes().stream().filter(com.kniazkov.cpg.tree.cpp.MacroInvocation.class::isInstance)
            .map(com.kniazkov.cpg.tree.cpp.MacroInvocation.class::cast).filter(node -> node.name().equals("ADD")
                && node.fragment().orElseThrow().begin().line() == 13).findFirst().orElseThrow();
        final var args = graph.edges(first).stream().filter(edge -> edge.relation() == Relation.HAS_MACRO_ARGUMENT)
            .map(edge -> edge.node()).sorted(java.util.Comparator.comparingInt(node -> graph.property(node,
                com.kniazkov.cpg.tree.cpp.MacroOrigin.TOKEN_INDEX).orElseThrow())).toList();
        assertEquals(List.of("4", "6"), args.stream().map(arg -> graph.property(arg, Properties.NAME).orElseThrow()).toList());
        assertTrue(args.getFirst().fragment().isEmpty());
        assertEquals(13, args.getLast().fragment().orElseThrow().begin().line());
    }

    @Test
    void packagedCliRecoversAfterMalformedMixedInput() throws Exception {
        Files.writeString(temp.resolve("bad.cpp"), """
            #define ADD(x,y) x + y
            #define PREFIX ADD(4,
            #define CAT(a,b) a ## b
            #define BROKEN CAT(+,
            int wrong() { return PREFIX 6,7); }
            int invalid() { return BROKEN *); }
            int unclosed() { return PREFIX 9;
            #define AFTER 8
            }
            int tail() { return AFTER; }
            """);
        final var result = run("--language", "cpp03", "bad.cpp", "--json", "bad.json");
        assertEquals(1, result.status());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("bad.json")));
        assertEquals(List.of("preprocessing.macroArgumentCount", "preprocessing.invalidTokenPaste",
            "preprocessing.unterminatedMacroInvocation"), DiagnosticCollector.collect(graph).stream().map(d -> d.code()).toList());
        final var tail = ((TranslationUnit) graph.root()).functions().getLast();
        assertEquals("tail", tail.name());
        assertEquals(8, assertInstanceOf(IntegerLiteral.class, returned(tail)).value());
    }

    @Test
    void packagedCliContinuesWithinOnePhysicalOuterArgument() throws Exception {
        Files.writeString(temp.resolve("bounded.cpp"), """
            #define ADD(x,y) x+y
            #define PREFIX ADD(4,
            #define START(x) ADD(x,
            #define WRAP(x) (x)
            #define ARG 4
            #define pARG 16
            #define p4 99
            #define MIX(x,y) x+y+p ## y
            #define OPEN MIX(1,
            #define BOTH(x,y) #x,y
            #define QUOTED BOTH(AR
            #define PASS(x) x
            #define RAW(x) #x
            int first() { return WRAP((PREFIX 6))); }
            int nested() { return WRAP((START(4) 6))); }
            int pasted() { return WRAP((OPEN ARG))) + 8; }
            int use(const char *,int);
            int strings() { return PASS((use(QUOTED G, ARG)))); }
            const char* raw() { return RAW(PREFIX); }
            int tail() { return 9; }
            """);
        final var result = run("--language", "cpp03", "bounded.cpp", "--json", "bounded.json");
        assertEquals(0, result.status(), result.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("bounded.json")));
        assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        assertEquals(List.of(1, 4, 4, 4, 4, 6, 6, 8, 9, 16), graph.treeNodes().stream()
            .filter(IntegerLiteral.class::isInstance).map(IntegerLiteral.class::cast).map(IntegerLiteral::value).sorted().toList());
        assertEquals(List.of("AR G", "PREFIX"), graph.treeNodes().stream()
            .filter(com.kniazkov.cpg.tree.StringLiteral.class::isInstance)
            .map(com.kniazkov.cpg.tree.StringLiteral.class::cast).map(com.kniazkov.cpg.tree.StringLiteral::value).sorted().toList());
        final var first = graph.nodes().stream().filter(com.kniazkov.cpg.tree.cpp.MacroInvocation.class::isInstance)
            .map(com.kniazkov.cpg.tree.cpp.MacroInvocation.class::cast).filter(call -> call.name().equals("ADD")
                && call.fragment().orElseThrow().begin().line() == 14).findFirst().orElseThrow();
        final var args = graph.edges(first).stream().filter(edge -> edge.relation() == Relation.HAS_MACRO_ARGUMENT)
            .map(edge -> edge.node()).sorted(java.util.Comparator.comparingInt(node -> graph.property(node,
                com.kniazkov.cpg.tree.cpp.MacroOrigin.TOKEN_INDEX).orElseThrow())).toList();
        assertEquals(List.of("4", "6"), args.stream().map(arg -> graph.property(arg, Properties.NAME).orElseThrow()).toList());
        assertTrue(args.getFirst().fragment().isEmpty());
        final var piece = graph.edges(args.getLast()).stream().filter(edge -> edge.relation() == Relation.HAS_MACRO_TOKEN)
            .findFirst().orElseThrow().node();
        assertEquals(14, piece.fragment().orElseThrow().begin().line());
        assertTrue(graph.edges(piece).stream().anyMatch(edge -> edge.relation() == Relation.MACRO_ARGUMENT_ORIGIN
            && graph.property(edge.node(), Properties.NAME).orElseThrow().equals("(PREFIX 6)")));
    }

    @Test
    void packagedCliMalformedBoundedListDoesNotBorrowAnotherArgument() throws Exception {
        Files.writeString(temp.resolve("bounded-bad.cpp"), """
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
            """);
        final var result = run("--language", "cpp03", "bounded-bad.cpp", "--json", "bounded-bad.json");
        assertEquals(1, result.status());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("bounded-bad.json")));
        assertEquals(List.of("preprocessing.macroArgumentCount", "preprocessing.invalidTokenPaste",
            "preprocessing.unterminatedMacroInvocation", "preprocessing.unterminatedMacroInvocation"),
            DiagnosticCollector.collect(graph).stream().map(diagnostic -> diagnostic.code()).toList());
        final var tail = ((TranslationUnit) graph.root()).functions().getLast();
        assertEquals("tail", tail.name());
        assertEquals(11, assertInstanceOf(IntegerLiteral.class, returned(tail)).value());
    }

    @Test
    void packagedCliRescansMixedLogicalDirectiveOperands() throws Exception {
        Files.writeString(temp.resolve("foo.h"), "int header() { return 7; }");
        Files.writeString(temp.resolve("directives.cpp"), """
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
            """);
        final var result = run("--language", "cpp03", "directives.cpp", "--json", "directives.json");
        assertEquals(0, result.status(), result.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("directives.json")));
        assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        final var functions = ((TranslationUnit) graph.root()).functions();
        assertEquals(List.of("conditional", "falseBranch", "operators", "header", "line"),
            functions.stream().map(Function::name).toList());
        assertEquals(List.of(1, 2, 3, 7, 42), functions.stream().map(function ->
            assertInstanceOf(IntegerLiteral.class, returned(function)).value()).toList());
        final var line = functions.getLast();
        assertEquals(37, line.fragment().orElseThrow().begin().line());
        final var presumed = com.kniazkov.cpg.graph.PresumedLocations.fragment(graph, line).orElseThrow();
        assertEquals("mapped.cpp", presumed.source().name());
        assertEquals(42, presumed.begin().line());
        final var include = graph.nodes().stream().filter(com.kniazkov.cpg.tree.cpp.DirectiveOccurrence.class::isInstance)
            .map(com.kniazkov.cpg.tree.cpp.DirectiveOccurrence.class::cast).filter(node -> node.name().equals("include")
                && node.range().begin().line() == 33).findFirst().orElseThrow();
        assertEquals("foo.h", graph.property(include,
            com.kniazkov.cpg.tree.cpp.DirectiveOccurrence.RESOLVED_INCLUDE_NAME).orElseThrow());
        assertTrue(graph.edges(include).stream().anyMatch(edge -> edge.relation() == Relation.HAS_MACRO_EXPANSION));
    }

    @Test
    void packagedCliRecoversThreeIncompleteDirectiveOperandsAtLogicalLineEnd() throws Exception {
        Files.writeString(temp.resolve("foo.h"), "int header() { return 7; }");
        Files.writeString(temp.resolve("broken-directives.cpp"), """
            #define ADD(x,y) x+y
            #define PREFIX ADD(4,
            #define STR(x) #x
            #define HEADER STR(foo
            #define CAT(x,y) x ## y
            #define LINE_ARGS CAT(4,
            #if PREFIX 6
            #endif
            #include HEADER.h
            #line LINE_ARGS 2
            #define AFTER 9
            #include HEADER.h)
            #line LINE_ARGS 2)
            int tail() { return AFTER + __LINE__; }
            """);
        final var result = run("--language", "cpp03", "broken-directives.cpp", "--json", "broken-directives.json");
        assertEquals(1, result.status());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("broken-directives.json")));
        final var diagnostics = DiagnosticCollector.collect(graph);
        assertEquals(List.of("preprocessing.invalidCondition", "preprocessing.invalidInclude",
            "preprocessing.invalidLineNumber"), diagnostics.stream().map(diagnostic -> diagnostic.code()).toList());
        assertEquals(List.of(7, 9, 10), diagnostics.stream().map(diagnostic ->
            diagnostic.fragment().orElseThrow().begin().line()).toList());
        final var functions = ((TranslationUnit) graph.root()).functions();
        assertEquals(List.of("header", "tail"), functions.stream().map(Function::name).toList());
        final var addition = assertInstanceOf(Addition.class, returned(functions.getLast()));
        assertEquals(9, assertInstanceOf(IntegerLiteral.class, addition.left()).value());
        assertEquals(42, assertInstanceOf(IntegerLiteral.class, addition.right()).value());
    }

    @Test
    void packagedCliPreservesUnavailableNameAcrossGeneratedTransferAndRescan() throws Exception {
        Files.writeString(temp.resolve("suppression.cpp"), """
            int recur(int x);
            int F(int x);
            #define recur(x) recur(x)
            #define USE recur(7)
            #define F(x) x
            #define ALIAS F(F)
            #define PASS(x) x
            #define TRANSFER PASS(ALIAS)
            #define ALL PASS(F(F))(4)
            #define BARE PASS(F)
            int first() { return USE; }
            int second() { return recur(8); }
            int third() { return ALIAS(2); }
            int fourth() { return TRANSFER(3); }
            int fifth() { return ALL; }
            int sixth() { return BARE(5); }
            int seventh() { return ALIAS(6) + F(9); }
            int eighth() { return F(10); }
            """);
        final var result = run("--language", "cpp03", "suppression.cpp", "--json", "suppression.json");
        assertEquals(0, result.status(), result.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("suppression.json")));
        assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        final var functions = ((TranslationUnit) graph.root()).functions();
        for (int index = 2; index <= 6; index++) {
            final var call = assertInstanceOf(com.kniazkov.cpg.tree.NamedCall.class, returned(functions.get(index)));
            assertEquals(index <= 3 ? "recur" : "F", call.name());
            assertEquals(List.of(7, 8, 2, 3, 4).get(index - 2).intValue(),
                assertInstanceOf(IntegerLiteral.class, call.arguments().getFirst()).value());
            assertTrue(graph.edges(call).stream().anyMatch(edge -> edge.relation() == Relation.CALLS
                && edge.node() == functions.get(call.name().equals("recur") ? 0 : 1)));
        }
        assertEquals(5, assertInstanceOf(IntegerLiteral.class, returned(functions.get(7))).value());
        final var adjacent = assertInstanceOf(Addition.class, returned(functions.get(8)));
        assertEquals("F", assertInstanceOf(com.kniazkov.cpg.tree.NamedCall.class, adjacent.left()).name());
        assertEquals(9, assertInstanceOf(IntegerLiteral.class, adjacent.right()).value());
        assertEquals(10, assertInstanceOf(IntegerLiteral.class, returned(functions.get(9))).value());
        final var expansions = graph.nodes().stream().filter(com.kniazkov.cpg.tree.cpp.MacroOrigin.MacroExpansion.class::isInstance).toList();
        assertEquals(19, expansions.size());
        assertEquals(7, expansions.stream().filter(node -> graph.property(node, Properties.NAME).orElseThrow().equals("F")).count());
        assertEquals(2, expansions.stream().filter(node -> graph.property(node, Properties.NAME).orElseThrow().equals("recur")).count());
    }

    @Test
    void packagedCliStringizesCpp03UcnAndPreservesSpellingSeparatelyFromValue() throws Exception {
        Files.writeString(temp.resolve("tile.h"), "int header() { return 11; }");
        Files.writeString(temp.resolve("stringize.cpp"), """
            #define STR(x) #x
            #define XSTR(x) STR(x)
            #define NARROW "\\u03B1"
            #define WIDE L'\\U000003B2'
            #define GENERATED STR("\\u03B1")
            const char* spacing() { return STR(  alpha   /* gap */ beta  ); }
            const char* narrow() { return STR("\\u03B1"); }
            const char* wide() { return STR(L'\\U000003B2'); }
            const char* character() { return STR('\\\\"'); }
            const char* escapes() { return STR("a\\"b\\\\c"); }
            const char* bare() { return STR(\\u03B1); }
            const char* generated() { return GENERATED; }
            const char* wrapper() { return XSTR(NARROW); }
            const char* wrapperWide() { return XSTR(WIDE); }
            const char* charQuote() { return STR('\\"'); }
            const char* charSlash() { return STR('\\\\'); }
            #include STR(tile.h)
            #line 42 STR(\\u03B1)
            int line() { return __LINE__; }
            """);
        final var result = run("--language", "cpp03", "stringize.cpp", "--json", "stringize.json");
        assertEquals(0, result.status(), result.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("stringize.json")));
        assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        final var functions = ((TranslationUnit) graph.root()).functions();
        final List<String> spellings = List.of(
            "\"alpha beta\"", "\"\\\"\\\\u03B1\\\"\"", "\"L'\\\\U000003B2'\"", "\"'\\\\\\\\\\\"'\"", "\"\\\"a\\\\\\\"b\\\\\\\\c\\\"\"",
            "\"\\u03B1\"", "\"\\\"\\\\u03B1\\\"\"", "\"\\\"\\\\u03B1\\\"\"", "\"L'\\\\U000003B2'\"", "\"'\\\\\\\"'\"", "\"'\\\\\\\\'\"");
        final List<String> values = List.of(
            "alpha beta", "\"\\u03B1\"", "L'\\U000003B2'", "'\\\\\"'", "\"a\\\"b\\\\c\"", "α",
            "\"\\u03B1\"", "\"\\u03B1\"", "L'\\U000003B2'", "'\\\"'", "'\\\\'");
        for (int index = 0; index < values.size(); index++) {
            final var literal = assertInstanceOf(com.kniazkov.cpg.tree.StringLiteral.class, returned(functions.get(index)));
            assertFalse(literal.wide());
            assertTrue(literal.parts().isEmpty());
            assertEquals(values.get(index), literal.value());
            final var emitted = graph.edges(literal).stream().filter(edge -> edge.relation() == Relation.STRING_PART_ORIGIN)
                .findFirst().orElseThrow().node();
            assertEquals(spellings.get(index), graph.property(emitted, Properties.NAME).orElseThrow());
        }
        assertEquals(11, assertInstanceOf(IntegerLiteral.class, returned(functions.get(11))).value());
        final var line = functions.getLast();
        assertEquals(42, assertInstanceOf(IntegerLiteral.class, returned(line)).value());
        assertEquals("α", com.kniazkov.cpg.graph.PresumedLocations.fragment(graph, line).orElseThrow().source().name());
    }

    @Test
    void packagedCliInvalidStringizationReportsOnceAndDoesNotBecomeAHeaderPath() throws Exception {
        Files.writeString(temp.resolve("tile.h"), "int header() { return 11; }");
        Files.writeString(temp.resolve("invalid-stringize.cpp"), """
            #define STR(x) #x
            #define BROKEN STR(\\)
            const char* direct() { return STR(\\); }
            const char* generated() { return BROKEN; }
            #include STR(\\)
            #include BROKEN
            #line 42 STR(\\)
            #include STR(tile.h)
            #line 25
            int tail() { return __LINE__; }
            """);
        final var result = run("--language", "cpp03", "invalid-stringize.cpp", "--json", "invalid-stringize.json");
        assertEquals(1, result.status());
        assertFalse(result.error().contains("includeNotFound"), result.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("invalid-stringize.json")));
        final var diagnostics = DiagnosticCollector.collect(graph);
        assertEquals(List.of("preprocessing.invalidStringization", "preprocessing.invalidStringization",
            "preprocessing.invalidInclude", "preprocessing.invalidInclude", "preprocessing.invalidLineNumber"),
            diagnostics.stream().map(item -> item.code()).toList());
        assertEquals(List.of(3, 4, 5, 6, 7), diagnostics.stream()
            .map(item -> item.fragment().orElseThrow().begin().line()).toList());
        final var functions = ((TranslationUnit) graph.root()).functions();
        assertEquals(List.of("direct", "generated", "header", "tail"), functions.stream().map(Function::name).toList());
        assertEquals(25, assertInstanceOf(IntegerLiteral.class, returned(functions.getLast())).value());
    }

    @Test
    void packagedCliDoesNotRescanGeneratedStringLiteralAsPhysicalSource() throws Exception {
        Files.writeString(temp.resolve("phase.cpp"), """
            #define STR(x) #x
            #define GENERATED STR(??\\
            /)
            const char* direct() { return STR(??\\
            /); }
            const char* generated() { return GENERATED; }
            """);
        final var result = run("--language", "cpp03", "phase.cpp", "--json", "phase.json");
        assertEquals(0, result.status(), result.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("phase.json")));
        assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        final var functions = ((TranslationUnit) graph.root()).functions();
        assertEquals(List.of("direct", "generated"), functions.stream().map(Function::name).toList());
        for (final var function : functions) {
            final var literal = assertInstanceOf(com.kniazkov.cpg.tree.StringLiteral.class, returned(function));
            assertEquals("??/", literal.value());
            final var emitted = graph.edges(literal).stream().filter(edge -> edge.relation() == Relation.STRING_PART_ORIGIN)
                .findFirst().orElseThrow().node();
            assertEquals("\"??/\"", graph.property(emitted, Properties.NAME).orElseThrow());
        }
    }

    private static Expression returned(final Function function) {
        return assertInstanceOf(Return.class, function.body().statements().getFirst()).expression().orElseThrow();
    }
}
