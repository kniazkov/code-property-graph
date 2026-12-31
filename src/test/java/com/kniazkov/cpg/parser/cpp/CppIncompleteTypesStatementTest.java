/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;
import static com.kniazkov.cpg.parser.cpp.CppParameterAdjustmentTest.*;
import static com.kniazkov.cpg.parser.cpp.CppFunctionPointerObjectTest.object;
import static com.kniazkov.cpg.parser.cpp.CppIncompleteObjectTypeStatementTest.*;

import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.*;
import com.kniazkov.cpg.tree.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "3.9/6", title = "Incomplete Types", missing = {
    "The exact positive corpus pointer initializer retains integer zero and its pointer type, but null-pointer conversion and the written void cast remain unproved (tasks #465, #443); the existing cast recovery is retained.",
    "Completion of unknown-bound arrays, alias completion, and completeness in unsupported class or qualified contexts and across translation units remain deferred (tasks #387, #393, #409, #492).",
    "Numeric class size, class layout and alignment, arbitrary class sizeof operands and custom size_t policy remain unproved; the target representation work in task #514 does not establish a class layout."
})
class CppIncompleteTypesStatementTest {
    @Test
    void originalPointerExamplePreservesExactKnownTypeAndCastRecovery() throws Exception {
        final Path file = CORPUS.resolve("3.9-6/t_3_9_6_001.cpp");
        final String source = Files.readString(file);
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(new StringSource(file.toString(), source)))) {
                final var forward = ((TranslationUnit) graph.root()).classes().getFirst();
                assertFalse(forward.isDefinition());
                final var canonical = type(graph, forward);
                assertTrue(canonical.isObjectType());
                assertSame(forward, target(graph, canonical, Relation.TYPE_DECLARATION));
                final var make = function(graph, "make");
                assertTrue(make.bodyOptional().isEmpty());
                final var p = object(graph, "p");
                final var pointer = type(graph, p);
                assertEquals(ComputedType.Kind.POINTER, pointer.kind());
                assertSame(canonical, element(graph, pointer));
                assertSame(pointer, type(graph, make));
                assertEquals(List.of(forward), targets(graph, make.typeIdentifier().orElseThrow(), Relation.REFERS_TO));
                final var group = assertInstanceOf(Declaration.class, graph.parent(p).orElseThrow());
                assertEquals(List.of(forward), targets(graph, group.typeIdentifier().orElseThrow(), Relation.REFERS_TO));
                final var zero = assertInstanceOf(IntegerLiteral.class, p.initializer().orElseThrow());
                assertEquals("0", text(source, zero));
                assertEquals(ComputedType.Kind.INT, type(graph, zero).kind());
                assertTrue(targets(graph, p, Relation.HAS_CONVERSION).isEmpty());
                final var errors = DiagnosticCollector.collect(graph);
                assertEquals(1, errors.size());
                final var existing = errors.getFirst();
                assertEquals("expectedToken", existing.code());
                assertEquals(Diagnostic.Phase.SYNTAX, existing.phase());
                assertEquals(List.of("expression", "VOID"), existing.parameters());
                assertEquals("(void)p;", text(source, existing));
                assertEquals(63, existing.fragment().orElseThrow().begin().offset());
                assertEquals(file.toString(), existing.fragment().orElseThrow().source().name());
                final var main = function(graph, "main");
                assertEquals(ComputedType.Kind.INT, type(graph, main).kind());
                assertEquals("0", text(source, CppFunctionTypeTest.returned(main)));
            }
        }
    }

    @Test
    void originalNegativeRetainsCanonicalIncompleteObjectAndExactDiagnostic() throws Exception {
        final Path file = CORPUS.resolve("3.9-6/t_3_9_6_002.fail.cpp");
        final String source = Files.readString(file);
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(new StringSource(file.toString(), source)))) {
                final var clazz = ((TranslationUnit) graph.root()).classes().getFirst();
                assertFalse(clazz.isDefinition());
                assertObjectType(graph, clazz, object(graph, "object"));
                assertIncomplete(graph, source, file.toString(), "object", "Node", 19);
            }
        }
    }

    @Test
    void minimalSeparateWitnessesForDescriptiveMarkdownVectors() throws Exception {
        final String markdown = Files.readString(Path.of("specifications/cpp/03/statements/3.9-6.md"));
        assertTrue(markdown.contains("pointer to a declared-but-undefined class"));
        assertTrue(markdown.contains("object of an incomplete class type"));
        final Path positive = FIXTURES.resolve("incomplete-types-pointer-witness.cpp");
        final Path negative = FIXTURES.resolve("incomplete-types-object-witness.cpp");
        final String pointer = Files.readString(positive);
        final String object = Files.readString(negative);
        // The table describes the vectors; these are minimal independent witnesses,
        // not replacements for the two unchanged original corpus programs.
        assertEquals("struct Node; Node* p;\n", pointer);
        assertEquals("struct Node; Node object;\n", object);
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(new StringSource(positive.toString(), pointer)))) {
                final var clazz = ((TranslationUnit) graph.root()).classes().getFirst();
                assertFalse(clazz.isDefinition());
                final var p = object(graph, "p");
                assertEquals(ComputedType.Kind.POINTER, type(graph, p).kind());
                assertSame(type(graph, clazz), element(graph, type(graph, p)));
                assertSame(clazz, target(graph, type(graph, clazz), Relation.TYPE_DECLARATION));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
            for (final var graph : variants(parser.parse(new StringSource(negative.toString(), object)))) {
                final var clazz = ((TranslationUnit) graph.root()).classes().getFirst();
                assertObjectType(graph, clazz, object(graph, "object"));
                assertIncomplete(graph, object, negative.toString(), "object", "Node", object.lastIndexOf("object"));
            }
        }
    }

    @Test
    void actualExternArrayVoidAndUnknownBoundWitnessesPreserveTheirBoundaries() throws Exception {
        new CppIncompleteClassObjectTest().declarationsAliasesReferencesCvMultipleDeclaratorsAndInitializedExtern();
        final var arrays = new CppIncompleteClassArrayTest();
        arrays.exactGoatRetainsArrayAndClassIdentityAndDiagnosesOnlyDefinition();
        arrays.allKnownDimensionsAliasAndCvRetainIdentityAtTheActualUse();
        arrays.omittedBoundAndExistingIllegalArrayElementRulesNeverReceiveDuplicateErrors();
        arrays.actualVoidObjectsAreNotTypedefsFunctionsOrPointers();
    }

    @Test
    void actualPrototypeAndDefinitionClassCompletenessWitnesses() throws Exception {
        final var functions = new CppIncompleteClassFunctionTest();
        functions.exactGoatDistinguishesPrototypeAndDefinitionsAndPreservesWrittenTypes();
        functions.selfMemberAndWrappedParametersRemainLegalButOtherIncompleteClassesDoNot();
        functions.invalidDefinitionsNeverBecomeCallOrDataflowTargetsEvenWithDiagnosticsOff();
        functions.earlierPrototypeRemainsTheExactTargetWithoutInventingLaterBodyFlow();
    }

    @Test
    void actualSizeofWitnessesUsePositionWithoutInventingObjectLayoutOrExecution() throws Exception {
        final var sizeof = new CppIncompleteClassSizeofTest();
        sizeof.exactGoatDistinguishesActualUsesBeforeAndAfterDefinition();
        sizeof.groupedVariablesAliasesCvAndKnownBoundArraysHaveOnlySizeTypeAfterCompletion();
        sizeof.unknownBoundsVoidPointerAndUnresolvedOperandKeepTheirPriorContracts();
        sizeof.profilesSelectedProductsAndDiagnosticOffDoNotInventLayoutOrExecution();
    }
}
