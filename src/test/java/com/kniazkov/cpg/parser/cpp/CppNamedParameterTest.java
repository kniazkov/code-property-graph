/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.Assignment;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.CvQualifiers;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppNamedParameterTest {
    @Test
    void parameterNameBoundaryAndNearestActualAliasAreIndependent() throws Exception {
        final String source = """
            typedef char *Pc;
            typedef char *Pc;
            void f(const Pc p, Pc const q, const int Pc) {}
            void g(int Pc, Pc hidden, Missing missing) {}
            void h(Pc Pc, Pc hidden) {}
            void later(Pc p) {}
            """;
        for (final var mode : List.of(ParserConfiguration.builder(Language.CPP03).build(),
            ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.REFERS_TO).build(),
            ParserConfiguration.builder(Language.CPP03).syntaxOnly().build())) {
            try (var parser = new Parser(mode)) {
                final var original = parser.parse(source);
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var unit = (TranslationUnit) graph.root();
                    final var alias = ((Declaration) unit.declarations().getFirst()).declarators().getFirst();
                    final var f = unit.functions().getFirst().parameters();
                    final var g = unit.functions().get(1).parameters();
                    final var h = unit.functions().get(2).parameters();
                    final var later = unit.functions().get(3).parameters();
                    assertEquals(List.of("p", "q", "Pc"), f.stream().map(p -> p.name().orElseThrow()).toList());
                    assertTrue(f.get(2).typeIdentifier().isEmpty());
                    for (final var parameter : List.of(f.getFirst(), f.get(1), h.getFirst(), later.getFirst())) {
                        final var token = parameter.typeIdentifier().orElseThrow();
                        assertEquals("Pc", CppMacroArgumentCountStatementTest.text(source, token));
                        assertEquals(mode.analysisMode() == ParserConfiguration.AnalysisMode.SYNTAX_ONLY ? List.of() : List.of(alias),
                            DirectiveLifecycleChecks.targets(graph, token, Relation.REFERS_TO));
                    }
                    for (final var parameter : List.of(g.get(1), g.get(2), h.get(1))) {
                        assertTrue(DirectiveLifecycleChecks.targets(graph, parameter.typeIdentifier().orElseThrow(), Relation.REFERS_TO).isEmpty());
                        assertTrue(DirectiveLifecycleChecks.targets(graph, parameter, Relation.HAS_TYPE).isEmpty());
                    }
                    if (mode.analysisMode() == ParserConfiguration.AnalysisMode.FULL) {
                        final var type = CppCvQualifierTest.type(graph, f.getFirst());
                        assertEquals(CvQualifiers.CONST, type.qualifiers());
                        assertSame(type, CppCvQualifierTest.type(graph, f.get(1)));
                        assertEquals(ComputedType.Kind.INT, CppCvQualifierTest.type(graph, f.get(2)).kind());
                        assertSame(CppCvQualifierTest.type(graph, alias), CppCvQualifierTest.type(graph, h.getFirst()));
                    } else {
                        assertTrue(DirectiveLifecycleChecks.targets(graph, f.getFirst(), Relation.HAS_TYPE).isEmpty());
                    }
                }
            }
        }
    }

    @Test
    void writingCharacterAndReassigningConstPointerAreDistinct() throws Exception {
        final String source = "typedef char *Pc; void f(const Pc p) { char c='b'; *p='a'; p=&c; p=p; *p='c'; }";
        for (final var configuration : List.of(ParserConfiguration.builder(Language.CPP03).build(),
            ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.DFG, AnalysisResult.DIAGNOSTICS).build())) {
            try (var parser = new Parser(configuration)) {
                final var original = parser.parse(source);
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var f = ((TranslationUnit) graph.root()).functions().getFirst();
                    final var p = f.parameters().getFirst();
                    final var assignments = f.body().statements().stream().filter(ExpressionStatement.class::isInstance)
                        .map(ExpressionStatement.class::cast).map(s -> (Assignment) s.expression().orElseThrow()).toList();
                    assertEquals(4, assignments.size());
                    for (final var good : List.of(assignments.getFirst(), assignments.getLast())) {
                        assertEquals(ComputedType.Kind.CHAR, CppCvQualifierTest.type(graph, good).kind());
                        assertEquals(java.util.Set.of(good.right()), graph.incoming(good, Relation.DFG_WRITE));
                    }
                    for (final var bad : assignments.subList(1,3)) {
                        assertTrue(DirectiveLifecycleChecks.targets(graph, bad, Relation.HAS_TYPE).isEmpty());
                        assertTrue(graph.incoming(bad, Relation.DFG_WRITE).isEmpty());
                    }
                    final var use = ((com.kniazkov.cpg.tree.Dereference) assignments.getLast().left()).operand();
                    assertEquals(List.of(p), DirectiveLifecycleChecks.targets(graph, use, Relation.REFERS_TO));
                    assertEquals(java.util.Set.of(p), graph.incoming(use, Relation.DFG_READ));
                    final var diagnostics = DiagnosticCollector.collect(graph);
                    assertEquals(1, diagnostics.size());
                    final var diagnostic = diagnostics.getFirst();
                    assertEquals(com.kniazkov.cpg.analysis.DiagnosticCodes.INVALID_ADDRESS_CONVERSION, diagnostic.code());
                    assertEquals(List.of("CONST_POINTER"), diagnostic.parameters());
                    assertEquals("&c", CppMacroArgumentCountStatementTest.text(source, diagnostic));
                }
            }
        }
    }
    @Test
    void sameCharacterAssignmentDoesNotInventUnknownOrConstResult() throws Exception {
        final String source = "void f(const char *q, Missing p, char c) { *q='a'; *p='b'; c='c'; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            final var f = ((TranslationUnit) graph.root()).functions().getFirst();
            final var assignments = f.body().statements().stream().map(ExpressionStatement.class::cast)
                .map(s -> (Assignment) s.expression().orElseThrow()).toList();
            assertTrue(DirectiveLifecycleChecks.targets(graph, assignments.getFirst(), Relation.HAS_TYPE).isEmpty());
            assertTrue(DirectiveLifecycleChecks.targets(graph, assignments.get(1), Relation.HAS_TYPE).isEmpty());
            assertEquals(ComputedType.Kind.CHAR, CppCvQualifierTest.type(graph, assignments.getLast()).kind());
        }
    }
    @Test
    void exactCorpusAndMacroNamedParameterPreserveActualToken() throws Exception {
        final var configuration = ParserConfiguration.builder(Language.CPP03)
            .sourceProvider(com.kniazkov.cpg.parser.SourceProvider.inMemory(java.util.Map.of("headers/cassert", "void assert(int);\n")))
            .translationUnit(new com.kniazkov.cpg.parser.TranslationUnitOptions(java.nio.file.Path.of(""),
                List.of(java.nio.file.Path.of("headers")), List.of())).build();
        try (var parser = new Parser(configuration)) {
            final String corpus = java.nio.file.Files.readString(java.nio.file.Path.of(
                "specifications/cpp/03/tests/7.1-2/t_7_1_2_001.cpp"));
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new com.kniazkov.cpg.tree.StringSource("corpus.cpp", corpus)));
            final var unit = (TranslationUnit) graph.root();
            final var f = unit.functions().stream().filter(function -> function.name().equals("f")).findFirst().orElseThrow();
            final var alias = unit.declarations().stream().filter(Declaration.class::isInstance).map(Declaration.class::cast)
                .filter(Declaration::isTypedef).findFirst().orElseThrow().declarators().getFirst();
            final var parameter = f.parameters().getFirst();
            assertEquals(List.of(alias), DirectiveLifecycleChecks.targets(graph, parameter.typeIdentifier().orElseThrow(), Relation.REFERS_TO));
            assertEquals(CvQualifiers.CONST, CppCvQualifierTest.type(graph, parameter).qualifiers());
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            final String source = "typedef char *Pc; #define TYPE Pc\nvoid f(const TYPE p) {}";
            // A directive starts its own logical line.
            final var macro = DirectiveLifecycleChecks.roundTrip(parser.parse(source.replace("; #", ";\n#")));
            final var macroUnit = (TranslationUnit) macro.root();
            final var named = macroUnit.functions().getFirst().parameters().getFirst();
            final var token = named.typeIdentifier().orElseThrow();
            assertEquals("Pc", token.name());
            assertEquals("TYPE", CppMacroArgumentCountStatementTest.text(source.replace("; #", ";\n#"), token));
            assertEquals(List.of(((Declaration) macroUnit.declarations().getFirst()).declarators().getFirst()),
                DirectiveLifecycleChecks.targets(macro, token, Relation.REFERS_TO));
            assertTrue(DiagnosticCollector.collect(macro).isEmpty());
        }
    }

    @Test
    void legacyAndReplacementKeepParameterSyntaxCompatible() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse("typedef char *Pc; void f(const Pc p) {}");
            final var unit = (TranslationUnit) graph.root();
            final var p = unit.functions().getFirst().parameters().getFirst();
            final var token = p.typeIdentifier().orElseThrow();
            final var replacement = new com.kniazkov.cpg.tree.Identifier(token.fragment().orElseThrow(), token.name());
            final var clone = (TranslationUnit) com.kniazkov.cpg.algorithms.NodeReplacer.replace(unit,
                java.util.Map.of(token, replacement)).orElseThrow();
            assertSame(replacement, clone.functions().getFirst().parameters().getFirst().typeIdentifier().orElseThrow());
            final var legacy = new com.kniazkov.cpg.tree.Parameter(p.fragment().orElseThrow(), "Pc", "const Pc", "p");
            final var roundTrip = DirectiveLifecycleChecks.roundTrip(com.kniazkov.cpg.graph.Graph.builder().setRoot(legacy).create());
            assertTrue(((com.kniazkov.cpg.tree.Parameter) roundTrip.root()).typeIdentifier().isEmpty());
            final var builder = com.kniazkov.cpg.tree.Parameter.TYPE.builder();
            assertTrue(builder.setProperty(com.kniazkov.cpg.tree.Properties.TYPE_NAME, "Pc"));
            assertTrue(builder.setChildren(com.kniazkov.cpg.tree.Identifiers.TYPE_IDENTIFIER,
                List.of(new com.kniazkov.cpg.tree.Identifier(null, "Other"))));
            assertFalse(builder.valid());
            assertTrue(builder.setChildren(com.kniazkov.cpg.tree.Identifiers.TYPE_IDENTIFIER, List.of(token)));
            assertTrue(builder.valid());
        }
    }
}
