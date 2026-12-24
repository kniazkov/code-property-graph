/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.tree.Constructor;
import com.kniazkov.cpg.tree.ErrorDeclaration;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "7.1.5/2", title = "Required Type Specifier", missing = {
    "Destructor and conversion-function exceptions to the required type specifier (tasks #440, #441, #548)"
})
class CppRequiredTypeSpecifierStatementTest {
    @Test
    void requiredBaseSpecifierAndExistingConstructorException() throws Exception {
        final String text = "const x; class C { C() {} }; int f() { const int x = 3; return 0; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(text);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var unit = (TranslationUnit) graph.root();
                final var invalid = assertInstanceOf(ErrorDeclaration.class, unit.declarations().getFirst());
                assertEquals("expectedToken", invalid.code());
                assertEquals("const x;", CppMacroArgumentCountStatementTest.text(text, invalid));
                assertTrue(DirectiveLifecycleChecks.targets(graph, invalid, Relation.HAS_TYPE).isEmpty());
                assertInstanceOf(Constructor.class, unit.classes().getFirst().members().getFirst());
                final var declaration = CppBaseTypeSpecifierTest.declarations(graph).getFirst();
                assertEquals("int", declaration.typeName());
                assertEquals("const int", declaration.typeSpelling());
                assertTrue(declaration.isConst());
                assertEquals(1, DiagnosticCollector.collect(graph).size());
            }
        }
    }
}
