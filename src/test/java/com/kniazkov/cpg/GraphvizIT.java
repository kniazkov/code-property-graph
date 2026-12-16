/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.MemberCall;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Property;
import com.kniazkov.cpg.visualization.DotWriter;
import com.kniazkov.cpg.visualization.Graphviz;
import com.kniazkov.cpg.visualization.ViewOptions;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class GraphvizIT extends CliTestSupport {
    @Test
    void fullAstAndSelectedRelationsUseTheSameNodesAsJson() throws Exception {
        Files.writeString(temp.resolve("input.cpp"), "void f() {} void g() { f(); }");
        Result result = run("--language", "cpp03", "input.cpp", "--svg", "full.svg", "--json", "full.json");
        assertEquals(new Result(0, ""), result);
        var graph = GraphDeserializer.deserialize(Files.readString(temp.resolve("full.json"))).orElseThrow();
        var full = new SvgDocument(temp.resolve("full.svg"));
        assertEquals(graph.nodes().size(), full.nodes.size());
        assertTrue(full.connects(full.one("namedCall", "name: f"), full.one("function", "name: f"), "CALLS"));
        assertEquals(0, run("--language", "cpp03", "input.cpp", "--svg", "ast.svg", "--svg-relations", "none").status());
        var ast = new SvgDocument(temp.resolve("ast.svg"));
        assertEquals(graph.treeNodes().size(), ast.nodes.size());
        assertEquals(ast.nodes.size() - 1, ast.edges.size());
        assertEquals(0, run("--language", "cpp03", "input.cpp", "--svg", "types.svg", "--svg-relations", "HAS_TYPE").status());
        var types = new SvgDocument(temp.resolve("types.svg"));
        assertTrue(types.nodes.size() > ast.nodes.size());
        assertTrue(types.edges.stream().anyMatch(e -> SvgDocument.texts(e).contains("HAS_TYPE")));
        assertFalse(types.edges.stream().anyMatch(e -> SvgDocument.texts(e).contains("CALLS")));
    }

    @Test
    void drawsSerifLabelsAndThinStrokesIncludingOnDiagnostics() throws Exception {
        var fixture = CORPUS.resolve("t_5_7_1_003.fail.cpp");
        assertEquals(1, run("--language", "cpp03", fixture.toString(), "--svg", "error.svg").status());
        var svg = new SvgDocument(temp.resolve("error.svg"));
        for (var group : Stream.concat(svg.nodes.stream(), svg.edges.stream()).toList()) {
            for (var label : SvgDocument.elements(group, "text")) {
                assertTrue(label.getAttribute("font-family").contains("Times New Roman"));
                assertTrue(label.getAttribute("font-family").contains("serif"));
                assertEquals("middle", label.getAttribute("text-anchor"));
            }
            var stroke = SvgDocument.elements(group, "path").getFirst();
            assertEquals(0.65, Double.parseDouble(stroke.getAttribute("stroke-width")));
        }
        for (var edge : svg.edges) {
            var arrowhead = SvgDocument.elements(edge, "polygon").getFirst();
            assertEquals(0.65, Double.parseDouble(arrowhead.getAttribute("stroke-width")));
        }
    }

    @Test
    void onlyPropertyValuesAreBlue() throws Exception {
        var call = new NamedCall(null, "add", List.of());
        var graph = Graph.builder().setRoot(call)
            .addProperty(call, new Property<>("alias<&>", String.class), "first<&>\nsecond: x=y")
            .addProperty(call, new Property<>("empty", String.class), "")
            .addProperty(call, new Property<>("rank", Integer.class), 7).create();
        var output = temp.resolve("properties.svg");
        Graphviz.writeSvg(DotWriter.render(graph, Set.of()), output);

        var node = new SvgDocument(output).one("namedCall", "name: add", "rank: 7");
        var text = SvgDocument.runs(node);
        assertEquals(List.of("namedCall", "alias<&>: ", "first<&>", "second: x=y", "empty: ", "name: ", "add", "rank: ", "7"),
            SvgDocument.texts(node));
        var values = Set.of("first<&>", "second: x=y", "add", "7");
        for (var run : text) {
            String fill = run.getAttribute("fill");
            if (values.contains(run.getTextContent())) {
                assertEquals("#1d4ed8", fill);
            } else {
                assertTrue(Set.of("", "black", "#000000").contains(fill), run.getTextContent());
            }
        }
    }

    @Test
    void coloredRunsFlowTogetherAtTheCenterOfRoundedAndFoldedNodes() throws Exception {
        var leaf = new NamedCall(null, "add", List.of());
        var folded = new NamedCall(null, "add", List.of(leaf));
        var rootOnly = new ViewOptions(ViewOptions.Template.SUBTREES, Set.of(), null, List.of(), 0);
        for (var root : List.of(leaf, folded)) {
            var graph = Graph.builder().setRoot(root).create();
            var output = temp.resolve("label.svg");
            Graphviz.writeSvg(DotWriter.render(graph, rootOnly), output);
            var node = new SvgDocument(output).one("namedCall", "name: add");
            // A single visible node has the same horizontal center as Graphviz's background rectangle.
            var background = SvgDocument.elements(node.getOwnerDocument().getDocumentElement(), "polygon").getFirst();
            var xs = Arrays.stream(background.getAttribute("points").strip().split("\\s+"))
                .mapToDouble(point -> Double.parseDouble(point.substring(0, point.indexOf(',')))).summaryStatistics();
            double center = (xs.getMin() + xs.getMax()) / 2;
            for (var line : SvgDocument.elements(node, "text")) {
                assertEquals("middle", line.getAttribute("text-anchor"));
                assertEquals(center, Double.parseDouble(line.getAttribute("x")), 0.01);
                assertEquals("spacingAndGlyphs", line.getAttribute("lengthAdjust"));
                double width = Double.parseDouble(line.getAttribute("textLength"));
                assertTrue(width > 0 && width < xs.getMax() - xs.getMin());
            }
            var name = SvgDocument.elements(node, "text").stream()
                .filter(line -> "name: add".equals(line.getTextContent())).findFirst().orElseThrow();
            assertEquals("preserve", name.getAttribute("xml:space"));
            assertEquals(2, SvgDocument.elements(name, "tspan").size());
            for (var span : SvgDocument.elements(node, "tspan")) {
                assertFalse(span.hasAttribute("x") || span.hasAttribute("dx"));
                assertFalse(span.hasAttribute("y") || span.hasAttribute("dy"));
            }
        }
    }

    @Test
    void unavailableDotDoesNotAffectParsingOrIndependentJson() throws Exception {
        var empty = Files.createDirectory(temp.resolve("empty-path")).toString();
        var file = COUNTER.toString();
        assertEquals(0, launch(empty, "--language", "cpp03", file).status());
        assertEquals(0, launch(empty, "--language", "cpp03", file, "--json", "only.json").status());
        var jsonOnly = GraphDeserializer.deserialize(Files.readString(temp.resolve("only.json"))).orElseThrow();
        assertTrue(jsonOnly.treeNodes().stream().filter(n -> n instanceof MemberCall call && call.name().equals("add"))
            .flatMap(n -> jsonOnly.edges(n).stream()).anyMatch(e -> e.relation() == Relation.CALLS
                && e.node() instanceof Function f && f.name().equals("add")));
        var svgOnly = launch(empty, "--language", "cpp03", file, "--svg", "missing.svg");
        assertNotEquals(0, svgOnly.status());
        assertTrue(svgOnly.error().contains("dot"));
        assertFalse(Files.exists(temp.resolve("missing.svg")));
        for (var order : List.of(List.of("--json", "both.json", "--svg", "missing.svg"),
                List.of("--svg", "missing.svg", "--json", "both.json"))) {
            var args = new java.util.ArrayList<>(List.of("--language", "cpp03", file));
            args.addAll(order);
            var result = launch(empty, args.toArray(String[]::new));
            assertNotEquals(0, result.status());
            assertTrue(result.error().contains("dot"));
            var graph = GraphDeserializer.deserialize(Files.readString(temp.resolve("both.json"))).orElseThrow();
            assertTrue(graph.nodes().stream().flatMap(n -> graph.edges(n).stream()).anyMatch(e -> e.relation() == Relation.CALLS));
            assertFalse(Files.exists(temp.resolve("missing.svg")));
            Files.delete(temp.resolve("both.json"));
        }
    }
}
