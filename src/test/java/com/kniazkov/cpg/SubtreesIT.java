/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.ComputedType;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class SubtreesIT extends CliTestSupport {
    private SvgDocument view(String source, String template, String... options) throws Exception {
        var args = new ArrayList<>(List.of("--language", "cpp03", source, "--svg", "view.svg", "--svg-template", template));
        args.addAll(List.of(options));
        var result = run(args.toArray(String[]::new));
        assertEquals(new Result(0, ""), result);
        return new SvgDocument(temp.resolve("view.svg"));
    }

    private String source(String text) throws Exception {
        Files.writeString(temp.resolve("input.cpp"), text);
        return "input.cpp";
    }

    @Test
    void outlineKeepsInitializersAndCountsOnlyImmediateStatements() throws Exception {
        var doc = view(COUNTER.toString(), "outline", "--svg-relations", "none", "--json", "full.json");
        var constructor = doc.one("constructor");
        var initializer = doc.one("memberInitializer");
        assertTrue(doc.connects(constructor, initializer, "initializer"));
        assertTrue(doc.connects(initializer, doc.one("identifier", "name: value"), "identifier"));
        assertTrue(doc.connects(initializer, doc.one("integer", "value: 0"), "argument"));
        assertEquals(4, doc.matching("block").size());
        var empty = doc.matching("block").stream().filter(n -> SvgDocument.texts(n).size() == 1).findFirst().orElseThrow();
        assertTrue(doc.connects(constructor, empty, "body"));
        assertTrue(doc.connects(doc.one("function", "name: main"), doc.one("block", " … (+3)"), "body"));
        for (String name : List.of("add", "get")) {
            assertTrue(doc.matching("block", " … (+1)").stream().anyMatch(b -> doc.connects(doc.one("name: " + name), b, "body")));
        }
        assertTrue(doc.matching("if").isEmpty());
        assertTrue(GraphDeserializer.deserialize(Files.readString(temp.resolve("full.json"))).orElseThrow()
            .treeNodes().stream().anyMatch(n -> n.type().name().equals("if")));
        var declarations = view(source("void declared(); void empty() {}"), "outline", "--svg-relations", "none");
        assertFalse(declarations.connects(declarations.one("name: declared"), declarations.one("block"), "body"));
        assertTrue(declarations.connects(declarations.one("name: empty"), declarations.one("block"), "body"));
    }

    @Test
    void subtreeBoundariesApplyToBothEndsOfEveryRelation() throws Exception {
        var main = view(COUNTER.toString(), "subtrees", "--svg-root-type", "function", "--svg-root-property", "name=main",
            "--svg-relations", "CALLS", "--json", "counter.json");
        main.one("memberCall", "name: add");
        assertTrue(main.matching("function", "name: add").isEmpty());
        assertFalse(main.edges.stream().anyMatch(e -> SvgDocument.hasEdgeLabel(e, "CALLS")));
        var json = GraphDeserializer.deserialize(Files.readString(temp.resolve("counter.json"))).orElseThrow();
        assertTrue(json.nodes().stream().flatMap(n -> json.edges(n).stream()).anyMatch(e -> e.relation() == Relation.CALLS));
        var add = view(COUNTER.toString(), "subtrees", "--svg-root-type", "function", "--svg-root-property", "name=add",
            "--svg-relations", "none");
        add.one("if");
        add.one("additionAssignment");
        add.one("parameter", "name: n");
        assertEquals(1, add.matching("function").size());
    }

    @Test
    void noCriteriaStartsOnlyAtTranslationUnitAndEmptyResultsHaveOneVertex() throws Exception {
        var input = source("int main() { return 7; }");
        for (var depth : List.of("0", "2")) {
            var doc = view(input, "subtrees", "--svg-max-depth", depth, "--svg-relations", "none");
            assertEquals(depth.equals("0") ? 1 : 4, doc.nodes.size());
            assertEquals(doc.nodes.size() - 1, doc.edges.size());
            doc.one("translationUnit");
            if (depth.equals("2")) {
                final var function = doc.one("function");
                assertTrue(doc.connects(doc.one("translationUnit"), function, "declaration"));
                assertTrue(doc.connects(function, doc.one("block"), "body"));
                // The recursive header is the direct child. The actual suffix
                // must be exactly one depth deeper, not duplicated at both levels.
                assertTrue(doc.connects(function, doc.one("parameterDeclarator", " … (+1)"), "declarator"));
                assertTrue(doc.matching("functionSuffix").isEmpty());
                assertTrue(doc.matching("return").isEmpty());
            }
        }
        final var three = view(input, "subtrees", "--svg-max-depth", "3", "--svg-relations", "none",
            "--json", "recursive.json");
        assertEquals(6, three.nodes.size());
        assertEquals(5, three.edges.size());
        final var header = three.one("parameterDeclarator");
        final var clause = three.one("functionSuffix");
        assertTrue(three.connects(three.one("function"), header, "declarator"));
        assertTrue(three.connects(header, clause, "declaratorSuffix"));
        assertFalse(three.connects(three.one("function"), clause, "functionSuffix"));
        assertTrue(three.connects(three.one("block"), three.one("return", " … (+1)"), "statement"));
        assertTrue(three.matching("value: 7").isEmpty());
        final var graph = GraphDeserializer.deserialize(Files.readString(temp.resolve("recursive.json"))).orElseThrow();
        final var function = assertInstanceOf(TranslationUnit.class, graph.root()).functions().getFirst();
        final var shape = function.declarator().orElseThrow();
        assertSame(function, graph.parent(shape).orElseThrow());
        assertSame(shape, graph.parent(function.suffix().orElseThrow()).orElseThrow());
        final var resultTypes = graph.edges(function).stream().filter(edge -> edge.relation() == Relation.HAS_TYPE).toList();
        assertEquals(1, resultTypes.size());
        assertEquals(ComputedType.Kind.INT, assertInstanceOf(ComputedType.class, resultTypes.getFirst().node()).kind());

        var whole = view(input, "subtrees", "--svg-relations", "none");
        whole.one("return"); whole.one("value: 7");
        var absent = view(input, "subtrees", "--svg-root-type", "function", "--svg-root-property", "name=absent",
            "--svg-max-depth", "0", "--json", "original.json");
        absent.one("∅");
        assertEquals(1, absent.nodes.size());
        assertEquals(0, absent.edges.size());
        assertTrue(Files.readString(temp.resolve("original.json")).contains("main"));
        String empty = source("");
        for (String template : List.of("subtrees", "full")) {
            var doc = view(empty, template, "--svg-relations", "none");
            doc.one("translationUnit");
            assertEquals(1, doc.nodes.size());
        }
        view(empty, "subtrees", "--svg-root-type", "call").one("∅");
    }

    @Test
    void overlappingMatchesRestartDepthAndRecomputeChildCountsAfterUnion() throws Exception {
        String input = source("void run() { f(a + b, c, d, g()); }");
        var zero = view(input, "subtrees", "--svg-root-type", "call", "--svg-max-depth", "0", "--svg-relations", "none");
        assertEquals(2, zero.nodes.size());
        assertEquals(1, zero.edges.size());
        assertTrue(zero.connects(zero.one("name: f", " … (+3)"), zero.one("name: g"), "argument"));
        var one = view(input, "subtrees", "--svg-root-type", "call", "--svg-max-depth", "1", "--svg-relations", "none");
        one.one("addition", " … (+2)");
        assertFalse(SvgDocument.texts(one.one("name: f")).stream().anyMatch(t -> t.contains("…")));
        input = source("void run() { f(1 + g(x + y)); }");
        var expected = List.of(2, 4, 7);
        for (int i = 0; i <= 2; i++) {
            var doc = view(input, "subtrees", "--svg-root-type", "call", "--svg-max-depth", String.valueOf(i), "--svg-relations", "none");
            assertEquals(expected.get(i), doc.nodes.size());
            assertEquals(i == 0 ? 0 : doc.nodes.size() - 1, doc.edges.size());
        }
        assertEquals(7, view(input, "subtrees", "--svg-root-type", "call", "--svg-max-depth", "9999999999").nodes.size());
    }

    @Test
    void propertiesMatchAcrossTypesAndConjoinWithConcreteOrAbstractType() throws Exception {
        String box = source("class Box { public: void add() {} void run() { Box obj; add(); obj.add(); } };");
        var any = view(box, "subtrees", "--svg-root-property", "name=add", "--svg-max-depth", "0", "--svg-relations", "none");
        assertEquals(Set.of("function", "namedCall", "memberCall"), any.nodes.stream()
            .map(n -> SvgDocument.texts(n).getFirst()).collect(Collectors.toSet()));
        var one = view(box, "subtrees", "--svg-root-property", "name=add", "--svg-root-property", "access=.", "--svg-max-depth", "0");
        assertEquals(1, one.nodes.size()); one.one("memberCall");
        view(box, "subtrees", "--svg-root-property", "name=absent").one("∅");
        var overloads = source("void add(int n) {} int add() { return 0; } void reset() {}");
        var match = view(overloads, "subtrees", "--svg-root-type", "function", "--svg-root-property", "name=add",
            "--svg-root-property", "returnType=void", "--svg-max-depth", "0");
        assertEquals(1, match.nodes.size()); match.one("returnType: void", "name: add");
        var two = source("class A { void add() {} }; class B { void add() {} };");
        assertEquals(2, view(two, "subtrees", "--svg-root-type", "function", "--svg-root-property", "name=add",
            "--svg-max-depth", "0").nodes.size());
        var calls = source("void run() { f(x); object.f(x); (*fp)(x); }");
        var all = view(calls, "subtrees", "--svg-root-type", "call", "--svg-max-depth", "0");
        assertEquals(3, all.nodes.size()); all.one("namedCall"); all.one("memberCall"); all.one("expressionCall");
        assertEquals(1, view(calls, "subtrees", "--svg-root-type", "namedCall", "--svg-max-depth", "0").nodes.size());
    }

    @Test
    void invalidOptionsAreDiagnosedBeforeReadingOrWriting() throws Exception {
        for (var options : List.of(List.of("subtrees", "--svg-max-depth"), List.of("subtrees", "--svg-max-depth", "-1"),
            List.of("subtrees", "--svg-max-depth", "1.5"), List.of("full", "--svg-max-depth", "1"),
            List.of("outline", "--svg-max-depth", "1"), List.of("subtrees", "--svg-root-type", "functoin"))) {
            var cmd = new ArrayList<>(List.of("--language", "cpp03", "missing.cpp", "--svg", "never.svg",
                "--json", "never.json", "--svg-template"));
            cmd.addAll(options);
            var result = run(cmd.toArray(String[]::new));
            assertNotEquals(0, result.status());
            assertTrue(result.error().contains(options.get(1)), result.error());
            if (options.contains("functoin")) { assertTrue(result.error().contains("functoin")); }
            assertFalse(Files.exists(temp.resolve("never.svg")));
            assertFalse(Files.exists(temp.resolve("never.json")));
        }
    }
}
