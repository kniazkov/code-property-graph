/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static com.kniazkov.cpg.parser.cpp.CppParameterAdjustmentTest.*;
import static com.kniazkov.cpg.parser.cpp.CppFunctionPointerObjectTest.*;
import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.analysis.DiagnosticCodes;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.*;
import com.kniazkov.cpg.tree.*;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CppElaboratedLookupTest {
    private static final Path CORPUS = Path.of("specifications/cpp/03");

    @Test
    void exactNodeAndDistinctPositiveMarkdownSResolveWrittenTypeNotMemberExecution() throws Exception {
        final String node = Files.readString(CORPUS.resolve("tests/3.4.4-2/t_3_4_4_2_001.cpp"));
        final String s = Files.readString(CORPUS.resolve("statements/7.1.5.3-2.md")).split("```cpp\n", 2)[1].split("```", 2)[0];
        final var config = ParserConfiguration.builder(Language.CPP03)
            .sourceProvider(SourceProvider.inMemory(Map.of("headers/cassert", "void assert(bool);\n")))
            .translationUnit(new TranslationUnitOptions(Path.of(""), List.of(Path.of("headers")), List.of())).build();
        try (var parser = new Parser(config)) {
            for (final var graph : variants(parser.parse(node))) {
                final var clazz = ((TranslationUnit) graph.root()).classes().getFirst();
                final var next = object(graph, "next");
                assertSame(clazz, graph.parent(group(graph, next)).orElseThrow());
                assertReference(graph, next, clazz);
                assertEquals("Node", text(node, base(graph, next)));
                assertEquals(node.indexOf("struct Node*") + 7, base(graph, next).fragment().orElseThrow().begin().offset());
                assertSame(type(graph, clazz), element(graph, type(graph, next)));
                assertSame(clazz, target(graph, element(graph, type(graph, next)), Relation.TYPE_DECLARATION));
                assertSame(type(graph, clazz), type(graph, object(graph, "n")));
                assertTrue(graph.treeNodes().stream().filter(MemberAccess.class::isInstance)
                    .allMatch(access -> targets(graph, access, Relation.HAS_TYPE).isEmpty()));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
            for (final var graph : variants(parser.parse(new StringSource("positive-S.cpp", s)))) {
                final var clazz = ((TranslationUnit) graph.root()).classes().getFirst();
                final var object = object(graph, "s");
                assertReference(graph, object, clazz);
                assertSame(type(graph, clazz), type(graph, object));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void exactNegativeWitnessesDoNotIntroduceTypeAndUseWrittenNameSpan() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            for (final String relative : List.of("tests/3.4.4-2/t_3_4_4_2_002.fail.cpp",
                "tests/7.1.5.3-2/t_7_1_5_3_2_001.fail.cpp")) {
                final Path file = CORPUS.resolve(relative);
                final String source = Files.readString(file);
                for (final var graph : variants(parser.parse(new StringSource(file.toString(), source)))) {
                    final var unit = (TranslationUnit) graph.root();
                    assertTrue(unit.classes().isEmpty());
                    final var errors = DiagnosticCollector.collect(graph);
                    final boolean alias = relative.contains("7.1.5.3-2");
                    assertEquals(1, errors.size());
                    assertDiagnostic(source, errors.getFirst(),
                        alias ? DiagnosticCodes.INVALID_ELABORATED_ALIAS : DiagnosticCodes.MISSING_ELABORATED_ENUM,
                        alias ? "I" : "Missing");
                    for (final var group : unit.declarations().stream().filter(Declaration.class::isInstance)
                        .map(Declaration.class::cast).filter(decl -> decl.elaboratedClassKey().isPresent()).toList()) {
                        assertTrue(targets(graph, group.typeIdentifier().orElseThrow(), Relation.REFERS_TO).isEmpty());
                        assertTrue(group.declarators().stream().allMatch(decl -> targets(graph, decl, Relation.HAS_TYPE).isEmpty()));
                    }
                }
            }
        }
    }

    @Test
    void nearerAliasStopsLookupButActualValuesDoNotAndOrdinaryLookupIsUnchanged() throws Exception {
        final String source = "class C; int C; struct C* same; void f(){int C; struct C* hidden; C* ordinary;"
            + " {typedef int C; struct C* blocked;} struct Missing* absent;} union U; class U* wrong;";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                final var unit = (TranslationUnit) graph.root();
                final var clazz = unit.classes().getFirst();
                assertReference(graph, object(graph, "same"), clazz);
                assertReference(graph, object(graph, "hidden"), clazz);
                assertSame(type(graph, clazz), element(graph, type(graph, object(graph, "hidden"))));
                for (final String name : List.of("blocked", "wrong")) {
                    final var decl = object(graph, name);
                    assertTrue(targets(graph, base(graph, decl), Relation.REFERS_TO).isEmpty());
                    assertTrue(targets(graph, decl, Relation.HAS_TYPE).isEmpty());
                }
                CppElaboratedObjectDeclarationTest.assertIntroduced(graph,object(graph,"absent"));
                assertFalse(graph.treeNodes().stream().filter(Declarator.class::isInstance).map(Declarator.class::cast)
                    .anyMatch(decl -> decl.name().equals("ordinary") && !targets(graph, decl, Relation.HAS_TYPE).isEmpty()));
                final var errors = DiagnosticCollector.collect(graph);
                assertEquals(List.of(DiagnosticCodes.INVALID_ELABORATED_ALIAS, DiagnosticCodes.CONFLICTING_ELABORATED_CLASS_KEY),
                    errors.stream().map(Diagnostic::code).toList());
                assertEquals("C", text(source, errors.getFirst()));
                assertEquals("U", text(source, errors.getLast()));
            }
        }
    }

    private static void assertDiagnostic(final String source, final Diagnostic diagnostic, final String code, final String name) {
        assertEquals(code, diagnostic.code());
        assertEquals(Diagnostic.Phase.SEMANTIC, diagnostic.phase());
        assertEquals(name, text(source, diagnostic));
    }

    private static Declaration group(final Graph graph, final Declarator decl) {
        return assertInstanceOf(Declaration.class, graph.parent(decl).orElseThrow());
    }

    private static Identifier base(final Graph graph, final Declarator decl) {
        return group(graph, decl).typeIdentifier().orElseThrow();
    }

    private static void assertReference(final Graph graph, final Declarator decl, final CppClass clazz) {
        assertEquals(List.of(clazz), targets(graph, base(graph, decl), Relation.REFERS_TO));
    }

    private static List<Graph> variants(final Graph graph) throws Exception {
        return List.of(graph, CppFunctionTypeTest.roundTrip(graph));
    }
}
