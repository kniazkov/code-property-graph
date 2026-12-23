/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.ErrorExpression;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppIntegerFormsIT extends CliTestSupport {
    @Test
    void packagedCliPreservesBasesSuffixesAndWholeMalformedTokenRecovery() throws Exception {
        Files.copy(Path.of("src/test/resources/fixtures/cpp/03/literals/integer-forms.cpp"),
            temp.resolve("forms.cpp"));
        final var valid = run("--language", "cpp03", "forms.cpp", "--json", "forms.json");
        assertEquals(0, valid.status(), valid.error());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("forms.json")));
        assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        final var unit = assertInstanceOf(TranslationUnit.class, graph.root());
        final var sum = assertInstanceOf(Addition.class, assertInstanceOf(Return.class,
            unit.functions().getFirst().body().statements().getFirst()).expression().orElseThrow());
        final var prefix = assertInstanceOf(Addition.class, sum.left());
        final var literals = List.of(assertInstanceOf(IntegerLiteral.class, prefix.left()),
            assertInstanceOf(IntegerLiteral.class, prefix.right()), assertInstanceOf(IntegerLiteral.class, sum.right()));
        assertEquals(List.of("12", "014", "0xC"), literals.stream().map(IntegerLiteral::spelling).toList());
        assertEquals(List.of(12, 12, 12), literals.stream().map(IntegerLiteral::value).toList());
        assertEquals(36, graph.property(sum, Properties.CONSTANT_VALUE).orElseThrow());
        for (final var literal : literals) {
            assertEquals(ComputedType.Kind.INT, assertInstanceOf(ComputedType.class, graph.edges(literal).stream()
                .filter(e -> e.relation() == Relation.HAS_TYPE).findFirst().orElseThrow().node()).kind());
        }

        final String text = "#define OK 12Lu\n#define BAD 08\nint suffix() { return OK; }\n"
            + "int invalid() { return BAD; }\nint wide() { return 0xFFFFFFFFFFFFFFFFUL; }\nint tail() { return 3; }\n";
        Files.writeString(temp.resolve("mixed.cpp"), text);
        final var mixed = run("--language", "cpp03", "mixed.cpp", "--json", "mixed.json");
        assertEquals(1, mixed.status(), mixed.error());
        assertTrue(mixed.error().contains("invalidInteger octalDigit"), mixed.error());
        final var partial = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("mixed.json")));
        final var functions = assertInstanceOf(TranslationUnit.class, partial.root()).functions();
        final var suffix = assertInstanceOf(IntegerLiteral.class, assertInstanceOf(Return.class,
            functions.getFirst().body().statements().getFirst()).expression().orElseThrow());
        assertEquals("12Lu", suffix.spelling());
        assertEquals(BigInteger.valueOf(12), suffix.exactValue());
        assertTrue(partial.edges(suffix).stream().anyMatch(e -> e.relation() == Relation.HAS_MACRO_EXPANSION));
        final var error = assertInstanceOf(ErrorExpression.class, assertInstanceOf(Return.class,
            functions.get(1).body().statements().getFirst()).expression().orElseThrow());
        final var range = error.fragment().orElseThrow();
        assertEquals("BAD", text.substring(range.begin().offset(), range.end().offset()));
        final var wide = assertInstanceOf(IntegerLiteral.class, assertInstanceOf(Return.class,
            functions.get(2).body().statements().getFirst()).expression().orElseThrow());
        assertEquals(BigInteger.ONE.shiftLeft(64).subtract(BigInteger.ONE), wide.exactValue());
        assertEquals("0xFFFFFFFFFFFFFFFFUL", wide.spelling());
        for (final var literal : List.of(suffix, wide)) {
            assertTrue(partial.property(literal, Properties.CONSTANT_VALUE).isEmpty());
            assertEquals(ComputedType.Kind.UNSIGNED_LONG, assertInstanceOf(ComputedType.class, partial.edges(literal).stream()
                .filter(e -> e.relation() == Relation.HAS_TYPE).findFirst().orElseThrow().node()).kind());
        }
        assertEquals(1, DiagnosticCollector.collect(partial).size());
        assertEquals(3, assertInstanceOf(IntegerLiteral.class, assertInstanceOf(Return.class,
            functions.getLast().body().statements().getFirst()).expression().orElseThrow()).value());
    }
}
