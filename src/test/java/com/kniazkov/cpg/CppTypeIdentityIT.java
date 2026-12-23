/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.analysis.DiagnosticMessages;
import com.kniazkov.cpg.graph.CppTargetModels;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.cpp.CppTargetDataModel;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Dereference;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

class CppTypeIdentityIT extends CliTestSupport {

    @Test
    void packagedCliRetainsCanonicalIntInBothProfiles() throws Exception {
        Files.copy(Path.of("src/test/resources/fixtures/cpp/03/contracts/TypeIdentity.cpp"), temp.resolve("TypeIdentity.cpp"));
        ComputedType previous = null;
        for (final String profile : List.of("ilp32", "lp64")) {
            final var result = run("--language", "cpp03", "TypeIdentity.cpp", "--cpp-data-model", profile,
                "--json", profile + ".json");
            assertEquals(0, result.status(), result.error());
            assertTrue(result.error().isEmpty());
            final Graph graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve(profile + ".json")));
            final var unit = assertInstanceOf(TranslationUnit.class, graph.root());
            assertEquals(profile.equals("ilp32") ? CppTargetDataModel.ILP32 : CppTargetDataModel.LP64,
                CppTargetModels.forUnit(graph, unit));
            final var function = unit.functions().getFirst();
            final var use = assertInstanceOf(Return.class, function.body().statements().getLast()).expression().orElseThrow();
            final var integer = type(graph, function);
            assertEquals(ComputedType.Kind.INT, integer.kind());
            assertSame(integer, type(graph, function.parameters().getFirst()));
            assertSame(integer, type(graph, function.parameters().getLast()));
            assertSame(integer, type(graph, use));
            assertNotSame(previous, integer);
            previous = integer;
        }
    }

    @Test
    void packagedCliSharesTypesEvenWhenReportingAnInvalidDereference() throws Exception {
        Files.writeString(temp.resolve("combined.cpp"), "int f(int x) { return x; }\nint g() { return *42; }\n");
        for (final String profile : List.of("ilp32", "lp64")) {
            final var result = run("--language", "cpp03", "combined.cpp", "--cpp-data-model", profile,
                "--json", profile + "-invalid.json");
            assertEquals(1, result.status(), result.error());
            assertEquals("combined.cpp:2:18: ERROR type.invalidDereference INT", result.error().strip());
            final Graph graph = GraphDeserializer.deserializeOrThrow(
                Files.readString(temp.resolve(profile + "-invalid.json")));
            final var unit = assertInstanceOf(TranslationUnit.class, graph.root());
            final var valid = unit.functions().getFirst();
            final var invalid = unit.functions().getLast();
            final var use = assertInstanceOf(Return.class, valid.body().statements().getLast()).expression().orElseThrow();
            final var bad = assertInstanceOf(Dereference.class,
                assertInstanceOf(Return.class, invalid.body().statements().getLast()).expression().orElseThrow());
            final var integer = type(graph, valid);
            assertSame(integer, type(graph, use));
            assertSame(integer, type(graph, valid.parameters().getFirst()));
            assertSame(integer, type(graph, bad.operand()));
            assertTrue(graph.edges(bad).stream().noneMatch(edge -> edge.relation() == Relation.HAS_TYPE));
            final var findings = DiagnosticCollector.findings(graph);
            assertEquals(1, findings.size());
            assertEquals(List.of(bad), findings.getFirst().anchors());
            final var report = findings.getFirst().diagnostic();
            assertEquals("Cannot dereference an operand of type INT",
                DiagnosticMessages.forLocale(Locale.ENGLISH).format(report));
            assertEquals("Нельзя разыменовать операнд типа INT",
                DiagnosticMessages.forLocale(Locale.forLanguageTag("ru")).format(report));
        }
    }

    private static ComputedType type(final Graph graph, final Node node) {
        final var edges = graph.edges(node).stream().filter(edge -> edge.relation() == Relation.HAS_TYPE).toList();
        assertEquals(1, edges.size());
        return assertInstanceOf(ComputedType.class, edges.getFirst().node());
    }
}
