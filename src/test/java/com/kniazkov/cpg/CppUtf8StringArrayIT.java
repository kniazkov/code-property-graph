/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.graph.CppTargetModels;
import com.kniazkov.cpg.parser.cpp.CppNarrowStringEncoding;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.Grouping;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringLiteral;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.Sizeof;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppUtf8StringArrayIT extends CliTestSupport {
    @Test
    void packagedCliSelectsProfileAndPreservesExactBytes() throws Exception {
        Files.copy(Path.of("src/test/resources/fixtures/cpp/03/declarators/utf8-string-array.cpp"), temp.resolve("utf8.cpp"));
        for (final String encoding : List.of("single-code", "utf8")) {
            final var result = run("--language", "cpp03", "--cpp-narrow-string-encoding", encoding,
                "utf8.cpp", "--json", encoding + ".json");
            assertEquals(0, result.status(), result.error());
            final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve(encoding + ".json")));
            final var root = assertInstanceOf(TranslationUnit.class, graph.root());
            final boolean multibyte = encoding.equals("utf8");
            assertEquals(multibyte ? CppNarrowStringEncoding.UTF8 : CppNarrowStringEncoding.SINGLE_CODE,
                CppTargetModels.forUnit(graph, root).narrowStringEncoding());
            final var sum = assertInstanceOf(Addition.class, ((Return) root.functions().getFirst().body().statements()
                .getFirst()).expression().orElseThrow());
            final var left = assertInstanceOf(Sizeof.class, sum.left());
            final var literal = assertInstanceOf(StringLiteral.class, ((Grouping) left.expression().orElseThrow()).expression());
            assertEquals((multibyte ? List.of(195,169,0) : List.of(233,0)).stream().map(BigInteger::valueOf).toList(),
                literal.executionCodes().orElseThrow());
            assertEquals(BigInteger.valueOf(multibyte ? 7 : 6), graph.property(sum, Properties.UNSIGNED_CONSTANT_VALUE).orElseThrow());
        }
        final var invalid = run("--language", "cpp03", "--cpp-narrow-string-encoding", "unknown",
            "utf8.cpp", "--json", "invalid.json");
        assertNotEquals(0, invalid.status());
        assertFalse(Files.exists(temp.resolve("invalid.json")));
    }
}
