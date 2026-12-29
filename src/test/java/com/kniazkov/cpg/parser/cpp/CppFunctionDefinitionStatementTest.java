/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.parser.SourceProvider;
import com.kniazkov.cpg.parser.TranslationUnitOptions;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.Conditional;
import com.kniazkov.cpg.tree.StringSource;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "8.4/1", title = "Function Definitions", missing = {
    "Canonical functional type, remaining qualifiers and legality (tasks #373, #375, #376).",
    "Named namespace and qualified constructor contexts (tasks #395, #415), function-try-block (task #431)."
})
class CppFunctionDefinitionStatementTest {
    @Test
    void namespaceAndClassDefinitionsVersusBlockDefinition() throws Exception {
        final var evidence = new CppFunctionSuffixTest();
        evidence.actualClauseShapeRangesAndExistingParameterSemantics();
        evidence.invalidVoidAndEllipsisRecoverWithoutDiscardingTheNextFunction();
        final String source = Files.readString(Path.of("specifications/cpp/03/tests/8.4-1/t_8_4_1_001.cpp"));
        final var config = ParserConfiguration.builder(Language.CPP03)
            .sourceProvider(SourceProvider.inMemory(Map.of("headers/cassert", "void assert(int);\n")))
            .translationUnit(new TranslationUnitOptions(Path.of(""), List.of(Path.of("headers")), List.of())).build();
        try (var parser = new Parser(config)) {
            final var graph = parser.parse(new StringSource("max.cpp", source));
            final var unit = (TranslationUnit) graph.root();
            final Function definition = unit.functions().stream().filter(function -> function.name().equals("max")).findFirst().orElseThrow();
            assertEquals("max", definition.name());
            assertEquals(List.of("a", "b"), definition.parameters().stream().map(p -> p.name().orElseThrow()).toList());
            assertEquals(1, definition.body().statements().size());
            assertInstanceOf(Conditional.class, ((Return) definition.body().statements().getFirst()).expression().orElseThrow());
            assertEquals("(int a, int b)", CppFunctionSuffixTest.text(source, definition.suffix().orElseThrow()));
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        }
    }
    @Test
    void commonRecursiveCallableHeader() throws Exception {
        new CppCommonFunctionDeclaratorTest().recursiveBlockDefinitionRecoversAndKeepsFollowingLocalPrototypeAndDeclaration();
    }
}
