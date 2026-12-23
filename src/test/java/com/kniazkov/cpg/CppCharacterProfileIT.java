/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.analysis.CppIntegralType;
import com.kniazkov.cpg.analysis.CppIntegralType.Signedness;
import com.kniazkov.cpg.graph.CppTargetModels;
import com.kniazkov.cpg.parser.cpp.CppExecutionEncoding;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.StringLiteral;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppCharacterProfileIT extends CliTestSupport {

    @Test
    void packagedCliSelectsAndSerializesTheExactCharacterProfile() throws Exception {
        Files.copy(Path.of("src/test/resources/fixtures/cpp/03/contracts/CharacterProfile.cpp"),
            temp.resolve("CharacterProfile.cpp"));
        for (final String profile : List.of("ascii-wchar16", "latin1-wchar32")) {
            final var output = profile + ".json";
            final var result = run("--language", "cpp03", "CharacterProfile.cpp", "--cpp-data-model", "lp64",
                "--cpp-character-profile", profile, "--cpp-plain-char", "unsigned", "--json", output);
            assertEquals(0, result.status(), result.error());
            final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve(output)));
            final var literal = graph.treeNodes().stream().filter(StringLiteral.class::isInstance)
                .map(StringLiteral.class::cast).findFirst().orElseThrow();
            assertEquals("A", literal.value());
            final var model = CppTargetModels.forNode(graph, literal).orElseThrow();
            final boolean wide16 = profile.endsWith("16");
            assertEquals(wide16 ? 16 : 32, CppIntegralType.WCHAR_T.layout(model).orElseThrow().bits());
            assertEquals(wide16 ? CppExecutionEncoding.ASCII : CppExecutionEncoding.LATIN1,
                model.characterProfile().narrow());
            assertEquals(Signedness.UNSIGNED, CppIntegralType.CHAR.layout(model).orElseThrow().signedness());
            assertEquals(List.of(65), model.characterProfile().codes(literal.value(), literal.wide()));
            assertEquals(wide16, graph.property(graph.root(), Properties.CPP_WIDE_ENCODING).isPresent());
        }
        final var invalid = run("--language", "cpp03", "missing.cpp", "--cpp-character-profile", "unsupported",
            "--json", "invalid.json");
        assertEquals(2, invalid.status());
        assertEquals("cpg: --cpp-character-profile requires latin1-wchar16, latin1-wchar32, ascii-wchar16 or ascii-wchar32",
            invalid.error().strip());
        assertFalse(Files.exists(temp.resolve("invalid.json")));
        final var badSign = run("--language", "cpp03", "missing.cpp", "--cpp-plain-char", "unsupported",
            "--json", "invalid-sign.json");
        assertEquals(2, badSign.status());
        assertEquals("cpg: --cpp-plain-char requires signed or unsigned", badSign.error().strip());
        assertFalse(Files.exists(temp.resolve("invalid-sign.json")));
    }
}
