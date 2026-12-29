/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.parser.SourceProvider;
import com.kniazkov.cpg.parser.TranslationUnitOptions;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Properties;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "8.3.5/1", title = "Function Declarators", missing = {
    "Remaining complex recursive declarators, member/function qualification (#412, #414), reference binding (#448), mixed declaration lists (#551), and full exception-specification and variadic signature syntax/identity.",
    "T2: value evaluation of the function body is not proved; only its result type, call target and supported data-flow origins are established."
})
class CppFunctionDeclaratorStatementTest {
    @Test
    void t1FunctionTypeHasCanonicalResultAndOrderedParameters() throws Exception {
        final var evidence = new CppFunctionTypeTest();
        evidence.issueExampleProvesResultTypeAndItsDataDependenciesNotTheCalculatedValue();
        evidence.canonicalIdentityPreservesOrderingDuplicatesNamesResultAndRedeclarations();
        evidence.sharedPoolUsesActualComponentIdentitiesAcrossUnitsAndTargetProfiles();
        evidence.unresolvedAndUnadjustedClausesStayUnknownAndMalformedHeaderDoesNotLoseTail();
        evidence.legacyResultAndMalformedImportedSignatureAreNotConfusedWithACompleteFunctionType();
    }

    @Test
    void t2ActualCorpusCallKeepsTypeAndWrittenArgumentWithoutInventedValue() throws Exception {
        final String source = Files.readString(Path.of("specifications/cpp/03/tests/8.3.5-1/t_8_3_5_1_001.cpp"));
        final var config = ParserConfiguration.builder(Language.CPP03)
            .sourceProvider(SourceProvider.inMemory(Map.of("headers/cassert", "void assert(bool);\n")))
            .translationUnit(new TranslationUnitOptions(Path.of(""), List.of(Path.of("headers")), List.of())).build();
        try (var parser = new Parser(config)) {
            final var graph = CppFunctionTypeTest.roundTrip(parser.parse(source));
            final var f = CppFunctionTypeTest.function(graph, "f");
            final var signature = CppFunctionTypeTest.signature(graph, f);
            assertEquals(ComputedType.Kind.INT, signature.result().kind());
            assertEquals(List.of(signature.result()), signature.parameters());
            final var call = graph.treeNodes().stream().filter(NamedCall.class::isInstance).map(NamedCall.class::cast)
                .filter(n -> n.name().equals("f")).findFirst().orElseThrow();
            assertEquals("f(2)", CppFunctionTypeTest.text(source, call));
            assertEquals(2, assertInstanceOf(IntegerLiteral.class, call.arguments().getFirst()).value());
            assertEquals(List.of(f), CppFunctionTypeTest.targets(graph, call, Relation.CALLS));
            assertSame(signature.result(), CppFunctionTypeTest.target(graph, call, Relation.HAS_TYPE));
            assertTrue(graph.property(call, Properties.CONSTANT_VALUE).isEmpty());
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        }
    }
}
