/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.analysis.CppIntegralType;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.TranslationUnitOptions;
import com.kniazkov.cpg.tree.CharacterLiteral;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Project;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import java.math.BigInteger;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "2.13.2/2", title = "Wide Character Literals")
class CppWideCharacterLiteralStatementTest {
    @Test
    void wideSingleAndMultipleCharactersUseWideEncodingAndLastCodePolicy() throws Exception {
        final String text = "int single() { return L'x'; }\nint multi() { return L'ab'; }\n"
            + "int zero() { return L'\\0'; }\nint high() { return L'\\xffff'; }\n";
        final var wide16 = CppTargetDataModel.DEFAULT.withCharacterProfile(CppCharacterProfile.LATIN1_WCHAR16);
        try (var parser = new Parser(Language.CPP03)) {
            for (final var model : List.of(CppTargetDataModel.DEFAULT, wide16)) {
                final var original = parser.parse(new StringSource("wide.cpp", text), TranslationUnitOptions.DEFAULT.withCppDataModel(model));
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var names = List.of("single", "multi", "zero", "high");
                    final var values = List.of(120, 98, 0, 65535);
                    final var types = new java.util.ArrayList<ComputedType>();
                    for (int i = 0; i < names.size(); i++) {
                        final var literal = CppCharacterLiteralStatementTest.expression(graph, names.get(i));
                        assertTrue(literal.wide());
                        types.add(CppCharacterLiteralStatementTest.check(graph, literal, CppIntegralType.WCHAR_T,
                            model, BigInteger.valueOf(values.get(i))));
                    }
                    assertEquals(1, types.stream().distinct().count());
                    assertEquals("ab", CppCharacterLiteralStatementTest.expression(graph, "multi").decoded());
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
    }

    @Test
    void characterTypeIdentityUsesOnlyRelevantRepresentationAcrossProjectUnitsAndJson() throws Exception {
        final var baseline = CppTargetDataModel.DEFAULT;
        final var sign = baseline.withPlainCharSigned(false);
        final var wide16 = baseline.withCharacterProfile(CppCharacterProfile.LATIN1_WCHAR16);
        final var ascii = baseline.withCharacterProfile(baseline.characterProfile().withNarrow(CppExecutionEncoding.ASCII));
        final var models = List.of(baseline, CppTargetDataModel.ILP32, sign, wide16, ascii);
        final String text = "int narrow() { return 'x'; } int wide() { return L'x'; } int multi() { return 'ab'; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var inputs = models.stream().map(model -> new Parser.ProjectInput(new StringSource("same.cpp", text),
                TranslationUnitOptions.DEFAULT.withCppDataModel(model))).toList();
            final var original = parser.parseProjectUnits(inputs);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var units = assertInstanceOf(Project.class, graph.root()).translationUnits();
                final var narrow = new java.util.ArrayList<ComputedType>();
                final var wide = new java.util.ArrayList<ComputedType>();
                final var multi = new java.util.ArrayList<ComputedType>();
                for (int i = 0; i < units.size(); i++) {
                    final var functions = units.get(i).functions();
                    final var model = models.get(i);
                    final var types = List.of(CppIntegralType.CHAR, CppIntegralType.WCHAR_T, CppIntegralType.INT);
                    final var values = List.of(120, 120, 0x6162);
                    final var lists = List.of(narrow, wide, multi);
                    for (int n = 0; n < types.size(); n++) {
                        final var literal = assertInstanceOf(CharacterLiteral.class, assertInstanceOf(Return.class,
                            functions.get(n).body().statements().getFirst()).expression().orElseThrow());
                        lists.get(n).add(CppCharacterLiteralStatementTest.check(graph, literal, types.get(n), model,
                            BigInteger.valueOf(values.get(n))));
                    }
                }
                assertSame(narrow.get(0), narrow.get(1));
                assertNotSame(narrow.get(0), narrow.get(2));
                assertSame(narrow.get(0), narrow.get(3));
                assertNotSame(narrow.get(0), narrow.get(4));
                assertSame(wide.get(0), wide.get(1));
                assertSame(wide.get(0), wide.get(2));
                assertNotSame(wide.get(0), wide.get(3));
                assertSame(wide.get(0), wide.get(4));
                assertEquals(1, multi.stream().distinct().count());
            }
        }
    }
}
