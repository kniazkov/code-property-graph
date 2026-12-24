/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Grouping;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringLiteral;
import com.kniazkov.cpg.tree.Subscript;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.Sizeof;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppStringArrayIT extends CliTestSupport {
    @Test
    void packagedCliSerializesLiteralStorageAndArraySizes() throws Exception {
        Files.copy(Path.of("src/test/resources/fixtures/cpp/03/declarators/string-array.cpp"), temp.resolve("string.cpp"));
        final var result = run("--language", "cpp03", "string.cpp", "--json", "string.json");
        assertEquals(0, result.status(), result.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("string.json")));
        final var sum = assertInstanceOf(Addition.class, assertInstanceOf(Return.class,
            ((TranslationUnit) graph.root()).functions().getFirst().body().statements().getFirst()).expression().orElseThrow());
        assertEquals(BigInteger.valueOf(12), graph.property(sum, Properties.UNSIGNED_CONSTANT_VALUE).orElseThrow());
        for (final var operand : List.of(sum.left(), sum.right())) {
            final var literal = assertInstanceOf(StringLiteral.class, ((Grouping) ((Sizeof) operand).expression().orElseThrow()).expression());
            final var type = assertInstanceOf(ComputedType.class, graph.edges(literal).stream()
                .filter(edge -> edge.relation() == Relation.HAS_TYPE).findFirst().orElseThrow().node());
            assertEquals(BigInteger.valueOf(literal.executionCodes().orElseThrow().size()), type.arrayBound().orElseThrow());
            assertEquals(BigInteger.ZERO, literal.executionCodes().orElseThrow().getLast());
        }
        Files.writeString(temp.resolve("index.cpp"), "int f(){ return \"abc\"[3]; }");
        final var index = run("--language", "cpp03", "index.cpp", "--json", "index.json");
        assertEquals(0, index.status(), index.error());
        final var indexed = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("index.json")));
        final var subscript = assertInstanceOf(Subscript.class, ((Return) ((TranslationUnit) indexed.root())
            .functions().getFirst().body().statements().getFirst()).expression().orElseThrow());
        assertEquals(BigInteger.ZERO, indexed.property(subscript, Properties.STRING_ELEMENT_CODE).orElseThrow());
    }
}
