/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.analysis.DiagnosticCodes;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.analysis.DiagnosticMessages;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.Assignment;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.CvQualifiers;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.EqualTo;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringLiteral;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.Subscript;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

class CppStringLiteralWriteTest {
    @Test
    void exactIssueFixturePreservesSeparateOccurrencesAndReportsConstAccess() throws Exception {
        final String source = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/declarators/string-literal-write.cpp"));
        assertEquals("int f() { log(\"a\",\"a\"); \"a\"[0] = 'b'; return 1; }\n", source);
        for (final var configuration : List.of(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build(),
            ParserConfiguration.builder(Language.CPP03).build())) {
            try (var parser = new Parser(configuration)) {
                final var original = parser.parse(new StringSource("literal-write.cpp", source));
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var f = ((TranslationUnit) graph.root()).functions().getFirst();
                    final var statements = f.body().statements();
                    final var call = assertInstanceOf(NamedCall.class, ((ExpressionStatement) statements.getFirst()).expression().orElseThrow());
                    assertEquals(2, call.arguments().size());
                    final var first = assertInstanceOf(StringLiteral.class, call.arguments().getFirst());
                    final var second = assertInstanceOf(StringLiteral.class, call.arguments().getLast());
                    assertNotSame(first, second);
                    assertEquals(first.value(), second.value());
                    assertEquals(first.executionCodes(), second.executionCodes());
                    assertNotEquals(first.fragment().orElseThrow().begin(), second.fragment().orElseThrow().begin());
                    assertSame(call, graph.parent(first).orElseThrow());
                    assertSame(call, graph.parent(second).orElseThrow());
                    final var write = assertInstanceOf(Assignment.class, ((ExpressionStatement) statements.get(1)).expression().orElseThrow());
                    final var target = assertInstanceOf(Subscript.class, write.left());
                    final var third = assertInstanceOf(StringLiteral.class, target.left());
                    assertNotSame(first, third);
                    assertEquals("\"a\"[0]", CppMacroArgumentCountStatementTest.text(source, target));
                    if (configuration.analysisMode() == ParserConfiguration.AnalysisMode.SYNTAX_ONLY) {
                        assertTrue(DirectiveLifecycleChecks.targets(graph, third, Relation.HAS_TYPE).isEmpty());
                        assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                    } else {
                        final var array = CppCvQualifierTest.type(graph, first);
                        assertSame(array, CppCvQualifierTest.type(graph, second));
                        assertSame(array, CppCvQualifierTest.type(graph, third));
                        CppStringArrayTest.array(graph, first, ComputedType.Kind.CHAR, 2);
                        assertSame(CppCvQualifierTest.element(graph, array), CppCvQualifierTest.type(graph, target));
                        assertTrue(graph.edges(first).stream().noneMatch(edge -> edge.node() == second));
                        assertTrue(graph.edges(second).stream().noneMatch(edge -> edge.node() == first));
                        assertTrue(DirectiveLifecycleChecks.targets(graph, write, Relation.HAS_TYPE).isEmpty());
                        assertTrue(graph.incoming(write, Relation.DFG_WRITE).isEmpty());
                        assertTrue(graph.incoming(target, Relation.DFG_WRITE).isEmpty());
                        final var finding = DiagnosticCollector.findings(graph).getFirst();
                        assertEquals(1, DiagnosticCollector.collect(graph).size());
                        final var diagnostic = finding.diagnostic();
                        assertEquals(List.of(write), finding.anchors());
                        assertEquals(DiagnosticCodes.INVALID_STRING_LITERAL_WRITE, diagnostic.code());
                        assertEquals(Diagnostic.Phase.SEMANTIC, diagnostic.phase());
                        assertEquals(Diagnostic.Severity.ERROR, diagnostic.severity());
                        assertEquals(List.of("ASSIGNMENT", "CHAR"), diagnostic.parameters());
                        assertEquals(target.fragment().orElseThrow().begin(), diagnostic.fragment().orElseThrow().begin());
                        assertEquals(target.fragment().orElseThrow().end(), diagnostic.fragment().orElseThrow().end());
                        assertTrue(DiagnosticMessages.forLocale(Locale.ENGLISH).format(diagnostic).startsWith("Cannot modify a const string literal element"));
                        assertTrue(DiagnosticMessages.forLocale(Locale.forLanguageTag("ru")).format(diagnostic).startsWith("Нельзя изменить"));
                    }
                    assertInstanceOf(Return.class, statements.getLast());
                }
            }
        }
    }

    @Test
    void groupedCommutedCompoundAndUnknownRhsWritesDoNotBecomeValid() throws Exception {
        final String source = "int f(){ (\"a\"[0]) = unknown; 0[\"a\"]='b'; (\"a\")[0]+=1; ++(L\"a\"[0]); "
            + "\"a\"[0]; \"a\"==\"a\"; return 1; }";
        try (var parser = new Parser(Language.CPP03); var workers = java.util.concurrent.Executors.newSingleThreadExecutor()) {
            final var original = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("grouped.cpp", source)));
            final var graph = com.kniazkov.cpg.analysis.GraphPassGroup.run(original,
                List.of(new com.kniazkov.cpg.analysis.ExpressionTypePass()), workers);
            final var statements = ((TranslationUnit) graph.root()).functions().getFirst().body().statements();
            final var diagnostics = DiagnosticCollector.collect(graph);
            assertEquals(List.of("ASSIGNMENT", "ASSIGNMENT", "ADDITION_ASSIGNMENT", "PRE_INCREMENT"),
                diagnostics.stream().map(item -> item.parameters().getFirst()).toList());
            assertTrue(diagnostics.stream().allMatch(item -> item.code().equals(DiagnosticCodes.INVALID_STRING_LITERAL_WRITE)));
            assertEquals(List.of("\"a\"[0]", "0[\"a\"]", "(\"a\")[0]", "L\"a\"[0]"),
                diagnostics.stream().map(item -> CppMacroArgumentCountStatementTest.text(source, item)).toList());
            for (int i = 0; i < 4; i++) {
                final Node site = ((ExpressionStatement) statements.get(i)).expression().orElseThrow();
                assertTrue(DirectiveLifecycleChecks.targets(graph, site, Relation.HAS_TYPE).isEmpty());
                assertTrue(graph.incoming(site, Relation.DFG_WRITE).isEmpty());
            }
            final var read = assertInstanceOf(Subscript.class, ((ExpressionStatement) statements.get(4)).expression().orElseThrow());
            assertEquals(CvQualifiers.CONST, CppCvQualifierTest.type(graph, read).qualifiers());
            assertEquals(BigInteger.valueOf(97), graph.property(read, Properties.STRING_ELEMENT_CODE).orElseThrow());
            final var equality = assertInstanceOf(EqualTo.class, ((ExpressionStatement) statements.get(5)).expression().orElseThrow());
            assertNotSame(equality.left(), equality.right());
            assertSame(CppCvQualifierTest.type(graph, equality.left()), CppCvQualifierTest.type(graph, equality.right()));
            assertTrue(graph.property(equality, Properties.CONSTANT_VALUE).isEmpty());
            assertTrue(graph.property(equality, Properties.BOOLEAN_CONSTANT_VALUE).isEmpty());
            assertInstanceOf(Return.class, statements.getLast());
        }
    }

    @Test
    void macroOccurrencesAndRawOnlyWideLiteralKeepTheSameConstPolicy() throws Exception {
        final String source = "#define S \"a\"\nint f(){ log(S,S); S[0]='b'; L\"\\xD800\"[0]=L'A'; return 1; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("macro-write.cpp", source)));
            final var statements = ((TranslationUnit) graph.root()).functions().getFirst().body().statements();
            final var call = assertInstanceOf(NamedCall.class, ((ExpressionStatement) statements.getFirst()).expression().orElseThrow());
            final var first = assertInstanceOf(StringLiteral.class, call.arguments().getFirst());
            final var second = assertInstanceOf(StringLiteral.class, call.arguments().getLast());
            assertNotSame(first, second);
            assertSame(CppCvQualifierTest.type(graph, first), CppCvQualifierTest.type(graph, second));
            assertNotSame(CppFunctionMacroExpansionStatementTest.only(graph, first, Relation.HAS_MACRO_EXPANSION),
                CppFunctionMacroExpansionStatementTest.only(graph, second, Relation.HAS_MACRO_EXPANSION));
            final var diagnostics = DiagnosticCollector.collect(graph);
            assertEquals(List.of("CHAR", "WCHAR_T"), diagnostics.stream().map(item -> item.parameters().getLast()).toList());
            assertEquals(List.of("S[0]", "L\"\\xD800\"[0]"),
                diagnostics.stream().map(item -> CppMacroArgumentCountStatementTest.text(source, item)).toList());
            assertTrue(diagnostics.stream().allMatch(item -> item.code().equals(DiagnosticCodes.INVALID_STRING_LITERAL_WRITE)));
            final var wide = assertInstanceOf(Subscript.class, ((Assignment) ((ExpressionStatement) statements.get(2))
                .expression().orElseThrow()).left());
            assertTrue(assertInstanceOf(StringLiteral.class, wide.left()).decodedValue().isEmpty());
            assertEquals(CvQualifiers.CONST, CppCvQualifierTest.type(graph, wide).qualifiers());
        }
    }

    @Test
    void mutableArrayIsNotTheLiteralEvenWhenItsWrittenInitializerIsAString() throws Exception {
        final String source = "int f(){ char a[2] = \"a\"; a[0]='b'; a[0]; return 1; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("mutable.cpp", source));
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var statements = ((TranslationUnit) graph.root()).functions().getFirst().body().statements();
                final var declaration = assertInstanceOf(Declaration.class, statements.getFirst());
                final var a = declaration.declarators().getFirst();
                final var literal = assertInstanceOf(StringLiteral.class, a.initializer().orElseThrow());
                final var array = CppCvQualifierTest.type(graph, a);
                assertEquals(BigInteger.valueOf(2), array.arrayBound().orElseThrow());
                final var element = CppCvQualifierTest.element(graph, array);
                assertEquals(ComputedType.Kind.CHAR, element.kind());
                assertEquals(CvQualifiers.NONE, element.qualifiers());
                assertNotSame(array, CppCvQualifierTest.type(graph, literal));
                assertEquals(CvQualifiers.CONST, CppCvQualifierTest.element(graph, CppCvQualifierTest.type(graph, literal)).qualifiers());
                final var write = assertInstanceOf(Assignment.class, ((ExpressionStatement) statements.get(1)).expression().orElseThrow());
                final var target = assertInstanceOf(Subscript.class, write.left());
                final var name = assertInstanceOf(Variable.class, target.left());
                assertEquals(List.of(a), DirectiveLifecycleChecks.targets(graph, name, Relation.REFERS_TO));
                assertSame(array, CppCvQualifierTest.type(graph, name));
                assertSame(element, CppCvQualifierTest.type(graph, target));
                assertTrue(graph.property(target, Properties.STRING_ELEMENT_CODE).isEmpty());
                assertTrue(DiagnosticCollector.collect(graph).stream().noneMatch(item -> item.code().equals(DiagnosticCodes.INVALID_STRING_LITERAL_WRITE)));
                // The written initializer is known, but copying/element writes and general lvalue analysis are separate tasks.
                assertTrue(DirectiveLifecycleChecks.targets(graph, write, Relation.HAS_TYPE).isEmpty());
            }
        }
    }
}
