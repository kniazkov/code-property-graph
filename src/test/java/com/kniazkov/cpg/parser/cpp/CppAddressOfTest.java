/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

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
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.Assignment;
import com.kniazkov.cpg.tree.BooleanLiteral;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.CvQualifiers;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Dereference;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.ImplicitConversion;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CppAddressOfTest {
    @Test
    void issueFixtureResolvesExactAddressedNamesAndCanonicalPointerAssignment() throws Exception {
        final String source = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/declarators/address-of.cpp"));
        assertEquals("int f() { int a, b; int *p = &a; p = &b; return 0; }\n", source);
        for (final var config : List.of(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build(),
            ParserConfiguration.builder(Language.CPP03).build())) {
            try (var parser = new Parser(config)) {
                final var original = parser.parse(source);
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var function = ((TranslationUnit) graph.root()).functions().getFirst();
                    final var body = function.body().statements();
                    final var values = assertInstanceOf(Declaration.class, body.getFirst()).declarators();
                    final var a = values.get(0);
                    final var b = values.get(1);
                    final var p = assertInstanceOf(Declaration.class, body.get(1)).declarators().getFirst();
                    final var first = assertInstanceOf(AddressOf.class, p.initializer().orElseThrow());
                    final var assignment = assertInstanceOf(Assignment.class,
                        assertInstanceOf(ExpressionStatement.class, body.get(2)).expression().orElseThrow());
                    final var second = assertInstanceOf(AddressOf.class, assignment.right());
                    final var av = assertInstanceOf(Variable.class, first.operand());
                    final var bv = assertInstanceOf(Variable.class, second.operand());
                    final var pv = assertInstanceOf(Variable.class, assignment.left());
                    assertEquals(List.of("a", "b", "p"), List.of(a.name(), b.name(), p.name()));
                    assertEquals(List.of("a", "b", "p"), List.of(av.name(), bv.name(), pv.name()));
                    assertEquals("*", text(source, p.pointers().getFirst()));
                    assertEquals("&a", text(source, first));
                    assertEquals("&b", text(source, second));
                    assertEquals("p = &b", text(source, assignment));
                    if (config.analysisMode() == ParserConfiguration.AnalysisMode.SYNTAX_ONLY) {
                        assertTrue(DirectiveLifecycleChecks.targets(graph, first, Relation.HAS_TYPE).isEmpty());
                    } else {
                        assertEquals(List.of(a), DirectiveLifecycleChecks.targets(graph, av, Relation.REFERS_TO));
                        assertEquals(List.of(b), DirectiveLifecycleChecks.targets(graph, bv, Relation.REFERS_TO));
                        assertEquals(List.of(p), DirectiveLifecycleChecks.targets(graph, pv, Relation.REFERS_TO));
                        final var pointer = type(graph, p);
                        assertEquals(ComputedType.Kind.POINTER, pointer.kind());
                        assertSame(pointer, type(graph, first));
                        assertSame(pointer, type(graph, second));
                        assertSame(pointer, type(graph, assignment));
                        final var scalar = CppCvQualifierTest.element(graph, pointer);
                        assertSame(scalar, type(graph, a));
                        assertSame(scalar, type(graph, b));
                        assertEquals(ComputedType.Kind.INT, scalar.kind());
                        assertEquals(Set.of(first), graph.incoming(p, Relation.DFG_INITIALIZES));
                        assertEquals(Set.of(second), graph.incoming(assignment, Relation.DFG_WRITE));
                        assertTrue(graph.incoming(av, Relation.DFG_READ).isEmpty());
                        assertTrue(graph.incoming(bv, Relation.DFG_READ).isEmpty());
                        assertTrue(DirectiveLifecycleChecks.targets(graph, p, Relation.HAS_CONVERSION).isEmpty());
                    }
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
    }

    @Test
    void constQualificationIsOnPointeeAndOnlyProvenImmediateCvAdditionConverts() throws Exception {
        final String source = """
            void f() {
                const int c=1; int i=2; int *const fixed=&i; const int *pc=&c;
                const int *widen=&i; widen=&i; const int *const both=&i;
                fixed=&i; int *bad=&c; int *other; other=&c; double d; other=&d;
                int **pp=&other; const int **unsafe=&other; *(&i)=3;
            }
            """;
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var body = ((TranslationUnit) graph.root()).functions().getFirst().body().statements();
                final var c = declaration(body.get(0));
                final var i = declaration(body.get(1));
                final var fixed = declaration(body.get(2));
                final var pc = declaration(body.get(3));
                final var widen = declaration(body.get(4));
                final var changed = expression(body.get(5), Assignment.class);
                final var both = declaration(body.get(6));
                final var fixedAssignment = expression(body.get(7), Assignment.class);
                final var bad = declaration(body.get(8));
                final var other = declaration(body.get(9));
                final var drop = expression(body.get(10), Assignment.class);
                final var mismatch = expression(body.get(12), Assignment.class);
                final var pp = declaration(body.get(13));
                final var unsafe = declaration(body.get(14));
                final var direct = expression(body.get(15), Assignment.class);
                assertEquals(CvQualifiers.CONST, type(graph, fixed).qualifiers());
                assertSame(type(graph, i), CppCvQualifierTest.element(graph, type(graph, fixed)));
                assertSame(type(graph, c), CppCvQualifierTest.element(graph, type(graph, pc)));
                assertEquals(CvQualifiers.CONST, type(graph, c).qualifiers());
                assertEquals(CvQualifiers.NONE, type(graph, pc).qualifiers());
                assertEquals(CvQualifiers.NONE, type(graph, fixed.initializer().orElseThrow()).qualifiers());
                assertSame(type(graph, pc), type(graph, pc.initializer().orElseThrow()));
                assertSame(type(graph, i), CppCvQualifierTest.element(graph, type(graph, widen.initializer().orElseThrow())));
                assertConversion(graph, widen, widen.initializer().orElseThrow(), type(graph, pc));
                assertConversion(graph, both, both.initializer().orElseThrow(), type(graph, pc));
                assertConversion(graph, changed, changed.right(), type(graph, pc));
                assertSame(type(graph, pc), type(graph, changed));
                assertTrue(DirectiveLifecycleChecks.targets(graph, fixed, Relation.HAS_CONVERSION).isEmpty());
                assertTrue(DirectiveLifecycleChecks.targets(graph, pc, Relation.HAS_CONVERSION).isEmpty());
                assertSame(type(graph, pp), type(graph, pp.initializer().orElseThrow()));
                assertSame(type(graph, other), CppCvQualifierTest.element(graph, type(graph, pp)));
                assertTrue(DirectiveLifecycleChecks.targets(graph, unsafe, Relation.HAS_CONVERSION).isEmpty());
                assertNotSame(type(graph, unsafe), type(graph, unsafe.initializer().orElseThrow()));
                for (final Node invalid : List.of(fixedAssignment, drop, mismatch)) {
                    assertTrue(DirectiveLifecycleChecks.targets(graph, invalid, Relation.HAS_TYPE).isEmpty());
                    assertTrue(DirectiveLifecycleChecks.targets(graph, invalid, Relation.HAS_CONVERSION).isEmpty());
                }
                assertTrue(DirectiveLifecycleChecks.targets(graph, bad, Relation.HAS_CONVERSION).isEmpty());
                final var reports = DiagnosticCollector.collect(graph);
                assertEquals(4, reports.size());
                assertEquals(List.of("CONST_POINTER", "REMOVE_CV", "REMOVE_CV", "DIFFERENT_POINTEE"),
                    reports.stream().map(report -> report.parameters().getFirst()).toList());
                assertTrue(reports.stream().allMatch(report -> report.code().equals(DiagnosticCodes.INVALID_ADDRESS_CONVERSION)
                    && report.phase() == Diagnostic.Phase.SEMANTIC));
                assertEquals(List.of("&i", "&c", "&c", "&d"), reports.stream().map(report -> text(source, report)).toList());
                assertSame(type(graph, i), type(graph, direct.left()));
                assertSame(type(graph, i), type(graph, direct));
            }
        }
    }

    @Test
    void invalidAddressOfLiteralRetainsSyntaxPhysicalRangeProvenanceAndFollowingExpression() throws Exception {
        final String source = "#define T true\n#define BAD &true\nvoid f(){ &true; &T; BAD; &42; int tail=2; tail=3; }\n";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var body = ((TranslationUnit) graph.root()).functions().getFirst().body().statements();
                final var reports = DiagnosticCollector.collect(graph);
                assertEquals(4, reports.size());
                for (int index = 0; index < 4; index++) {
                    final var address = expression(body.get(index), AddressOf.class);
                    final var literal = address.operand();
                    if (index < 3) {
                        assertTrue(assertInstanceOf(BooleanLiteral.class, literal).value());
                        assertEquals(ComputedType.Kind.BOOL, type(graph, literal).kind());
                    } else {
                        assertEquals(42, assertInstanceOf(IntegerLiteral.class, literal).value());
                        assertEquals(ComputedType.Kind.INT, type(graph, literal).kind());
                    }
                    assertTrue(DirectiveLifecycleChecks.targets(graph, address, Relation.HAS_TYPE).isEmpty());
                    final var report = reports.get(index);
                    assertEquals(DiagnosticCodes.INVALID_ADDRESS_OF, report.code());
                    assertEquals(Diagnostic.Phase.SEMANTIC, report.phase());
                    assertTrue(com.kniazkov.cpg.analysis.DiagnosticMessages.forLocale(java.util.Locale.ENGLISH)
                        .format(report).startsWith("Cannot take the address"));
                    assertTrue(com.kniazkov.cpg.analysis.DiagnosticMessages.forLocale(java.util.Locale.forLanguageTag("ru"))
                        .format(report).startsWith("Нельзя взять адрес"));
                    assertEquals(List.of(index == 3 ? "INT" : "BOOL"), report.parameters());
                    assertEquals(List.of("&true", "&T", "BAD", "&42").get(index), text(source, address));
                    sameRange(address, report);
                    if (index == 1 || index == 2) {
                        final var expansion = CppFunctionMacroExpansionStatementTest.only(graph, literal, Relation.HAS_MACRO_EXPANSION);
                        final var tokens = DirectiveLifecycleChecks.targets(graph, expansion, Relation.HAS_MACRO_TOKEN);
                        final var token = tokens.stream().filter(t -> DirectiveLifecycleChecks.name(graph, t).equals("true"))
                            .findFirst().orElseThrow();
                        final var origin = CppFunctionMacroExpansionStatementTest.only(graph, token, Relation.MACRO_TOKEN_ORIGIN);
                        assertEquals("true", text(source, origin));
                    } else {
                        assertTrue(DirectiveLifecycleChecks.targets(graph, literal, Relation.HAS_MACRO_EXPANSION).isEmpty());
                    }
                }
                final var tail = declaration(body.get(4));
                assertEquals("tail", tail.name());
                final var assignment = expression(body.getLast(), Assignment.class);
                assertEquals(ComputedType.Kind.INT, type(graph, assignment).kind());
                assertEquals(List.of(tail), DirectiveLifecycleChecks.targets(graph, assignment.left(), Relation.REFERS_TO));
            }
        }
        try (var silent = new Parser(ParserConfiguration.builder(Language.CPP03).diagnosticLevel(DiagnosticLevel.OFF).build());
             var syntax = new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build())) {
            assertTrue(DiagnosticCollector.collect(silent.parse(source)).isEmpty());
            assertTrue(DiagnosticCollector.collect(syntax.parse(source)).isEmpty());
        }
    }

    @Test
    void addressedMutableObjectWithConstPointerDoesNotProduceFalseScalarFlow() throws Exception {
        final String source = "int f(){ int i=1,j=7; int *const p=&(i); *p=2; return i+j; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var function = ((TranslationUnit) graph.root()).functions().getFirst();
                final var body = function.body().statements();
                final var locals = assertInstanceOf(Declaration.class, body.getFirst()).declarators();
                final var i = locals.getFirst();
                final var j = locals.getLast();
                final var p = declaration(body.get(1));
                final var address = assertInstanceOf(AddressOf.class, p.initializer().orElseThrow());
                final var group = assertInstanceOf(com.kniazkov.cpg.tree.Grouping.class, address.operand());
                final var bound = assertInstanceOf(Variable.class, group.expression());
                assertEquals(List.of(i), DirectiveLifecycleChecks.targets(graph, bound, Relation.REFERS_TO));
                assertSame(type(graph, i), CppCvQualifierTest.element(graph, type(graph, p)));
                assertEquals(CvQualifiers.CONST, type(graph, p).qualifiers());
                final var write = expression(body.get(2), Assignment.class);
                final var dereference = assertInstanceOf(Dereference.class, write.left());
                final var pointerRead = assertInstanceOf(Variable.class, dereference.operand());
                assertSame(type(graph, i), type(graph, write));
                assertEquals(List.of(p), DirectiveLifecycleChecks.targets(graph, pointerRead, Relation.REFERS_TO));
                assertEquals(Set.of(p), graph.incoming(pointerRead, Relation.DFG_READ));
                final var sum = assertInstanceOf(Addition.class,
                    assertInstanceOf(Return.class, body.getLast()).expression().orElseThrow());
                assertEquals(List.of(i), DirectiveLifecycleChecks.targets(graph, sum.left(), Relation.REFERS_TO));
                assertEquals(List.of(j), DirectiveLifecycleChecks.targets(graph, sum.right(), Relation.REFERS_TO));
                assertTrue(graph.incoming(bound, Relation.DFG_READ).isEmpty());
                assertTrue(graph.incoming(sum.left(), Relation.DFG_READ).isEmpty());
                assertEquals(Set.of(j), graph.incoming(sum.right(), Relation.DFG_READ));
                final var reads = LocalReachingDefinitions.readSites(graph, function);
                assertFalse(reads.containsKey(bound));
                assertFalse(reads.containsKey(sum.left()));
                assertTrue(reads.containsKey(sum.right()));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void fileScopeInitializationAndPrefixDistinctFromBinaryAmpersand() {
        try (var parser = new Parser(Language.CPP03)) {
            final Graph graph = parser.parse("int x; int* p=&x;");
            final var x = CppGlobalDeclarationsTest.global(graph, 0).declarators().getFirst();
            final var p = CppGlobalDeclarationsTest.global(graph, 1).declarators().getFirst();
            final var address = assertInstanceOf(AddressOf.class, p.initializer().orElseThrow());
            assertSame(type(graph, p), type(graph, address));
            assertEquals(List.of(x), DirectiveLifecycleChecks.targets(graph, address.operand(), Relation.REFERS_TO));
            assertSame(type(graph, x), CppCvQualifierTest.element(graph, type(graph, address)));
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            final Graph binary = parser.parse("int f(){ int a,b; a & b; return 0; }");
            assertTrue(binary.treeNodes().stream().noneMatch(AddressOf.class::isInstance));
        }
    }

    @Test
    void actualInitializedCorpusObjectsRetainPointerReassignmentAndMutablePointee() throws Exception {
        final String source = "int f(){int a=1,b=2; int*p=&a; p=&b; return *p;} "
            + "void g(){int i=1; int*const p=&i; *p=2;}";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var functions = ((TranslationUnit) graph.root()).functions();
                final var body = functions.getFirst().body().statements();
                final var locals = assertInstanceOf(Declaration.class, body.getFirst()).declarators();
                final var p = declaration(body.get(1));
                final var first = assertInstanceOf(AddressOf.class, p.initializer().orElseThrow());
                final var assignment = expression(body.get(2), Assignment.class);
                final var second = assertInstanceOf(AddressOf.class, assignment.right());
                assertEquals(List.of(locals.getFirst()), DirectiveLifecycleChecks.targets(graph, first.operand(), Relation.REFERS_TO));
                assertEquals(List.of(locals.getLast()), DirectiveLifecycleChecks.targets(graph, second.operand(), Relation.REFERS_TO));
                final var read = assertInstanceOf(Dereference.class,
                    assertInstanceOf(Return.class, body.getLast()).expression().orElseThrow());
                assertSame(type(graph, p), type(graph, first));
                assertSame(type(graph, p), type(graph, second));
                assertEquals(Set.of(assignment), graph.incoming(read.operand(), Relation.DFG_READ));
                assertEquals(ComputedType.Kind.INT, type(graph, read).kind());
                final var writable = functions.getLast().body().statements();
                final var i = declaration(writable.getFirst());
                final var fixed = declaration(writable.get(1));
                final var address = assertInstanceOf(AddressOf.class, fixed.initializer().orElseThrow());
                assertEquals("&i", text(source, address));
                assertEquals(List.of(i), DirectiveLifecycleChecks.targets(graph, address.operand(), Relation.REFERS_TO));
                assertEquals(CvQualifiers.CONST, type(graph, fixed).qualifiers());
                assertSame(type(graph, i), CppCvQualifierTest.element(graph, type(graph, fixed)));
                final var write = expression(writable.getLast(), Assignment.class);
                assertSame(type(graph, i), type(graph, write));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void unknownClassCallOrUnboundPlaceDoesNotPretendToHaveAnAddressType() {
        final String source = "class C {}; int g(); void f(){ C obj; &obj; &g(); &missing; int x; int*p=bitand x; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            final var body = ((TranslationUnit) graph.root()).functions().getLast().body().statements();
            for (int index = 1; index <= 3; index++) {
                final var address = expression(body.get(index), AddressOf.class);
                assertTrue(DirectiveLifecycleChecks.targets(graph, address, Relation.HAS_TYPE).isEmpty());
            }
            final var p = declaration(body.getLast());
            final var address = assertInstanceOf(AddressOf.class, p.initializer().orElseThrow());
            assertEquals("bitand x", text(source, address));
            assertSame(type(graph, p), type(graph, address));
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        }
    }

    private static void assertConversion(final Graph graph, final Node site, final Node input, final ComputedType type) {
        final var conversion = assertInstanceOf(ImplicitConversion.class,
            CppFunctionMacroExpansionStatementTest.only(graph, site, Relation.HAS_CONVERSION));
        assertEquals(List.of(input), DirectiveLifecycleChecks.targets(graph, conversion, Relation.CONVERSION_SOURCE));
        assertSame(type, type(graph, conversion));
        sameRange(input, conversion);
    }

    private static void sameRange(final Node expected, final Node actual) {
        final var first = expected.fragment().orElseThrow();
        final var second = actual.fragment().orElseThrow();
        assertEquals(first.source().name(), second.source().name());
        assertEquals(first.begin(), second.begin());
        assertEquals(first.end(), second.end());
    }

    private static Declarator declaration(final Node group) {
        return assertInstanceOf(Declaration.class, group).declarators().getFirst();
    }

    private static <T extends Node> T expression(final Node statement, final Class<T> clazz) {
        return assertInstanceOf(clazz, assertInstanceOf(ExpressionStatement.class, statement).expression().orElseThrow());
    }

    private static ComputedType type(final Graph graph, final Node node) { return CppCvQualifierTest.type(graph, node); }
    private static String text(final String source, final Node node) { return CppMacroArgumentCountStatementTest.text(source, node); }
}
