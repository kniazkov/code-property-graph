/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;
import static com.kniazkov.cpg.parser.cpp.CppParameterAdjustmentTest.targets;

import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "3.1/1", title = "Declarations", missing = {
    "Same-entity redeclarations outside the supported ordinary direct translation-unit declaration subset, including linkage and storage reconciliation, type compatibility and incomplete arrays, and cross-translation-unit identity (tasks #455, #456, #461, #486)"
})
class CppDeclarationsStatementTest {
    @Test
    void eachWrittenDeclarationIntroducesItsOwnOrderedOccurrence() throws Exception {
        new CppDeclarationKindTest().exactIssueExampleClassifiesFourIndependentOrderedOccurrences();
    }

    @Test
    void typeNamesAndObjectAttributesRemainDistinct() throws Exception {
        new CppDeclarationKindTest().initializerOverridesExternAndTypeNamesRemainDistinctFromObjectDefinitions();
    }

    @Test
    void t2ExactSameEntityAndDamagedOccurrencesRemainUnlinked() throws Exception {
        // This is the original 3.1/1 file, not the identical text in the
        // separate 3.3/4 corpus case.
        CppSameUnqualifiedNameStatementTest.checkCompatibleObjectCorpus(
            Path.of("specifications/cpp/03/tests/3.1-1/t_3_1_1_001.cpp"));
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse("extern int bad; int bad=1+; extern int good; int good;");
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var bad = CppSameUnqualifiedNameStatementTest.objects(graph,"bad");
                assertEquals(2,bad.size());
                assertTrue(graph.declarationKind(bad.getFirst()).isPresent());
                assertTrue(graph.declarationKind(bad.getLast()).isEmpty());
                assertTrue(bad.stream().allMatch(item -> graph.declarationEntity(item).isEmpty()
                    && targets(graph,item,Relation.HAS_ENTITY).isEmpty()));
                final var good = CppSameUnqualifiedNameStatementTest.objects(graph,"good");
                final var entity = graph.declarationEntity(good.getFirst()).orElseThrow();
                assertEquals(good,graph.entityOccurrences(entity));
                assertSame(good.getLast(),graph.entityDefinition(entity).orElseThrow());
            }
        }
    }
}
