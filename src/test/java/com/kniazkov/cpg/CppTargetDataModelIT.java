/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.CppTargetModels;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.cpp.CppTargetDataModel;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppTargetDataModelIT extends CliTestSupport {

    @Test
    void packagedCliSelectsProfileAndReadsHistoricalDefault() throws Exception {
        Files.copy(Path.of("src/test/resources/fixtures/cpp/03/contracts/TargetModel.cpp"), temp.resolve("TargetModel.cpp"));
        for (final String profile : List.of("default", "ilp32", "lp64")) {
            final String output = profile + ".json";
            final var result = profile.equals("default")
                ? run("--language", "cpp03", "TargetModel.cpp", "--json", output)
                : run("--language", "cpp03", "TargetModel.cpp", "--cpp-data-model", profile, "--json", output);
            assertEquals(0, result.status(), result.error());
            assertTrue(result.error().isEmpty());
            final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve(output)));
            final var unit = assertInstanceOf(TranslationUnit.class, graph.root());
            final var model = CppTargetModels.forUnit(graph, unit);
            assertEquals(profile.equals("ilp32") ? CppTargetDataModel.ILP32 : CppTargetDataModel.LP64, model);
            assertEquals(32, model.intBits());
            assertEquals(profile.equals("ilp32") ? 32 : 64, model.longBits());
            assertEquals(profile.equals("ilp32") ? 32 : 64, model.pointerBits());
            assertEquals(profile.equals("ilp32"), graph.property(unit, Properties.CPP_INT_BITS).isPresent());
            final var f = unit.functions().getFirst();
            final var reference = assertInstanceOf(Return.class, f.body().statements().getLast()).expression().orElseThrow();
            assertTrue(graph.edges(reference).stream().anyMatch(edge ->
                edge.relation() == Relation.REFERS_TO && edge.node() == f.parameters().getFirst()));
            assertTrue(graph.edges(reference).stream().anyMatch(edge -> edge.relation() == Relation.HAS_TYPE
                && edge.node() instanceof ComputedType type && type.kind() == ComputedType.Kind.INT));
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        }
        final var invalid = run("--language", "cpp03", "TargetModel.cpp", "--cpp-data-model", "invalid",
            "--json", "invalid.json");
        assertEquals(2, invalid.status());
        assertEquals("cpg: --cpp-data-model requires ilp32 or lp64", invalid.error().strip());
        assertFalse(Files.exists(temp.resolve("invalid.json")));
    }
}
