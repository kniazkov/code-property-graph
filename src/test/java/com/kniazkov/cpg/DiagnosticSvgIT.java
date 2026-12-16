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
import com.kniazkov.cpg.tree.*;
import com.kniazkov.cpg.visualization.DotWriter;
import com.kniazkov.cpg.visualization.Graphviz;
import com.kniazkov.cpg.visualization.ViewOptions;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Element;

class DiagnosticSvgIT extends CliTestSupport {
    private static final String RED = "#b42318";
    private static final String AMBER = "#a15c00";

    private SvgDocument erroneous(String file, String... options) throws Exception {
        var cmd = new ArrayList<>(List.of("--language", "cpp03", file, "--json", "partial.json", "--svg", "partial.svg"));
        cmd.addAll(List.of(options));
        var result = run(cmd.toArray(String[]::new));
        assertEquals(1, result.status(), result.error());
        assertTrue(result.error().contains("ERROR"));
        return new SvgDocument(temp.resolve("partial.svg"));
    }

    private static boolean stroke(Element group, String color) {
        return SvgDocument.elements(group, "path").stream().anyMatch(path -> color.equals(path.getAttribute("stroke")));
    }

    private static void marker(Element group, String text, String color) {
        assertTrue(SvgDocument.elements(group, "text").stream().anyMatch(e ->
            e.getTextContent().strip().equals(text) && e.getAttribute("fill").equals(color)), group.getTextContent());
    }

    @Test
    void twoExportsReadOneSnapshotAndKeepItsRecoveryDiagnostic() throws Exception {
        var reads = new AtomicInteger();
        var errors = new ByteArrayOutputStream();
        var svg = temp.resolve("same.svg");
        var json = temp.resolve("same.json");
        String[] args = {"--language", "cpp03", "once.cpp", "--json", json.toString(), "--svg", svg.toString()};
        int status = Main.run(args, new PrintStream(errors), path -> {
            assertEquals(1, reads.incrementAndGet());
            return Optional.of(new StringSource(path, "void once() { int x = 1 + ; }"));
        });
        assertEquals(1, reads.get());
        assertEquals(1, status);
        assertTrue(errors.toString().contains("once.cpp:1:"));
        var graph = GraphDeserializer.deserialize(Files.readString(json)).orElseThrow();
        assertTrue(graph.treeNodes().stream().anyMatch(n -> n instanceof ErrorExpression e && e.code().equals("missingExpression")));
        marker(new SvgDocument(svg).one("errorExpression"), "!", RED);
    }

    @Test
    void exportsRecoveredSyntaxAndOnlyMarksTheMissingOperand() throws Exception {
        var file = CORPUS.resolve("t_5_7_1_002.fail.cpp").toString();
        var doc = erroneous(file);
        assertTrue(stroke(doc.one("errorExpression"), RED));
        marker(doc.one("errorExpression"), "!", RED);
        assertFalse(stroke(doc.one("return"), RED));
        var graph = GraphDeserializer.deserialize(Files.readString(temp.resolve("partial.json"))).orElseThrow();
        var addition = graph.treeNodes().stream().filter(Addition.class::isInstance).map(Addition.class::cast).findFirst().orElseThrow();
        assertEquals("missingExpression", assertInstanceOf(ErrorExpression.class, addition.right()).code());
        assertTrue(graph.treeNodes().stream().anyMatch(n -> n instanceof Return r && r.children("expression").stream()
            .anyMatch(child -> child instanceof Variable v && v.name().equals("value"))));
        var empty = erroneous(file, "--svg-template", "subtrees", "--svg-root-type", "function", "--svg-root-property", "name=absent");
        empty.one("∅");
        assertEquals(1, empty.nodes.size());
    }

    @Test
    void semanticDiagnosticStylesItsOwnAstOccurrenceAndEdge() throws Exception {
        var file = CORPUS.resolve("t_5_7_1_003.fail.cpp").toString();
        var doc = erroneous(file);
        var dereference = doc.one("dereference");
        var report = doc.one("diagnostic", "errorCode: type.invalidDereference");
        assertTrue(stroke(dereference, RED)); marker(dereference, "!", RED);
        assertTrue(stroke(report, RED)); marker(report, "!", RED);
        assertTrue(doc.connects(dereference, report, "HAS_DIAGNOSTIC"));
        assertTrue(doc.edges.stream().anyMatch(e -> SvgDocument.texts(e).contains("HAS_DIAGNOSTIC") && stroke(e, RED)));
        assertFalse(stroke(doc.one("addition"), RED)); assertFalse(stroke(doc.one("value: 2"), RED));
        var graph = GraphDeserializer.deserialize(Files.readString(temp.resolve("partial.json"))).orElseThrow();
        var bad = graph.treeNodes().stream().filter(Dereference.class::isInstance).findFirst().orElseThrow();
        assertTrue(graph.edges(bad).stream().anyMatch(e -> e.relation() == Relation.HAS_DIAGNOSTIC
            && e.node() instanceof Diagnostic d && d.phase() == Diagnostic.Phase.SEMANTIC
            && d.severity() == Diagnostic.Severity.ERROR && d.code().equals("type.invalidDereference")));
        var ast = erroneous(file, "--svg-relations", "none");
        assertTrue(stroke(ast.one("dereference"), RED)); assertTrue(ast.matching("diagnostic").isEmpty());
    }

    @Test
    void twoHiddenErrorsMoveToTheNearestVisibleAncestor() throws Exception {
        Files.writeString(temp.resolve("bad.cpp"), "void f() { if (1) { int a = 1 + ; int b = 1 + *2; } }");
        for (String relations : List.of("none", "HAS_DIAGNOSTIC")) {
            var outline = erroneous("bad.cpp", "--svg-template", "outline", "--svg-relations", relations);
            var block = outline.one("block", " … (+1)");
            marker(block, "!2", RED);
            assertFalse(stroke(block, RED));
        }
        var zero = erroneous("bad.cpp", "--svg-template", "subtrees", "--svg-max-depth", "0");
        assertEquals(1, zero.nodes.size()); marker(zero.one("translationUnit", " … (+1)"), "!2", RED);
        var one = erroneous("bad.cpp", "--svg-template", "subtrees", "--svg-max-depth", "1");
        marker(one.one("function"), "!2", RED);
        assertFalse(SvgDocument.texts(one.one("translationUnit")).stream().anyMatch(t -> t.contains("!")));
    }

    private SvgDocument draw(Graph graph, ViewOptions options) throws Exception {
        var path = temp.resolve("sample.svg");
        Graphviz.writeSvg(DotWriter.render(graph, options), path);
        return new SvgDocument(path);
    }

    private static Diagnostic report(Diagnostic.Severity severity, String code) {
        return new Diagnostic(null, Diagnostic.Phase.SEMANTIC, severity, code, List.of());
    }

    @Test
    void fullAndSelectedDrawingsContainExactlyTheExpectedVerticesAndEdges() throws Exception {
        var left = new IntegerLiteral(null, 1);
        var right = new IntegerLiteral(null, 2);
        var root = new Addition(null, left, right);
        var diagnostic = report(Diagnostic.Severity.WARNING, "sample.warning");
        var graph = Graph.builder().setRoot(root).addEdge(root, diagnostic, Relation.HAS_DIAGNOSTIC)
            .addEdge(left, right, Relation.DFG_READ).addEdge(right, left, Relation.REFERS_TO).create();
        for (Set<Relation> relations : List.of(EnumSet.allOf(Relation.class), Set.of(Relation.HAS_DIAGNOSTIC))) {
            var doc = draw(graph, ViewOptions.full(relations));
            var sum = doc.one("addition");
            var first = doc.one("value: 1");
            var second = doc.one("value: 2");
            assertEquals(4, doc.nodes.size());
            assertTrue(doc.connects(sum, first, "left"));
            assertTrue(doc.connects(sum, second, "right"));
            assertTrue(doc.connects(sum, doc.one("diagnostic"), "HAS_DIAGNOSTIC"));
            boolean data = relations.contains(Relation.DFG_READ);
            assertEquals(data, doc.connects(first, second, "DFG_READ"));
            assertEquals(data, doc.connects(second, first, "REFERS_TO"));
            assertEquals(data ? 5 : 3, doc.edges.size());
        }
    }

    @Test
    void warningAndMixedSeverityKeepPerDiagnosticAndEdgeColors() throws Exception {
        var node = new IntegerLiteral(null, 2);
        var warning = report(Diagnostic.Severity.WARNING, "sample.warning");
        var error = report(Diagnostic.Severity.ERROR, "sample.error");
        var all = ViewOptions.full(EnumSet.allOf(Relation.class));
        var graph = Graph.builder().setRoot(node).addEdge(node, warning, Relation.HAS_DIAGNOSTIC).create();
        var json = temp.resolve("warning.json");
        var svg = temp.resolve("warning.svg");
        var args = new String[]{"--language", "cpp03", "sample.cpp", "--json", json.toString(), "--svg", svg.toString()};
        var errors = new ByteArrayOutputStream();
        assertEquals(0, Main.export(CommandLine.parse(args), graph, new PrintStream(errors)));
        assertTrue(errors.toString().contains("WARNING sample.warning"));
        assertTrue(GraphDeserializer.deserialize(Files.readString(json)).isPresent());
        marker(new SvgDocument(svg).one("integer"), "⚠", AMBER);
        for (var options : List.of(all, ViewOptions.full(Set.of()))) {
            var doc = draw(graph, options);
            assertTrue(stroke(doc.one("integer"), AMBER));
            marker(doc.one("integer"), "⚠", AMBER);
        }
        for (var order : List.of(List.of(warning, error), List.of(error, warning))) {
            var builder = Graph.builder().setRoot(node);
            order.forEach(d -> builder.addEdge(node, d, Relation.HAS_DIAGNOSTIC));
            var doc = draw(builder.create(), all);
            assertTrue(stroke(doc.one("integer"), RED)); marker(doc.one("integer"), "!", RED);
            for (var d : order) {
                String color = d == error ? RED : AMBER;
                var diagnostic = doc.one("errorCode: " + d.code());
                assertTrue(stroke(diagnostic, color));
                marker(diagnostic, d == error ? "!" : "⚠", color);
                assertTrue(doc.edges.stream().anyMatch(e -> SvgDocument.title(e).equals(SvgDocument.title(doc.one("integer"))
                    + "->" + SvgDocument.title(diagnostic)) && stroke(e, color)));
            }
        }
        var syntax = Graph.builder().setRoot(new ErrorStatement(null, "sample.syntax", List.of())).create();
        assertTrue(stroke(draw(syntax, ViewOptions.full(Set.of())).one("errorStatement"), RED));
    }

    @Test
    void foldedCountsAreIndependentAndExcludeInfoAndVisibleReports() throws Exception {
        var nested = new Dereference(null, new IntegerLiteral(null, 2));
        var g = new NamedCall(null, "g", List.of(nested));
        var f = new NamedCall(null, "f", List.of(g));
        var statement = new ExpressionStatement(null, f);
        var block = new Block(null, List.of(statement));
        var builder = Graph.builder().setRoot(block);
        builder.addEdge(nested, report(Diagnostic.Severity.INFO, "hint"), Relation.HAS_DIAGNOSTIC);
        var outline = new ViewOptions(ViewOptions.Template.OUTLINE, Set.of(), null, List.of(), 0);
        var root = new ViewOptions(ViewOptions.Template.SUBTREES, Set.of(), null, List.of(), 0);
        var info = draw(builder.create(), outline);
        assertEquals(List.of("block", " … (+1)"), SvgDocument.texts(info.one("block")));
        for (int i = 0; i < 3; i++) {
            builder.addEdge(i == 0 ? g : nested, report(Diagnostic.Severity.WARNING, "warn" + i), Relation.HAS_DIAGNOSTIC);
        }
        var warnings = draw(builder.create(), outline);
        marker(warnings.one("block"), "⚠3", AMBER);
        assertFalse(warnings.one("block").getTextContent().contains("!"));
        var calls = new ViewOptions(ViewOptions.Template.SUBTREES, Set.of(), CallType.INSTANCE, List.of(), 0);
        var visible = draw(builder.create(), calls);
        marker(visible.one("name: g"), "⚠", AMBER);
        marker(visible.one("name: g"), "⚠2", AMBER);
        assertFalse(visible.one("name: f").getTextContent().contains("⚠"));
        builder.addEdge(nested, report(Diagnostic.Severity.ERROR, "bad1"), Relation.HAS_DIAGNOSTIC);
        var single = draw(builder.create(), calls);
        marker(single.one("name: g"), "!1", RED);
        assertFalse(single.one("name: f").getTextContent().contains("!"));
        var expanded = draw(builder.create(), new ViewOptions(ViewOptions.Template.SUBTREES, Set.of(), CallType.INSTANCE, List.of(), 1));
        marker(expanded.one("dereference"), "!", RED);
        assertFalse(expanded.one("name: g").getTextContent().contains("!"));
        builder.addEdge(nested, report(Diagnostic.Severity.ERROR, "bad2"), Relation.HAS_DIAGNOSTIC);
        for (var options : List.of(outline, root)) {
            var doc = draw(builder.create(), options);
            var label = doc.one("block", " … (+1)");
            marker(label, "!2", RED); marker(label, "⚠3", AMBER);
            assertTrue(label.getTextContent().indexOf("!2") < label.getTextContent().indexOf("⚠3"));
        }
    }
}
