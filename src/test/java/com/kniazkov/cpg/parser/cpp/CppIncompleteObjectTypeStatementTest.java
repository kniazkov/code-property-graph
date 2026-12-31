/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;
import static com.kniazkov.cpg.parser.cpp.CppParameterAdjustmentTest.*;
import static com.kniazkov.cpg.parser.cpp.CppFunctionPointerObjectTest.object;

import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.analysis.DiagnosticCodes;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.DeclarationKind;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.*;
import com.kniazkov.cpg.tree.*;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "3.1/6", title = "Incomplete Object Type", missing = {
    "The exact positive corpus example preserves the object and written field accesses, but field-access typing, assignment target legality and the returned conditional value remain unproved (tasks #392, #445); native execution is not CPG execution.",
    "General object-definition completeness in unsupported nested or member contexts and across translation units, and completion of unknown-bound arrays, remain deferred (tasks #387, #393, #409, #492)."
})
class CppIncompleteObjectTypeStatementTest {
    static final Path CORPUS = Path.of("specifications/cpp/03/tests");
    static final Path FIXTURES = Path.of("src/test/resources/fixtures/cpp/03/declarations");

    @Test
    void exactOriginalNegativeRetainsTypeAndReportsOnlyObjectDefinition() throws Exception {
        final Path file = CORPUS.resolve("3.1-6/t_3_1_6_002.fail.cpp");
        final String source = Files.readString(file);
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(new StringSource(file.toString(), source)))) {
                final var clazz = ((TranslationUnit) graph.root()).classes().getFirst();
                assertFalse(clazz.isDefinition());
                assertObjectType(graph, clazz, object(graph, "object"));
                assertIncomplete(graph, source, file.toString(), "object", "Complete", 26);
                assertEquals(ComputedType.Kind.INT, type(graph, function(graph, "main")).kind());
            }
        }
    }

    @Test
    void exactOriginalPositivePreservesCompleteObjectAndUnprovedFieldTypes() throws Exception {
        final Path file = CORPUS.resolve("3.1-6/t_3_1_6_001.cpp");
        final String source = Files.readString(file);
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(new StringSource(file.toString(), source)))) {
                final var clazz = ((TranslationUnit) graph.root()).classes().getFirst();
                assertTrue(clazz.isDefinition());
                final var object = object(graph, "object");
                final var canonical = assertObjectType(graph, clazz, object);
                final var accesses = graph.treeNodes().stream().filter(MemberAccess.class::isInstance).map(MemberAccess.class::cast)
                    .sorted(java.util.Comparator.comparingInt(n -> n.fragment().orElseThrow().begin().offset())).toList();
                assertEquals(2, accesses.size());
                for (final var access : accesses) {
                    assertEquals("object.value", text(source, access));
                    assertSame(canonical, type(graph, access.receiver()));
                    assertEquals(List.of(object), targets(graph, access.receiver(), Relation.REFERS_TO));
                    // Keep the written field access, but do not invent its type or selected member.
                    assertTrue(targets(graph, access, Relation.HAS_TYPE).isEmpty());
                    assertTrue(targets(graph, access, Relation.REFERS_TO).isEmpty());
                }
                final var assignment = graph.treeNodes().stream().filter(Assignment.class::isInstance).map(Assignment.class::cast).findFirst().orElseThrow();
                assertEquals("object.value = 1", text(source, assignment));
                assertEquals(Set.of(assignment), graph.incoming(accesses.getLast(), Relation.DFG_READ));
                final var condition = CppFunctionTypeTest.returned(function(graph, "main"));
                assertEquals("object.value == 1 ? 0 : 1", text(source, condition));
                assertTrue(graph.property(condition, Properties.CONSTANT_VALUE).isEmpty());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void bothLiteralMarkdownVectorsAreSeparateExactFixtures() throws Exception {
        final String markdown = Files.readString(Path.of("specifications/cpp/03/statements/3.1-6.md"));
        for (int index = 1; index <= 2; ++index) {
            final Path file = FIXTURES.resolve("incomplete-object-markdown-t" + index + ".cpp");
            final String source = Files.readString(file);
            final String expected = index == 1 ? "struct Complete; Complete object;" : "struct Complete { int value; }; Complete object;";
            assertEquals(expected + "\n", source);
            assertTrue(markdown.contains("`" + expected + "`"));
            try (var parser = new Parser(Language.CPP03)) {
                for (final var graph : variants(parser.parse(new StringSource(file.toString(), source)))) {
                    final var clazz = ((TranslationUnit) graph.root()).classes().getFirst();
                    assertEquals(index == 2, clazz.isDefinition());
                    assertObjectType(graph, clazz, object(graph, "object"));
                    if (index == 1) assertIncomplete(graph, source, file.toString(), "object", "Complete", source.lastIndexOf("object"));
                    else assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
    }

    @Test
    void exactIssueGoatAndIndependentCanonicalCompletenessWitnesses() throws Exception {
        final var evidence = new CppIncompleteClassObjectTest();
        evidence.exactGoatDiagnosesOnlyBadAndPreservesCanonicalIdentity();
        evidence.declarationsAliasesReferencesCvMultipleDeclaratorsAndInitializedExtern();
        evidence.separateTranslationUnitsAndLocalShadowDoNotUseForeignCompletion();
        evidence.taintedOrUnknownPrefixesDoNotProveAnIncompleteObject();
    }

    static List<Graph> variants(final Graph graph) throws Exception {
        return List.of(graph, CppFunctionTypeTest.roundTrip(graph));
    }

    static ComputedType assertObjectType(final Graph graph, final CppClass clazz, final Declarator object) {
        final var canonical = type(graph, clazz);
        assertEquals(ComputedType.Kind.CLASS, canonical.kind());
        assertTrue(canonical.isObjectType());
        assertSame(canonical, type(graph, object));
        assertSame(clazz, target(graph, canonical, Relation.TYPE_DECLARATION));
        assertEquals(DeclarationKind.DEFINITION, graph.declarationKind(object).orElseThrow());
        final var group = assertInstanceOf(Declaration.class, graph.parent(object).orElseThrow());
        assertEquals(List.of(clazz), targets(graph, group.typeIdentifier().orElseThrow(), Relation.REFERS_TO));
        return canonical;
    }

    static void assertIncomplete(final Graph graph, final String source, final String file,
                                 final String name, final String clazz, final int offset) {
        final var errors = DiagnosticCollector.collect(graph);
        assertEquals(1, errors.size());
        final var error = errors.getFirst();
        assertEquals(DiagnosticCodes.INCOMPLETE_OBJECT_DEFINITION, error.code());
        assertEquals(Diagnostic.Phase.SEMANTIC, error.phase());
        assertEquals(Diagnostic.Severity.ERROR, error.severity());
        assertEquals(List.of(name, clazz), error.parameters());
        assertEquals(name, text(source, error));
        assertEquals(offset, error.fragment().orElseThrow().begin().offset());
        assertEquals(file, error.fragment().orElseThrow().source().name());
        assertEquals(List.of(error), targets(graph, object(graph, name), Relation.HAS_DIAGNOSTIC));
    }
}
