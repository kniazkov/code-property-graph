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
                    } else {
                        assertEquals(List.of(parameter), DirectiveLifecycleChecks.targets(graph, variable, Relation.REFERS_TO));
                        final var type = CppCvQualifierTest.type(graph, pc);
                        assertEquals(ComputedType.Kind.POINTER, type.kind());
                        assertEquals(CvQualifiers.NONE, type.qualifiers());
                        assertEquals(ComputedType.Kind.CHAR, CppCvQualifierTest.element(graph, type).kind());
                    }
                    // Research baseline only: #365/#366/#368 must replace this gap with a resolved alias chain.
                    assertTrue(DirectiveLifecycleChecks.targets(graph, parameter, Relation.HAS_TYPE).isEmpty());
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
    void missingNameAndUnsupportedReferenceFormsRecoverAtExactPhysicalToken() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            checkRecovery(parser, "pc_missing", List.of(27), "SEMICOLON");
            // These are research observations, not the final reference grammar (#351).
            checkRecovery(parser, "direct", List.of(16), "AMPERSAND");
            checkRecovery(parser, "direct_bad", List.of(10), "AMPERSAND");
            checkRecovery(parser, "ri", List.of(11), "AMPERSAND");
            checkRecovery(parser, "ri_const", List.of(11), "AMPERSAND");
            checkRecovery(parser, "ri_ref", List.of(11, 26), "AMPERSAND");
            checkRecovery(parser, "ri_const_ref", List.of(11, 32), "AMPERSAND");
            final var original = parser.parse(fixture("ri_const"));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var declaration = assertInstanceOf(Declaration.class,
                    ((TranslationUnit) graph.root()).declarations().get(2));
                assertEquals("RI", declaration.typeName());
                assertTrue(declaration.isConst());
                final var r = declaration.declarators().getFirst();
                assertEquals("r", r.name());
                assertTrue(DirectiveLifecycleChecks.targets(graph, r, Relation.HAS_TYPE).isEmpty());
            }
        }
    }

    private static void checkRecovery(final Parser parser, final String name, final List<Integer> offsets,
                                      final String token) throws Exception {
        final String source = fixture(name);
        final var original = parser.parse(source);
        for (final Graph graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
            final var unit = (TranslationUnit) graph.root();
            final var errors = unit.declarations().stream().filter(ErrorDeclaration.class::isInstance)
                .map(ErrorDeclaration.class::cast).toList();
            assertEquals(offsets.size(), errors.size(), name);
            assertEquals(offsets.size(), DiagnosticCollector.collect(graph).size(), name);
            for (int index = 0; index < errors.size(); index++) {
                final var error = errors.get(index);
                assertEquals("expectedToken", error.code());
                assertEquals(List.of("IDENTIFIER", token), error.parameters());
                final var location = error.diagnosticFragment().orElseThrow();
                assertEquals(offsets.get(index).intValue(), location.begin().offset());
                assertEquals(offsets.get(index) + 1, location.end().offset());
                assertEquals(token.equals("AMPERSAND") ? "&" : ";", source.substring(location.begin().offset(), location.end().offset()));
                assertTrue(DirectiveLifecycleChecks.targets(graph, error, Relation.HAS_TYPE).isEmpty());
            }
            final Node tail = assertInstanceOf(Declaration.class, unit.declarations().getLast()).declarators().getFirst();
            assertEquals("tail", assertInstanceOf(com.kniazkov.cpg.tree.Declarator.class, tail).name());
            assertEquals(ComputedType.Kind.INT, CppCvQualifierTest.type(graph, tail).kind());
        }
    }

    private static String fixture(final String name) throws Exception {
        return Files.readString(FIXTURES.resolve(name + ".cpp"));
    }
}
