/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.NodeReplacer;
import com.kniazkov.cpg.analysis.CppIntegralType;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.parser.TranslationUnitOptions;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.CvQualifiers;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.ErrorDeclaration;
import com.kniazkov.cpg.tree.ErrorStatement;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CppBaseTypeSpecifierTest {
    private static final String EXAMPLE = "int f() { unsigned long int n; int unsigned u; long double d; return 0; }\n";

    @Test
    void exactIssueExampleKeepsThreeDeclarationsAndActualTargetTypes() throws Exception {
        final String text = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/declarations/base-specifiers.cpp"));
        assertEquals(EXAMPLE, text);
        for (final var cfg : List.of(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build(),
            ParserConfiguration.builder(Language.CPP03).build())) {
            try (var parser = new Parser(cfg)) {
                final var original = parser.parse(new StringSource("base.cpp", text));
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var declarations = declarations(graph);
                    assertEquals(3, declarations.size());
                    final var kinds = List.of(ComputedType.Kind.UNSIGNED_LONG, ComputedType.Kind.UNSIGNED_INT, ComputedType.Kind.LONG_DOUBLE);
                    final var written = List.of("unsigned long int", "int unsigned", "long double");
                    final var canonical = List.of("unsigned long", "unsigned int", "long double");
                    final var names = List.of("n", "u", "d");
                    for (int i = 0; i < 3; i++) {
                        final var declaration = declarations.get(i);
                        assertEquals(written.get(i), declaration.typeSpelling());
                        assertEquals(canonical.get(i), declaration.typeName());
                        assertEquals(1, declaration.declarators().size());
                        final var declarator = declaration.declarators().getFirst();
                        assertEquals(names.get(i), declarator.name());
                        assertEquals(written.get(i) + " " + names.get(i) + ";",
                            CppMacroArgumentCountStatementTest.text(text, declaration));
                        if (cfg.analysisMode() == ParserConfiguration.AnalysisMode.SYNTAX_ONLY) {
                            assertTrue(DirectiveLifecycleChecks.targets(graph, declarator, Relation.HAS_TYPE).isEmpty());
                        } else {
                            assertEquals(kinds.get(i), CppLiteralKindsStatementTest.kind(graph, declarator));
                        }
                    }
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
    }

    @Test
    void everyFundamentalNameAndRankUsesTheTargetPoolWithoutCollapsingDistinctTypes() throws Exception {
        for (final var model : List.of(CppTargetDataModel.ILP32, CppTargetDataModel.LP64.withPlainCharSigned(false))) {
            final var options = TranslationUnitOptions.DEFAULT.withCppDataModel(model);
            final var cfg = ParserConfiguration.builder(Language.CPP03).translationUnit(options).build();
            final String text = "int f() { unsigned u; signed s; long l; long int l2; signed char sc; "
                + "char c; unsigned char uc; short ss; unsigned short us; wchar_t w; float ff; double dd; "
                + "long double ld; bool b; return 0; }";
            try (var parser = new Parser(cfg)) {
                final var original = parser.parse(text);
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var decl = declarations(graph);
                    final var expected = List.of("unsigned int", "int", "long", "long", "signed char", "char", "unsigned char",
                        "short", "unsigned short", "wchar_t", "float", "double", "long double", "bool");
                    assertEquals(expected, decl.stream().map(Declaration::typeName).toList());
                    final var types = decl.stream().map(d -> type(graph, d)).toList();
                    assertEquals(List.of(ComputedType.Kind.UNSIGNED_INT, ComputedType.Kind.INT, ComputedType.Kind.LONG,
                        ComputedType.Kind.LONG, ComputedType.Kind.SIGNED_CHAR, ComputedType.Kind.CHAR, ComputedType.Kind.UNSIGNED_CHAR,
                        ComputedType.Kind.SHORT, ComputedType.Kind.UNSIGNED_SHORT, ComputedType.Kind.WCHAR_T, ComputedType.Kind.FLOAT,
                        ComputedType.Kind.DOUBLE, ComputedType.Kind.LONG_DOUBLE, ComputedType.Kind.BOOL),
                        types.stream().map(ComputedType::kind).toList());
                    assertSame(types.get(2), types.get(3));
                    assertNotSame(types.get(4), types.get(5));
                    assertNotSame(types.get(4), types.get(6));
                    assertNotSame(types.get(7), types.get(8));
                    assertNotSame(types.get(1), types.get(2));
                    assertEquals(model.shortBits(), CppIntegralType.layoutForNode(graph, decl.get(7).declarators().getFirst()).orElseThrow().bits());
                    assertEquals(CppIntegralType.SIGNED_CHAR,
                        CppIntegralType.forNode(graph, decl.get(4).declarators().getFirst()).orElseThrow());
                    assertEquals(model.plainCharSigned() ? CppIntegralType.Signedness.SIGNED : CppIntegralType.Signedness.UNSIGNED,
                        CppIntegralType.layoutForNode(graph, decl.get(5).declarators().getFirst()).orElseThrow().signedness());
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
    }

    @Test
    void resultParameterAndLocalUseSameNormalizerEvenWhenWrittenThroughMacro() throws Exception {
        final String text = "#define U int unsigned\n#define L long int\nU f(U param, L rank) { unsigned int local; return 0; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("macro-type.cpp", text));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var function = ((TranslationUnit) graph.root()).functions().getFirst();
                assertEquals("U", function.returnTypeName());
                assertEquals("unsigned int", function.normalizedReturnType());
                final var param = function.parameters().getFirst();
                assertEquals("U", param.typeSpelling());
                assertEquals("unsigned int", param.typeName());
                assertEquals("unsigned int", param.normalizedType());
                final var rank = function.parameters().getLast();
                assertEquals("L", rank.typeSpelling());
                assertEquals("long", rank.normalizedType());
                assertEquals(ComputedType.Kind.LONG, CppLiteralKindsStatementTest.kind(graph, rank));
                final var local = declarations(graph).getFirst();
                assertSame(type(graph, local), CppFunctionMacroExpansionStatementTest.only(graph, function, Relation.HAS_TYPE));
                assertSame(type(graph, local), CppFunctionMacroExpansionStatementTest.only(graph, param, Relation.HAS_TYPE));
                assertFalse(DirectiveLifecycleChecks.targets(graph, function, Relation.HAS_MACRO_EXPANSION).isEmpty());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void headerCvIsPreservedEvenThroughMacroAndComputesQualifiedType() throws Exception {
        final String text = "#define CV const volatile\nCV unsigned long f(CV int p) { return 0; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(text);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var fn = ((TranslationUnit) graph.root()).functions().getFirst();
                assertEquals("CV unsigned long", fn.returnTypeName());
                assertEquals("unsigned long const volatile", fn.normalizedReturnType());
                final var p = fn.parameters().getFirst();
                assertEquals("CV int", p.typeSpelling());
                assertEquals("int const volatile", p.normalizedType());
                final var result = CppGlobalDeclarationsTest.type(graph, fn);
                final var parameter = CppGlobalDeclarationsTest.type(graph, p);
                assertEquals(ComputedType.Kind.UNSIGNED_LONG, result.kind());
                assertEquals(ComputedType.Kind.INT, parameter.kind());
                assertEquals(CvQualifiers.CONST_VOLATILE, result.qualifiers());
                assertEquals(CvQualifiers.CONST_VOLATILE, parameter.qualifiers());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
        final var header = CppParser.parseFunctionHeader(CppLexer.lex(new StringSource("int unsigned f(long signed int p)")));
        assertEquals("int unsigned", header.returnType());
        assertEquals("unsigned int", header.normalizedReturnType());
        assertEquals("long signed int", header.parameters().getFirst().typeSpelling());
        assertEquals("long", header.parameters().getFirst().normalizedType());
    }

    @Test
    void incompatibleCombinationsRecoverWithoutInventingDeclarationsOrTypes() throws Exception {
        final String text = "int f() { unsigned double a; int int b; long long c; const x; "
            + "signed bool sb; unsigned bool ub; short bool sh; long bool lb; const const int dup; return 9; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("bad-specifiers.cpp", text));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var fn = ((TranslationUnit) graph.root()).functions().getFirst();
                final var errors = fn.body().statements().subList(0, 9).stream().map(
                    node -> assertInstanceOf(ErrorStatement.class, node)).toList();
                final var ranges = List.of("unsigned double a;", "int int b;", "long long c;", "const x;",
                    "signed bool sb;", "unsigned bool ub;", "short bool sh;", "long bool lb;", "const const int dup;");
                assertEquals(ranges, errors.stream().map(node -> CppMacroArgumentCountStatementTest.text(text, node)).toList());
                assertEquals(9, DiagnosticCollector.collect(graph).size());
                for (int i = 0; i < errors.size(); i++) {
                    final var error = errors.get(i);
                    assertEquals(i == 3 ? "expectedToken" : "syntax.invalidTypeSpecifiers", error.code());
                    assertTrue(DirectiveLifecycleChecks.targets(graph, error, Relation.HAS_TYPE).isEmpty());
                    final var report = DiagnosticCollector.findings(graph).stream().filter(f -> f.anchors().contains(error)).findFirst().orElseThrow().diagnostic();
                    assertEquals(error.diagnosticFragment().orElseThrow().begin(), report.fragment().orElseThrow().begin());
                    assertEquals(error.diagnosticFragment().orElseThrow().end(), report.fragment().orElseThrow().end());
                    if (i != 3) {
                        final var range = error.diagnosticFragment().orElseThrow();
                        assertEquals(error.parameters().getFirst(), text.substring(range.begin().offset(), range.end().offset()));
                    }
                }
                assertTrue(declarations(graph).isEmpty());
                assertEquals(9, ((com.kniazkov.cpg.tree.IntegerLiteral) ((com.kniazkov.cpg.tree.Return) fn.body().statements().getLast()).expression().orElseThrow()).value());
            }
        }
    }

    @Test
    void invalidHeaderAndParameterUsePreciseErrorDeclarationAndKeepFollowingFunction() throws Exception {
        final String text = "unsigned double bad(); int bad2(signed bool p); int good() { return 1; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("bad-header.cpp", text));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var unit = (TranslationUnit) graph.root();
                assertEquals(3, unit.declarations().size());
                for (int i = 0; i < 2; i++) {
                    final var error = assertInstanceOf(ErrorDeclaration.class, unit.declarations().get(i));
                    assertEquals("syntax.invalidTypeSpecifiers", error.code());
                    final var location = error.diagnosticFragment().orElseThrow();
                    assertEquals(i == 0 ? "unsigned double" : "signed bool",
                        text.substring(location.begin().offset(), location.end().offset()));
                    assertTrue(DirectiveLifecycleChecks.targets(graph, error, Relation.HAS_TYPE).isEmpty());
                }
                assertEquals(2, DiagnosticCollector.collect(graph).size());
                assertEquals(1, DirectiveLifecycleChecks.value(graph, "good").value());
            }
        }
    }

    @Test
    void baseQualifiersComputeQualifiedTypeAndReplacementKeepsMetadata() throws Exception {
        final String text = "int f() { const volatile unsigned long n; return 0; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(text);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var declaration = declarations(graph).getFirst();
                assertEquals("unsigned long", declaration.typeName());
                assertEquals("const volatile unsigned long", declaration.typeSpelling());
                assertTrue(declaration.isConst());
                assertTrue(declaration.isVolatile());
                final var qualified = CppGlobalDeclarationsTest.type(graph, declaration.declarators().getFirst());
                assertEquals(ComputedType.Kind.UNSIGNED_LONG, qualified.kind());
                assertEquals(CvQualifiers.CONST_VOLATILE, qualified.qualifiers());
                final var originalName = declaration.declarators().getFirst();
                final var replacement = new com.kniazkov.cpg.tree.Declarator(null, "changed", List.of(), null);
                final var changed = assertInstanceOf(Declaration.class, NodeReplacer.replace(declaration, Map.of(originalName, replacement)).orElseThrow());
                assertEquals(declaration.typeName(), changed.typeName());
                assertEquals(declaration.typeSpelling(), changed.typeSpelling());
                assertTrue(changed.isConst());
                assertTrue(changed.isVolatile());
                assertEquals("n", originalName.name());
                assertSame(replacement, changed.declarators().getFirst());
            }
        }
    }

    static List<Declaration> declarations(final Graph graph) {
        final var fn = ((TranslationUnit) graph.root()).functions().getFirst();
        return fn.body().statements().stream().filter(Declaration.class::isInstance).map(Declaration.class::cast).toList();
    }

    static ComputedType type(final Graph graph, final Declaration declaration) {
        return assertInstanceOf(ComputedType.class,
            CppFunctionMacroExpansionStatementTest.only(graph, declaration.declarators().getFirst(), Relation.HAS_TYPE));
    }
}
