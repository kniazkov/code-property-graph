/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.CvQualifiers;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.CppTypeId;
import com.kniazkov.cpg.tree.cpp.Sizeof;
import com.kniazkov.cpg.tree.cpp.StaticCast;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppExplicitTypeIdTest {
    @Test
    void exactFixtureRetainsActualNamedTargetAndSeparateOperand() throws Exception {
        final String source = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/lookup/static-cast.cpp"));
        assertEquals("typedef int T; int f() { return static_cast<T>(2); }\n", source);
        for (final var configuration : List.of(ParserConfiguration.builder(Language.CPP03).build(),
            ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.HAS_TYPE, AnalysisResult.REFERS_TO).build(),
            ParserConfiguration.builder(Language.CPP03).syntaxOnly().build())) {
            try (var parser = new Parser(configuration)) {
                final var original = parser.parse(source);
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var unit = (TranslationUnit) graph.root();
                    final var alias = ((Declaration) unit.declarations().getFirst()).declarators().getFirst();
                    final var cast = assertInstanceOf(StaticCast.class, ((Return) unit.functions().getFirst()
                        .body().statements().getFirst()).expression().orElseThrow());
                    final var target = cast.target();
                    assertEquals("T", target.spelling());
                    final var name = target.typeIdentifier().orElseThrow();
                    assertEquals("T", CppMacroArgumentCountStatementTest.text(source, name));
                    assertEquals("static_cast<T>(2)", CppMacroArgumentCountStatementTest.text(source, cast));
                    assertEquals("2", CppMacroArgumentCountStatementTest.text(source, cast.operand()));
                    assertEquals(2, assertInstanceOf(IntegerLiteral.class, cast.operand()).value());
                    assertSame(cast, graph.parent(target).orElseThrow());
                    assertSame(cast, graph.parent(cast.operand()).orElseThrow());
                    assertTrue(target.declarator().isEmpty());
                    if (configuration.analysisMode() == ParserConfiguration.AnalysisMode.SYNTAX_ONLY) {
                        assertTrue(DirectiveLifecycleChecks.targets(graph, name, Relation.REFERS_TO).isEmpty());
                        assertTrue(DirectiveLifecycleChecks.targets(graph, target, Relation.HAS_TYPE).isEmpty());
                    } else {
                        assertEquals(List.of(alias), DirectiveLifecycleChecks.targets(graph, name, Relation.REFERS_TO));
                        assertSame(CppCvQualifierTest.type(graph, alias), CppCvQualifierTest.type(graph, target));
                        assertSame(CppCvQualifierTest.type(graph, target), CppCvQualifierTest.type(graph, cast.operand()));
                    }
                    noCastInference(graph, cast);
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
    }

    @Test
    void fundamentalTargetAndActualCorpusAreSyntacticNotInferredConversions() throws Exception {
        final String corpus = Files.readString(Path.of("specifications/cpp/03/tests/8.1-1/t_8_1_1_001.cpp"));
        final var configuration = ParserConfiguration.builder(Language.CPP03)
            .sourceProvider(com.kniazkov.cpg.parser.SourceProvider.inMemory(java.util.Map.of("headers/cassert", "void assert(int);\n")))
            .translationUnit(new com.kniazkov.cpg.parser.TranslationUnitOptions(Path.of(""), List.of(Path.of("headers")), List.of())).build();
        try (var parser = new Parser(configuration)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new com.kniazkov.cpg.tree.StringSource("corpus.cpp", corpus)));
            final var cast = graph.treeNodes().stream().filter(StaticCast.class::isInstance).map(StaticCast.class::cast).findFirst().orElseThrow();
            assertEquals("int", cast.target().typeName());
            assertTrue(cast.target().typeIdentifier().isEmpty());
            assertEquals(ComputedType.Kind.INT, CppCvQualifierTest.type(graph, cast.target()).kind());
            assertEquals(ComputedType.Kind.DOUBLE, CppCvQualifierTest.type(graph, cast.operand()).kind());
            assertEquals("static_cast<int>(d)", CppMacroArgumentCountStatementTest.text(corpus, cast));
            noCastInference(graph, cast);
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            final var literal = (StaticCast) DirectiveLifecycleChecks.expression(parser.parse("int f(){return static_cast<int>(2);}"), "f");
            assertEquals("int", literal.target().spelling());
            assertEquals(2, ((IntegerLiteral) literal.operand()).value());
        }
    }

    @Test
    void aliasCvAndAbstractModifiersReuseCanonicalTypes() throws Exception {
        final String source = """
            typedef int T; typedef char *P; typedef int A[3]; typedef int &RI;
            int f(int n, int *p) {
                static_cast<const P>(p);
                static_cast<const A>(p);
                static_cast<RI>(n);
                static_cast<const RI&>(n);
                static_cast<T (*)[3]>(p);
                return sizeof(const T*);
            }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(source));
            final var unit = (TranslationUnit) graph.root();
            final var f = unit.functions().getFirst();
            final var statements = f.body().statements();
            final var casts = statements.subList(0, 5).stream().map(ExpressionStatement.class::cast)
                .map(s -> (StaticCast) s.expression().orElseThrow()).toList();
            final var p = CppCvQualifierTest.type(graph, casts.getFirst().target());
            assertEquals(ComputedType.Kind.POINTER, p.kind());
            assertEquals(CvQualifiers.CONST, p.qualifiers());
            assertEquals(CvQualifiers.NONE, CppCvQualifierTest.element(graph, p).qualifiers());
            assertEquals(ComputedType.Kind.CHAR, CppCvQualifierTest.element(graph, p).kind());
            final var array = CppCvQualifierTest.type(graph, casts.get(1).target());
            assertEquals(ComputedType.Kind.ARRAY, array.kind());
            assertEquals(BigInteger.valueOf(3), array.arrayBound().orElseThrow());
            assertEquals(CvQualifiers.CONST, CppCvQualifierTest.element(graph, array).qualifiers());
            final var ref = CppCvQualifierTest.type(graph, casts.get(2).target());
            assertEquals(ComputedType.Kind.REFERENCE, ref.kind());
            assertSame(CppCvQualifierTest.type(graph, ((Declaration) unit.declarations().get(3)).declarators().getFirst()), ref);
            final var cref = CppCvQualifierTest.type(graph, casts.get(3).target());
            assertEquals(ComputedType.Kind.REFERENCE, cref.kind());
            assertEquals(CvQualifiers.CONST, CppCvQualifierTest.element(graph, cref).qualifiers());
            final var nested = CppCvQualifierTest.type(graph, casts.get(4).target());
            assertEquals(ComputedType.Kind.POINTER, nested.kind());
            assertEquals(BigInteger.valueOf(3), CppCvQualifierTest.element(graph, nested).arrayBound().orElseThrow());
            final var size = (Sizeof) ((Return) statements.getLast()).expression().orElseThrow();
            final var target = size.typeId().orElseThrow();
            assertEquals("const T*", target.spelling());
            assertEquals(CvQualifiers.CONST, CppCvQualifierTest.element(graph, CppCvQualifierTest.type(graph, target)).qualifiers());
            assertEquals(BigInteger.valueOf(8), graph.property(size, Properties.UNSIGNED_CONSTANT_VALUE).orElseThrow());
            casts.forEach(c -> noCastInference(graph, c));
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        }
    }

    @Test
    void shadowedMissingAndConflictingTypeEvidenceNeverFallsBackToValue() throws Exception {
        final String source = """
            typedef int T;
            int f(int T){ static_cast<T>(2); return sizeof(const T*); }
            int g(){ static_cast<Missing>(2); return sizeof(const Missing*); }
            typedef double T;
            int h(){ return static_cast<T>(2); }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(source));
            for (final var target : graph.treeNodes().stream().filter(CppTypeId.class::isInstance).map(CppTypeId.class::cast).toList()) {
                assertTrue(DirectiveLifecycleChecks.targets(graph, target.typeIdentifier().orElseThrow(), Relation.REFERS_TO).isEmpty());
                assertTrue(DirectiveLifecycleChecks.targets(graph, target, Relation.HAS_TYPE).isEmpty());
            }
            final var casts = graph.treeNodes().stream().filter(StaticCast.class::isInstance).map(StaticCast.class::cast).toList();
            assertEquals(3, casts.size());
            casts.forEach(c -> noCastInference(graph, c));
            final var sizes = graph.treeNodes().stream().filter(Sizeof.class::isInstance).map(Sizeof.class::cast).toList();
            assertEquals(2, sizes.size());
            for (final var size : sizes) {
                assertTrue(size.typeId().isPresent());
                assertTrue(size.expression().isEmpty());
                assertTrue(graph.property(size, Properties.UNSIGNED_CONSTANT_VALUE).isEmpty());
            }
            assertEquals(1, DiagnosticCollector.collect(graph).size());
        }
    }

    @Test
    void targetTypeIdDoesNotExecuteItsBoundButActualOperandCallIsRetained() throws Exception {
        final String source = "int g(){return 3;} int f(int *p){static_cast<int (*)[g()]>(p); return static_cast<int>(g());}";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(source));
            final var unit = (TranslationUnit) graph.root();
            final var calls = graph.treeNodes().stream().filter(NamedCall.class::isInstance).map(NamedCall.class::cast).toList();
            assertEquals(2, calls.size());
            final var bound = calls.stream().filter(c -> graph.parent(c).orElseThrow() instanceof com.kniazkov.cpg.tree.ArraySpecifier).findFirst().orElseThrow();
            final var operand = calls.stream().filter(c -> graph.parent(c).orElseThrow() instanceof StaticCast).findFirst().orElseThrow();
            assertTrue(DirectiveLifecycleChecks.targets(graph, bound, Relation.CALLS).isEmpty());
            assertEquals(List.of(unit.functions().getFirst()), DirectiveLifecycleChecks.targets(graph, operand, Relation.CALLS));
            assertTrue(graph.edges(bound).stream().noneMatch(e -> e.relation().name().startsWith("CFG_") || e.relation().isDataFlow()));
        }
    }

    @Test
    void strictDelimitersRecoveryAndLegacySchema() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final String source = "int f(){ static_cast<int x>(2); return 3; } int g(){return 4;}";
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(source));
            final var diagnostic = DiagnosticCollector.collect(graph).getFirst();
            assertEquals("expectedToken", diagnostic.code());
            assertEquals(List.of("abstract declarator", "IDENTIFIER"), diagnostic.parameters());
            assertEquals("x", CppMacroArgumentCountStatementTest.text(source, diagnostic));
            assertEquals(1, DiagnosticCollector.collect(graph).size());
            final var f = ((TranslationUnit) graph.root()).functions().getFirst();
            assertInstanceOf(com.kniazkov.cpg.tree.ErrorStatement.class, f.body().statements().getFirst());
            assertEquals(3, assertInstanceOf(IntegerLiteral.class,
                assertInstanceOf(Return.class, f.body().statements().getLast()).expression().orElseThrow()).value());
            assertEquals(4, DirectiveLifecycleChecks.value(graph, "g").value());
            final var good = parser.parse("typedef int T; int f(){return static_cast<T>(2);}");
            final var cast = (StaticCast) DirectiveLifecycleChecks.expression(good, "f");
            final var name = cast.target().typeIdentifier().orElseThrow();
            final var replacement = new com.kniazkov.cpg.tree.Identifier(name.fragment().orElseThrow(), name.name());
            final var replaced = com.kniazkov.cpg.algorithms.NodeReplacer.replace(cast, java.util.Map.of(name, replacement)).orElseThrow();
            assertSame(replacement, ((StaticCast) replaced).target().typeIdentifier().orElseThrow());
            final var old = new CppTypeId(cast.target().fragment().orElseThrow(), "T", "T", CvQualifiers.NONE, null);
            final var legacy = DirectiveLifecycleChecks.roundTrip(Graph.builder().setRoot(old).create());
            assertTrue(((CppTypeId) legacy.root()).typeIdentifier().isEmpty());
            final var builder = CppTypeId.TYPE.builder();
            assertTrue(builder.setProperty(Properties.TYPE_NAME, "T"));
            assertTrue(builder.setChildren(Identifiers.TYPE_IDENTIFIER, List.of(new com.kniazkov.cpg.tree.Identifier(null, "Other"))));
            assertFalse(builder.valid());
            assertTrue(builder.setChildren(Identifiers.TYPE_IDENTIFIER, List.of(name)));
            assertTrue(builder.valid());
            final var castBuilder = StaticCast.TYPE.builder();
            assertTrue(castBuilder.setChildren(Identifiers.CPP_TYPE_ID, List.of(cast.target())));
            assertFalse(castBuilder.valid());
            assertTrue(castBuilder.setChildren(Identifiers.OPERAND, List.of(cast.operand())));
            assertTrue(castBuilder.valid());
        }
    }

    @Test
    void explicitTypeDamageAndDelimitersKeepTheChosenSyntax() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final String source = "typedef int &R; int f(int n){static_cast<R*>(n); return 0;}";
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(source));
            final var cast = graph.treeNodes().stream().filter(StaticCast.class::isInstance).map(StaticCast.class::cast).findFirst().orElseThrow();
            assertEquals("R*", cast.target().spelling());
            assertTrue(DirectiveLifecycleChecks.targets(graph, cast.target(), Relation.HAS_TYPE).isEmpty());
            assertEquals(1, DirectiveLifecycleChecks.targets(graph, cast.target().typeIdentifier().orElseThrow(), Relation.REFERS_TO).size());
            final var report = DiagnosticCollector.collect(graph).getFirst();
            assertEquals("type.invalidReferenceDeclarator", report.code());
            assertEquals(List.of("POINTER_TO_REFERENCE"), report.parameters());
            assertEquals("*", CppMacroArgumentCountStatementTest.text(source, report));
            noCastInference(graph, cast);

            for (final String header : List.of("static_cast<int(2);", "static_cast<int>(2;")) {
                final String damaged = "int f(){" + header + "return 3;} int g(){return 4;}";
                final var recovered = DirectiveLifecycleChecks.roundTrip(parser.parse(damaged));
                final var errors = DiagnosticCollector.collect(recovered);
                assertEquals(1, errors.size());
                assertEquals("expectedToken", errors.getFirst().code());
                assertTrue(errors.getFirst().fragment().isPresent());
                if (header.contains(">(2;")) {
                    assertEquals(List.of("RIGHT_PAREN", "SEMICOLON"), errors.getFirst().parameters());
                    assertEquals(";", CppMacroArgumentCountStatementTest.text(damaged, errors.getFirst()));
                }
                assertEquals(4, DirectiveLifecycleChecks.value(recovered, "g").value());
                final var function = ((TranslationUnit) recovered.root()).functions().getFirst();
                assertEquals(3, ((IntegerLiteral) ((Return) function.body().statements().getLast()).expression().orElseThrow()).value());
            }
        }
    }

    @Test
    void generatedNamedTargetAndArithmeticParentPreserveSyntax() throws Exception {
        final String source = "typedef int T;\n#define TY T\nint f(){return sizeof(const TY*)+static_cast<TY>(2);}";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(source));
            final var addition = assertInstanceOf(com.kniazkov.cpg.tree.Addition.class, DirectiveLifecycleChecks.expression(graph, "f"));
            final var target = assertInstanceOf(StaticCast.class, addition.right()).target();
            final var size = assertInstanceOf(Sizeof.class, addition.left());
            final var alias = ((Declaration) ((TranslationUnit) graph.root()).declarations().getFirst()).declarators().getFirst();
            for (final var typeId : List.of(target, size.typeId().orElseThrow())) {
                final var name = typeId.typeIdentifier().orElseThrow();
                assertEquals("TY", CppMacroArgumentCountStatementTest.text(source, name));
                assertEquals("T", name.name());
                assertEquals(List.of(alias), DirectiveLifecycleChecks.targets(graph, name, Relation.REFERS_TO));
                assertEquals(1, DirectiveLifecycleChecks.targets(graph, name, Relation.HAS_MACRO_EXPANSION).size());
            }
            assertEquals(BigInteger.valueOf(8), graph.property(size, Properties.UNSIGNED_CONSTANT_VALUE).orElseThrow());
            assertTrue(DirectiveLifecycleChecks.targets(graph, addition, Relation.HAS_TYPE).isEmpty());
        }
    }

    private static void noCastInference(final Graph graph, final StaticCast cast) {
        assertTrue(DirectiveLifecycleChecks.targets(graph, cast, Relation.HAS_TYPE).isEmpty());
        assertTrue(DirectiveLifecycleChecks.targets(graph, cast, Relation.HAS_CONVERSION).isEmpty());
        assertTrue(DirectiveLifecycleChecks.targets(graph, cast, Relation.CALLS).isEmpty());
        assertTrue(graph.property(cast, Properties.CONSTANT_VALUE).isEmpty());
        assertTrue(graph.property(cast, Properties.UNSIGNED_CONSTANT_VALUE).isEmpty());
    }
}
