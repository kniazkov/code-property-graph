/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.Assignment;
import com.kniazkov.cpg.tree.CharacterLiteral;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.CvQualifiers;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Dereference;
import com.kniazkov.cpg.tree.ErrorDeclaration;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppReferenceResearchTest {
    private static final Path FIXTURES = Path.of("src/test/resources/fixtures/cpp/03/declarators/research");

    @Test
    void longestSpecifierSequenceSeparatesAliasAndParameterBeforeAnalysis() throws Exception {
        final String source = fixture("pc");
        assertEquals("typedef char *Pc; void f(const Pc p) { *p = 'a'; }\n", source);
        for (final var config : List.of(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build(),
            ParserConfiguration.builder(Language.CPP03).build())) {
            try (var parser = new Parser(config)) {
                final var original = parser.parse(source);
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var unit = (TranslationUnit) graph.root();
                    final var alias = assertInstanceOf(Declaration.class, unit.declarations().getFirst());
                    final var pc = alias.declarators().getFirst();
                    assertTrue(alias.isTypedef());
                    assertEquals("char", alias.typeName());
                    assertEquals("Pc", pc.name());
                    assertEquals("*Pc", CppMacroArgumentCountStatementTest.text(source, pc));
                    assertEquals("*", CppMacroArgumentCountStatementTest.text(source, pc.pointers().getFirst()));
                    final var function = unit.functions().getFirst();
                    assertEquals("f", function.name());
                    final var parameter = function.parameters().getFirst();
                    assertEquals("p", parameter.name().orElseThrow());
                    assertEquals("Pc", parameter.typeName());
                    assertEquals("const Pc", parameter.typeSpelling());
                    final var typeName = parameter.typeIdentifier().orElseThrow();
                    assertEquals("Pc", CppMacroArgumentCountStatementTest.text(source, typeName));
                    assertEquals("const Pc p", CppMacroArgumentCountStatementTest.text(source, parameter));
                    final var assignment = assertInstanceOf(Assignment.class,
                        assertInstanceOf(ExpressionStatement.class, function.body().statements().getFirst())
                            .expression().orElseThrow());
                    final var variable = assertInstanceOf(Variable.class,
                        assertInstanceOf(Dereference.class, assignment.left()).operand());
                    assertEquals("p", variable.name());
                    assertEquals("*p", CppMacroArgumentCountStatementTest.text(source, assignment.left()));
                    assertEquals("a", assertInstanceOf(CharacterLiteral.class, assignment.right()).decoded());
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                    if (config.analysisMode() == ParserConfiguration.AnalysisMode.SYNTAX_ONLY) {
                        assertTrue(DirectiveLifecycleChecks.targets(graph, pc, Relation.HAS_TYPE).isEmpty());
                        assertTrue(DirectiveLifecycleChecks.targets(graph, parameter, Relation.HAS_TYPE).isEmpty());
                        assertTrue(DirectiveLifecycleChecks.targets(graph, typeName, Relation.REFERS_TO).isEmpty());
                    } else {
                        assertEquals(List.of(parameter), DirectiveLifecycleChecks.targets(graph, variable, Relation.REFERS_TO));
                        final var type = CppCvQualifierTest.type(graph, pc);
                        assertEquals(ComputedType.Kind.POINTER, type.kind());
                        assertEquals(CvQualifiers.NONE, type.qualifiers());
                        assertEquals(ComputedType.Kind.CHAR, CppCvQualifierTest.element(graph, type).kind());
                        assertEquals(List.of(pc), DirectiveLifecycleChecks.targets(graph, typeName, Relation.REFERS_TO));
                        final var parameterType = CppCvQualifierTest.type(graph, parameter);
                        assertEquals(ComputedType.Kind.POINTER, parameterType.kind());
                        assertEquals(CvQualifiers.CONST, parameterType.qualifiers());
                        assertSame(type, CppFunctionMacroExpansionStatementTest.only(graph, parameterType, Relation.TYPE_UNQUALIFIED));
                        assertSame(CppCvQualifierTest.element(graph, type), CppCvQualifierTest.type(graph, assignment));
                        assertSame(CppCvQualifierTest.element(graph, type), CppCvQualifierTest.type(graph, assignment.left()));
                    }
                }
            }
        }
    }

    @Test
    void explicitPointerGroupingAndTypedefSpelledDeclaratorNameHaveDistinctComputedTypes() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(fixture("pc_group"));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var functions = ((TranslationUnit) graph.root()).functions();
                final var pointer = CppCvQualifierTest.type(graph, functions.get(0).parameters().getFirst());
                final var element = CppCvQualifierTest.type(graph, functions.get(1).parameters().getFirst());
                assertEquals(ComputedType.Kind.POINTER, pointer.kind());
                assertEquals(ComputedType.Kind.POINTER, element.kind());
                assertEquals(CvQualifiers.CONST, pointer.qualifiers());
                assertEquals(CvQualifiers.NONE, element.qualifiers());
                final var pointee = CppCvQualifierTest.element(graph, pointer);
                final var constPointee = CppCvQualifierTest.element(graph, element);
                assertEquals(ComputedType.Kind.CHAR, pointee.kind());
                assertEquals(ComputedType.Kind.CHAR, constPointee.kind());
                assertEquals(CvQualifiers.NONE, pointee.qualifiers());
                assertEquals(CvQualifiers.CONST, constPointee.qualifiers());
                assertNotSame(pointer, element);
            }
            final var changed = parser.parse(fixture("pc_name"));
            for (final var graph : List.of(changed, DirectiveLifecycleChecks.roundTrip(changed))) {
                final var parameter = ((TranslationUnit) graph.root()).functions().getFirst().parameters().getFirst();
                assertEquals("Pc", parameter.name().orElseThrow());
                assertEquals("int", parameter.typeName());
                assertEquals("const int", parameter.typeSpelling());
                final var type = CppCvQualifierTest.type(graph, parameter);
                assertEquals(ComputedType.Kind.INT, type.kind());
                assertEquals(CvQualifiers.CONST, type.qualifiers());
                assertTrue(DirectiveLifecycleChecks.targets(graph, type, Relation.TYPE_ELEMENT).isEmpty());
            }
        }
    }

    @Test
    void missingNameAndDirectCvReferenceRecoverAndHistoricalAliasCompositionUsesActualTypes() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final var missing = parser.parse(fixture("pc_missing"));
            for (final var graph : List.of(missing, DirectiveLifecycleChecks.roundTrip(missing))) {
                final var error = assertInstanceOf(ErrorDeclaration.class,
                    ((TranslationUnit) graph.root()).declarations().get(1));
                assertEquals("expectedToken", error.code());
                assertEquals(List.of("IDENTIFIER", "SEMICOLON"), error.parameters());
                assertEquals(27, error.diagnosticFragment().orElseThrow().begin().offset());
                assertEquals(28, error.diagnosticFragment().orElseThrow().end().offset());
                checkTail(graph);
            }
            final var direct = parser.parse(fixture("direct"));
            for (final var graph : List.of(direct, DirectiveLifecycleChecks.roundTrip(direct))) {
                final var r = assertInstanceOf(Declaration.class, ((TranslationUnit) graph.root()).declarations().get(1))
                    .declarators().getFirst();
                final var type = CppCvQualifierTest.type(graph, r);
                assertEquals(ComputedType.Kind.REFERENCE, type.kind());
                assertEquals(CvQualifiers.NONE, type.qualifiers());
                assertEquals(CvQualifiers.CONST, CppCvQualifierTest.element(graph, type).qualifiers());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                checkTail(graph);
            }
            final var bad = parser.parse(fixture("direct_bad"));
            for (final var graph : List.of(bad, DirectiveLifecycleChecks.roundTrip(bad))) {
                final var error = assertInstanceOf(ErrorDeclaration.class,
                    ((TranslationUnit) graph.root()).declarations().get(1));
                assertEquals("syntax.qualifiedReference", error.code());
                assertEquals(List.of("const"), error.parameters());
                assertEquals(12, error.diagnosticFragment().orElseThrow().begin().offset());
                assertEquals(17, error.diagnosticFragment().orElseThrow().end().offset());
                assertEquals(1, DiagnosticCollector.collect(graph).size());
                checkTail(graph);
            }
            // The historical union rule is an explicit project policy from #348,
            // not deduced from the later compiler reference-collapse behavior.
            for (final String form : List.of("ri", "ri_const", "ri_ref", "ri_const_ref")) {
                final var original = parser.parse(fixture(form));
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var unit = (TranslationUnit) graph.root();
                    final var alias = assertInstanceOf(Declaration.class, unit.declarations().getFirst());
                    assertTrue(alias.isTypedef());
                    assertEquals(ComputedType.Kind.REFERENCE, CppCvQualifierTest.type(graph, alias.declarators().getFirst()).kind());
                    final var declaration = assertInstanceOf(Declaration.class, unit.declarations().get(2));
                    assertEquals("RI", declaration.typeName());
                    assertEquals(form.contains("const"), declaration.isConst());
                    final var r = declaration.declarators().getFirst();
                    assertEquals("r", r.name());
                    assertEquals(form.endsWith("ref"), !r.operators().isEmpty());
                    final var typeName = declaration.typeIdentifier().orElseThrow();
                    assertEquals(List.of(alias.declarators().getFirst()),
                        DirectiveLifecycleChecks.targets(graph, typeName, Relation.REFERS_TO));
                    final var reference = CppCvQualifierTest.type(graph, r);
                    assertEquals(ComputedType.Kind.REFERENCE, reference.kind());
                    assertEquals(CvQualifiers.NONE, reference.qualifiers());
                    if (form.equals("ri_const_ref")) {
                        final var referent = assertInstanceOf(ComputedType.class,
                            DirectiveLifecycleChecks.targets(graph, reference, Relation.TYPE_ELEMENT).getFirst());
                        assertEquals(ComputedType.Kind.INT, referent.kind());
                        assertEquals(CvQualifiers.CONST, referent.qualifiers());
                        assertNotSame(CppCvQualifierTest.type(graph, alias.declarators().getFirst()), reference);
                    } else {
                        assertSame(CppCvQualifierTest.type(graph, alias.declarators().getFirst()), reference);
                    }
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                    checkTail(graph);
                }
            }
        }
    }

    private static void checkTail(final Graph graph) {
        final Node tail = assertInstanceOf(Declaration.class, ((TranslationUnit) graph.root()).declarations().getLast())
            .declarators().getFirst();
        assertEquals("tail", assertInstanceOf(com.kniazkov.cpg.tree.Declarator.class, tail).name());
        assertEquals(ComputedType.Kind.INT, CppCvQualifierTest.type(graph, tail).kind());
    }

    private static String fixture(final String name) throws Exception {
        return Files.readString(FIXTURES.resolve(name + ".cpp"));
    }
}
