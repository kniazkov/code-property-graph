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
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "7/1", title = "Declaration Forms", missing = {
    "Namespace and language-linkage declaration forms (tasks #395 and #483)",
    "Template declaration, explicit specialization and explicit instantiation syntax forms (task #550; no semantic instantiation)"
})
class CppDeclarationFormsStatementTest {
    @Test
    void objectAndFunctionDeclarationsIntroduceNamesInTheirOwnScopes() throws Exception {
        final String text = "int g=1; int main() { int x=2; return g + x; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(text);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var unit = (TranslationUnit) graph.root();
                assertEquals(2, unit.declarations().size());
                final var g = CppGlobalDeclarationsTest.global(graph, 0).declarators().getFirst();
                final var main = assertInstanceOf(Function.class, unit.declarations().getLast());
                final var local = assertInstanceOf(Declaration.class, main.body().statements().getFirst());
                final var x = local.declarators().getFirst();
                final var scope = graph.scope(unit).orElseThrow();
                assertTrue(DirectiveLifecycleChecks.targets(graph, scope, Relation.DECLARES).containsAll(List.of(g, main)));
                assertFalse(DirectiveLifecycleChecks.targets(graph, scope, Relation.DECLARES).contains(x));
                final var expr = assertInstanceOf(Addition.class,
                    assertInstanceOf(com.kniazkov.cpg.tree.Return.class, main.body().statements().getLast()).expression().orElseThrow());
                assertSame(g, CppFunctionMacroExpansionStatementTest.only(graph, expr.left(), Relation.REFERS_TO));
                assertSame(x, CppFunctionMacroExpansionStatementTest.only(graph, expr.right(), Relation.REFERS_TO));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }
}
