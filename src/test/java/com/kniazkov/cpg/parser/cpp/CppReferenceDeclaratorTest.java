/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.NodeReplacer;
import com.kniazkov.cpg.analysis.DiagnosticCodes;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.analysis.dataflow.LocalReachingDefinitions;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.DiagnosticLevel;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.AddressOf;
import com.kniazkov.cpg.tree.Assignment;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.CvQualifiers;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.ErrorDeclaration;
import com.kniazkov.cpg.tree.ErrorStatement;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.PointerSpecifier;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.ReferenceSpecifier;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import com.kniazkov.cpg.tree.cpp.ParenthesizedDeclarator;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CppReferenceDeclaratorTest {
    @Test
    void exactFixtureHasCanonicalReferenceAndReferenceToPointerWithGrouping() throws Exception {
        final String source = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/declarators/reference-prefix.cpp"));
        assertEquals("int x; int &r = x; int *p; int *(&s) = p;\n", source);
        for (final var config : List.of(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build(),
            ParserConfiguration.builder(Language.CPP03).build())) {
            try (var parser = new Parser(config)) {
                final var original = parser.parse(source);
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var unit = (TranslationUnit) graph.root();
                    final var x = item(unit.declarations().get(0));
                    final var r = item(unit.declarations().get(1));
                    final var p = item(unit.declarations().get(2));
                    final var s = item(unit.declarations().get(3));
                    assertEquals(List.of("x", "r", "p", "s"), List.of(x.name(), r.name(), p.name(), s.name()));
                    final var reference = assertInstanceOf(ReferenceSpecifier.class, r.operators().getFirst());
                    assertEquals("&", text(source, reference));
                    assertEquals("&r = x", text(source, r));
                    assertTrue(r.pointers().isEmpty());
                    assertSame(r, graph.parent(reference).orElseThrow());
                    final var group = s.group().orElseThrow();
                    assertEquals("(&s)", text(source, group));
                    assertEquals("*(&s) = p", text(source, s));
                    assertSame(s, graph.parent(s.pointers().getFirst()).orElseThrow());
                    final var nested = assertInstanceOf(ReferenceSpecifier.class, s.operators().getLast());
                    assertSame(group, graph.parent(nested).orElseThrow());
                    assertEquals(List.of(s.pointers().getFirst(), nested), s.operators());
                    assertEquals(List.of(nested), group.children(Identifiers.DECLARATOR_OPERATOR));
                    assertTrue(group.children(Identifiers.POINTER).isEmpty());
                    assertEquals(4, graph.treeNodes().stream().filter(Declarator.class::isInstance).count());
                    assertEquals(2, graph.treeNodes().stream().filter(ReferenceSpecifier.class::isInstance).count());
                    assertEquals("x", assertInstanceOf(Variable.class, r.initializer().orElseThrow()).name());
                    assertEquals("p", assertInstanceOf(Variable.class, s.initializer().orElseThrow()).name());
                    if (config.analysisMode() == ParserConfiguration.AnalysisMode.SYNTAX_ONLY) {
                        assertTrue(DirectiveLifecycleChecks.targets(graph, r, Relation.HAS_TYPE).isEmpty());
                        assertTrue(DirectiveLifecycleChecks.targets(graph, s, Relation.HAS_TYPE).isEmpty());
                    } else {
                        assertReference(graph, r, type(graph, x));
                        assertReference(graph, s, type(graph, p));
                        assertEquals(ComputedType.Kind.POINTER, type(graph, p).kind());
                        assertSame(type(graph, x), CppCvQualifierTest.element(graph, type(graph, p)));
                        assertEquals(List.of(x), DirectiveLifecycleChecks.targets(graph, r.initializer().orElseThrow(), Relation.REFERS_TO));
                        assertEquals(List.of(p), DirectiveLifecycleChecks.targets(graph, s.initializer().orElseThrow(), Relation.REFERS_TO));
                    }
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
    }

    @Test
    void independentReferenceAndPointerOperatorsApplyBaseAndCvAtCorrectLevel() throws Exception {
        final String source = "int x; int*p; int &r=x, (*plain), *&s=p, *(&t)=p, (&u)=x; const int& cv=x; int*const& fixed=p;";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var declarations = ((TranslationUnit) graph.root()).declarations();
                final var x = item(declarations.get(0));
                final var p = item(declarations.get(1));
                final var group = assertInstanceOf(Declaration.class, declarations.get(2));
                final var items = group.declarators();
                assertEquals(List.of("r", "plain", "s", "t", "u"), items.stream().map(Declarator::name).toList());
                assertEquals(1, items.get(0).operators().size());
                assertEquals(2, items.get(2).operators().size());
                assertInstanceOf(PointerSpecifier.class, items.get(2).operators().getFirst());
                assertInstanceOf(ReferenceSpecifier.class, items.get(2).operators().getLast());
                assertEquals(2, items.get(2).children(Identifiers.DECLARATOR_OPERATOR).size());
                assertTrue(items.get(2).children(Identifiers.POINTER).isEmpty());
                assertReference(graph, items.get(0), type(graph, x));
                assertSame(type(graph, p), type(graph, items.get(1)));
                assertReference(graph, items.get(2), type(graph, p));
                assertSame(type(graph, items.get(2)), type(graph, items.get(3)));
                assertSame(type(graph, items.get(0)), type(graph, items.get(4)));
                final var cv = item(declarations.get(3));
                final var fixed = item(declarations.get(4));
                final var constInt = CppCvQualifierTest.element(graph, type(graph, cv));
                assertEquals(CvQualifiers.NONE, type(graph, cv).qualifiers());
                assertEquals(CvQualifiers.CONST, constInt.qualifiers());
                assertSame(type(graph, x), CppCvQualifierTest.unqualified(graph, constInt));
                final var constPointer = CppCvQualifierTest.element(graph, type(graph, fixed));
                assertEquals(CvQualifiers.NONE, type(graph, fixed).qualifiers());
                assertEquals(CvQualifiers.CONST, constPointer.qualifiers());
                assertSame(type(graph, p), CppCvQualifierTest.unqualified(graph, constPointer));
                assertSame(type(graph, x), CppCvQualifierTest.element(graph, constPointer));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void impossibleReferenceTypeAndDirectCvAreDiagnosedAtActualOperators() throws Exception {
        final String source = "int x; const int& good=x; int& const bad=x; void& v; int &*wrong; int & &twice; int &(*inner); int tail;";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var unit = (TranslationUnit) graph.root();
                final var error = assertInstanceOf(ErrorDeclaration.class, unit.declarations().get(2));
                assertEquals(DiagnosticCodes.QUALIFIED_REFERENCE, error.code());
                assertEquals("const", source.substring(error.diagnosticFragment().orElseThrow().begin().offset(),
                    error.diagnosticFragment().orElseThrow().end().offset()));
                final var reports = DiagnosticCollector.collect(graph);
                assertEquals(5, reports.size());
                assertEquals(List.of(DiagnosticCodes.QUALIFIED_REFERENCE, DiagnosticCodes.INVALID_REFERENCE_DECLARATOR,
                    DiagnosticCodes.INVALID_REFERENCE_DECLARATOR, DiagnosticCodes.INVALID_REFERENCE_DECLARATOR,
                    DiagnosticCodes.INVALID_REFERENCE_DECLARATOR), reports.stream().map(Diagnostic::code).toList());
                assertEquals(List.of("const", "&", "*", "&", "*"), reports.stream().map(report -> text(source, report)).toList());
                assertTrue(com.kniazkov.cpg.analysis.DiagnosticMessages.forLocale(java.util.Locale.ENGLISH)
                    .format(reports.get(1)).startsWith("Invalid reference declarator"));
                assertTrue(com.kniazkov.cpg.analysis.DiagnosticMessages.forLocale(java.util.Locale.forLanguageTag("ru"))
                    .format(reports.get(1)).startsWith("Недопустимый ссылочный декларатор"));
                assertEquals(List.of("const", "REFERENCE_TO_VOID", "POINTER_TO_REFERENCE", "REFERENCE_TO_REFERENCE", "POINTER_TO_REFERENCE"),
                    reports.stream().map(report -> report.parameters().getFirst()).toList());
                for (int index = 3; index <= 6; index++) {
                    final var invalid = item(unit.declarations().get(index));
                    assertTrue(DirectiveLifecycleChecks.targets(graph, invalid, Relation.HAS_TYPE).isEmpty());
                    assertFalse(invalid.operators().isEmpty());
                }
                assertEquals(ComputedType.Kind.INT, type(graph, item(unit.declarations().getLast())).kind());
                assertEquals("tail", item(unit.declarations().getLast()).name());
            }
        }
        try (var silent = new Parser(ParserConfiguration.builder(Language.CPP03).diagnosticLevel(DiagnosticLevel.OFF).build())) {
            final var graph = silent.parse("void& v; int tail;");
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            final var unit = (TranslationUnit) graph.root();
            assertTrue(DirectiveLifecycleChecks.targets(graph, item(unit.declarations().getFirst()), Relation.HAS_TYPE).isEmpty());
            assertEquals(ComputedType.Kind.INT, type(graph, item(unit.declarations().getLast())).kind());
        }
    }

    @Test
    void malformedGroupedNameRecoversAtFileAndBlockScopeAndStrictEntryRejects() throws Exception {
        // The logical-and token is not a C++03 reference prefix.
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse("int x; int&& bad=x; int tail;");
            final var declarations = ((TranslationUnit) graph.root()).declarations();
            assertInstanceOf(ErrorDeclaration.class, declarations.get(1));
            assertEquals("tail", item(declarations.getLast()).name());
            assertTrue(graph.treeNodes().stream().noneMatch(ReferenceSpecifier.class::isInstance));
        }
        final String bad = "int *(&); int tail;";
        final var lexed = CppLexer.lex(new com.kniazkov.cpg.tree.StringSource("bad.cpp", bad));
        assertThrows(CppParser.SyntaxException.class, () -> CppParser.parse(lexed));
        for (final boolean local : List.of(false, true)) {
            final String source = local ? "void f(){ " + bad + " }" : bad;
            try (var parser = new Parser(Language.CPP03)) {
                final var original = parser.parse(source);
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var root = (TranslationUnit) graph.root();
                    final var nodes = local ? root.functions().getFirst().body().statements() : root.declarations();
                    assertEquals(2, nodes.size());
                    final var error = local ? assertInstanceOf(ErrorStatement.class, nodes.getFirst())
                        : assertInstanceOf(ErrorDeclaration.class, nodes.getFirst());
                    assertEquals("expectedToken", error.code());
                    assertEquals(List.of("IDENTIFIER", "RIGHT_PAREN"), error.parameters());
                    assertEquals(source.indexOf("&)") + 1, error.diagnosticFragment().orElseThrow().begin().offset());
                    assertEquals("tail", item(nodes.getLast()).name());
                    assertEquals(1, DiagnosticCollector.collect(graph).size());
                }
            }
        }
    }

    @Test
    void referenceDeclarationsDoNotPretendToBindOrActAsIndependentScalarStorage() throws Exception {
        final String source = "int f(){int x=1,j=7; int&r=x; r=2; &r; return x+j;}";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var function = ((TranslationUnit) graph.root()).functions().getFirst();
                final var body = function.body().statements();
                final var locals = assertInstanceOf(Declaration.class, body.getFirst()).declarators();
                final var x = locals.getFirst();
                final var j = locals.getLast();
                final var r = item(body.get(1));
                assertReference(graph, r, type(graph, x));
                final var initializer = assertInstanceOf(Variable.class, r.initializer().orElseThrow());
                assertEquals(List.of(x), DirectiveLifecycleChecks.targets(graph, initializer, Relation.REFERS_TO));
                assertTrue(graph.incoming(r, Relation.DFG_INITIALIZES).isEmpty());
                final var assignment = assertInstanceOf(Assignment.class,
                    assertInstanceOf(ExpressionStatement.class, body.get(2)).expression().orElseThrow());
                final var address = assertInstanceOf(AddressOf.class,
                    assertInstanceOf(ExpressionStatement.class, body.get(3)).expression().orElseThrow());
                for (final Node use : List.of(assignment.left(), address.operand())) {
                    assertEquals(List.of(r), DirectiveLifecycleChecks.targets(graph, use, Relation.REFERS_TO));
                    assertTrue(DirectiveLifecycleChecks.targets(graph, use, Relation.HAS_TYPE).isEmpty());
                    assertTrue(graph.incoming(use, Relation.DFG_READ).isEmpty());
                }
                assertTrue(DirectiveLifecycleChecks.targets(graph, assignment, Relation.HAS_TYPE).isEmpty());
                assertTrue(DirectiveLifecycleChecks.targets(graph, address, Relation.HAS_TYPE).isEmpty());
                final var sum = assertInstanceOf(Addition.class,
                    assertInstanceOf(Return.class, body.getLast()).expression().orElseThrow());
                assertTrue(graph.incoming(sum.left(), Relation.DFG_READ).isEmpty());
                assertEquals(Set.of(j), graph.incoming(sum.right(), Relation.DFG_READ));
                final var reads = LocalReachingDefinitions.readSites(graph, function);
                assertFalse(reads.containsKey(initializer));
                assertFalse(reads.containsKey(sum.left()));
                assertTrue(reads.containsKey(sum.right()));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void replacingNewOrderedOperatorPreservesLegacyProjectionAndRejectsConflictingRoles() {
        try (var parser = new Parser(Language.CPP03)) {
            final var root = (TranslationUnit) parser.parse("int *&r; int *(&s); int keep;").root();
            final var r = item(root.declarations().getFirst());
            final var s = item(root.declarations().get(1));
            final var ref = r.operators().getLast();
            final var pointer = new PointerSpecifier(null, false);
            final var changed = assertInstanceOf(TranslationUnit.class, NodeReplacer.replace(root, Map.of(ref, pointer)).orElseThrow());
            final var item = item(changed.declarations().getFirst());
            assertEquals(List.of(r.pointers().getFirst(), pointer), item.pointers());
            assertEquals(item.pointers(), item.children(Identifiers.POINTER));
            assertTrue(item.children(Identifiers.DECLARATOR_OPERATOR).isEmpty());
            assertSame(root.declarations().getLast(), changed.declarations().getLast());
            assertInstanceOf(ReferenceSpecifier.class, r.operators().getLast());
            final var builder = Declarator.TYPE.builder();
            assertTrue(builder.setChildren(Identifiers.POINTER, List.of(pointer)));
            assertFalse(builder.setChildren(Identifiers.DECLARATOR_OPERATOR, List.of(ref)));
            final var grouped = ParenthesizedDeclarator.TYPE.builder();
            assertTrue(grouped.setChildren(Identifiers.DECLARATOR_OPERATOR, List.of(s.operators().getLast())));
            assertFalse(grouped.setChildren(Identifiers.POINTER, List.of(pointer)));
            assertTrue(NodeReplacer.replace(root, Map.of(ref, s)).isEmpty());
            final var type = ComputedType.TYPE.builder();
            assertTrue(type.setProperty(Properties.TYPE_KIND, "REFERENCE"));
            assertTrue(type.setProperty(Properties.CONST, true));
            assertFalse(type.valid());
            assertThrows(IllegalArgumentException.class, () -> new ComputedType(ComputedType.Kind.REFERENCE, CvQualifiers.CONST));
        }
    }

    @Test
    void macroAndAlternativeReferencePrefixesPreservePhysicalOriginAndLocalCvRecovery() throws Exception {
        final String source = "#define R &\nint x; int R r=x; int bitand s=x; void f(){ int& const bad=x; int tail; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var unit = (TranslationUnit) graph.root();
                final var r = item(unit.declarations().get(1));
                final var s = item(unit.declarations().get(2));
                final var macroReference = assertInstanceOf(ReferenceSpecifier.class, r.operators().getFirst());
                final var alternativeReference = assertInstanceOf(ReferenceSpecifier.class, s.operators().getFirst());
                assertEquals("R", text(source, macroReference));
                assertEquals("bitand", text(source, alternativeReference));
                assertSame(type(graph, r), type(graph, s));
                final var expansion = CppFunctionMacroExpansionStatementTest.only(graph, macroReference, Relation.HAS_MACRO_EXPANSION);
                final var token = CppFunctionMacroExpansionStatementTest.only(graph, expansion, Relation.HAS_MACRO_TOKEN);
                final var origin = CppFunctionMacroExpansionStatementTest.only(graph, token, Relation.MACRO_TOKEN_ORIGIN);
                assertEquals("&", text(source, origin));
                final var statements = unit.functions().getFirst().body().statements();
                final var error = assertInstanceOf(ErrorStatement.class, statements.getFirst());
                assertEquals(DiagnosticCodes.QUALIFIED_REFERENCE, error.code());
                assertEquals(source.indexOf("const bad"), error.diagnosticFragment().orElseThrow().begin().offset());
                assertEquals("tail", item(statements.getLast()).name());
                assertEquals(1, DiagnosticCollector.collect(graph).size());
            }
        }
    }

    private static Declarator item(final Node node) { return assertInstanceOf(Declaration.class, node).declarators().getFirst(); }
    private static ComputedType type(final Graph graph, final Node node) { return CppCvQualifierTest.type(graph, node); }
    private static String text(final String source, final Node node) { return CppMacroArgumentCountStatementTest.text(source, node); }
    private static void assertReference(final Graph graph, final Declarator reference, final ComputedType referent) {
        final var type = type(graph, reference);
        assertEquals(ComputedType.Kind.REFERENCE, type.kind());
        assertEquals(CvQualifiers.NONE, type.qualifiers());
        assertSame(referent, CppCvQualifierTest.element(graph, type));
    }
}
