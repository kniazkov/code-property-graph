/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "8.3/4", title = "Decl-Specifier Sequence Determines the Base Type")
class CppBaseTypeSequenceStatementTest {
    @Test
    void everyOrderOfAllowedMultiwordFundamentalBaseSharesTypeIdentityAndRetainsRawOrder() throws Exception {
        final var forms = List.of(
            List.of("unsigned", "int"), List.of("signed", "int"), List.of("long", "int"),
            List.of("short", "int"), List.of("unsigned", "long", "int"), List.of("signed", "long", "int"),
            List.of("unsigned", "short", "int"), List.of("signed", "short", "int"),
            List.of("unsigned", "char"), List.of("signed", "char"), List.of("long", "double"));
        final var expected = List.of("unsigned int", "int", "long", "short", "unsigned long", "long",
            "unsigned short", "short", "unsigned char", "signed char", "long double");
        for (int group = 0; group < forms.size(); group++) {
            final var permutations = permutations(forms.get(group));
            final var source = new StringBuilder("int f() { ");
            for (int index = 0; index < permutations.size(); index++) {
                source.append(permutations.get(index)).append(" n").append(index).append("; ");
            }
            source.append("return 0; }");
            try (var parser = new Parser(Language.CPP03)) {
                final var original = parser.parse(source.toString());
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var decl = CppBaseTypeSpecifierTest.declarations(graph);
                    assertEquals(permutations, decl.stream().map(d -> d.typeSpelling()).toList());
                    final var representative = CppBaseTypeSpecifierTest.type(graph, decl.getFirst());
                    for (final var item : decl) {
                        assertEquals(expected.get(group), item.typeName());
                        assertSame(representative, CppBaseTypeSpecifierTest.type(graph, item));
                        assertEquals(1, item.declarators().size());
                    }
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
    }

    private static List<String> permutations(final List<String> words) {
        if (words.isEmpty()) {
            return List.of("");
        }
        final var result = new ArrayList<String>();
        for (int i = 0; i < words.size(); i++) {
            final var rest = new ArrayList<>(words);
            final String first = rest.remove(i);
            for (final String tail : permutations(rest)) {
                result.add(tail.isEmpty() ? first : first + " " + tail);
            }
        }
        return result;
    }
}
