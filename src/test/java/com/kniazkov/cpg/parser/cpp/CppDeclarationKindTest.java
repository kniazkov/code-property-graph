/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.NodeReplacer;
import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.DeclarationKind;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.ErrorDeclaration;
import com.kniazkov.cpg.tree.ErrorDeclarator;
import com.kniazkov.cpg.tree.ErrorStatement;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CppDeclarationKindTest {

    @Test
    void exactIssueExampleClassifiesFourIndependentOrderedOccurrences() throws Exception {
        final String fixture = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/declarations/definition-occurrences.cpp"));
        assertEquals("extern int count; int count; int f(); int f() { return count; }\n", fixture);
        for (final var config : List.of(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build(),
            ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.DECLARATIONS).build(),
            ParserConfiguration.builder(Language.CPP03).build())) {
            try (var parser = new Parser(config)) {
                final var graph = parser.parse(fixture);
                for (final var result : List.of(graph, DirectiveLifecycleChecks.roundTrip(graph))) {
                    final var unit = (TranslationUnit) result.root();
                    assertEquals(4, unit.declarations().size());
                    final var first = CppGlobalDeclarationsTest.global(result, 0).declarators().getFirst();
                    final var second = CppGlobalDeclarationsTest.global(result, 1).declarators().getFirst();
                    final var prototype = assertInstanceOf(Function.class, unit.declarations().get(2));
                    final var definition = assertInstanceOf(Function.class, unit.declarations().get(3));
                    assertEquals("count", first.name());
                    assertEquals("count", second.name());
                    assertEquals("f", prototype.name());
                    assertEquals("f", definition.name());
                    assertNotSame(first, second);
                    assertNotSame(prototype, definition);
                    assertTrue(prototype.bodyOptional().isEmpty());
                    assertFalse(definition.body().statements().isEmpty());
                    assertEquals("count", CppMacroArgumentCountStatementTest.text(fixture, first));
                    assertEquals("count", CppMacroArgumentCountStatementTest.text(fixture, second));
                    assertEquals("int f();", CppMacroArgumentCountStatementTest.text(fixture, prototype));
                    assertEquals("int f() { return count; }", CppMacroArgumentCountStatementTest.text(fixture, definition));
                    final var occurrences = List.of(first, second, prototype, definition);
                    assertTrue(occurrences.stream().allMatch(node -> node.property(Properties.DECLARATION_KIND).isEmpty()));
                    if (config.analysisMode() == ParserConfiguration.AnalysisMode.SYNTAX_ONLY) {
                        assertTrue(occurrences.stream().allMatch(node -> result.declarationKind(node).isEmpty()));
                    } else {
                        assertEquals(DeclarationKind.DECLARATION_ONLY, result.declarationKind(first).orElseThrow());
                        assertEquals(DeclarationKind.DEFINITION, result.declarationKind(second).orElseThrow());
                        assertEquals(DeclarationKind.DECLARATION_ONLY, result.declarationKind(prototype).orElseThrow());
                        assertEquals(DeclarationKind.DEFINITION, result.declarationKind(definition).orElseThrow());
                        assertEquals("DEFINITION", result.property(second, Properties.DECLARATION_KIND).orElseThrow());
                        final var scope = result.scope(unit).orElseThrow();
                        final var declared = DirectiveLifecycleChecks.targets(result, scope, Relation.DECLARES);
                        assertEquals(4, declared.size());
                        assertTrue(declared.containsAll(occurrences));
                        assertEquals(2, declared.stream().filter(node -> result.declarationKind(node).orElseThrow().isDefinition()).count());
                    }
                    // No claim of a proven entity link merely because two names match.
                    assertSame(prototype, unit.functions().getFirst());
                    assertSame(definition, unit.functions().getLast());
                }
            }
        }
    }

    @Test
    void initializerOverridesExternAndTypeNamesRemainDistinctFromObjectDefinitions() throws Exception {
        final String source = "extern int n=1, noInit; int g=5; typedef int N; class C { static int s; "
            + "static const int t=3; int m; }; int empty(){}";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            for (final var result : List.of(graph, DirectiveLifecycleChecks.roundTrip(graph))) {
                final var unit = (TranslationUnit) result.root();
                final var mixed = CppGlobalDeclarationsTest.global(result, 0);
                assertEquals(DeclarationKind.DEFINITION, result.declarationKind(mixed.declarators().getFirst()).orElseThrow());
                assertEquals(DeclarationKind.DECLARATION_ONLY, result.declarationKind(mixed.declarators().getLast()).orElseThrow());
                assertTrue(mixed.declarators().getFirst().initializer().isPresent());
                assertTrue(mixed.declarators().getLast().initializer().isEmpty());
                assertEquals(DeclarationKind.DEFINITION, result.declarationKind(CppGlobalDeclarationsTest.global(result, 1)
                    .declarators().getFirst()).orElseThrow());
                final var alias = result.declarationKind(CppGlobalDeclarationsTest.global(result, 2).declarators().getFirst()).orElseThrow();
                assertEquals(DeclarationKind.TYPE_ALIAS, alias);
                assertTrue(alias.introducesTypeName());
                assertFalse(alias.isDefinition());
                final var clazz = unit.classes().getFirst();
                final var classKind = result.declarationKind(clazz).orElseThrow();
                assertEquals(DeclarationKind.TYPE_DEFINITION, classKind);
                assertTrue(classKind.introducesTypeName());
                assertTrue(classKind.isDefinition());
                final var fields = clazz.members().stream().filter(Declaration.class::isInstance)
                    .map(Declaration.class::cast).map(group -> group.declarators().getFirst()).toList();
                assertEquals(List.of(DeclarationKind.DECLARATION_ONLY, DeclarationKind.DECLARATION_ONLY, DeclarationKind.DEFINITION),
                    fields.stream().map(node -> result.declarationKind(node).orElseThrow()).toList());
                assertTrue(fields.get(1).initializer().isPresent());
                assertTrue(unit.functions().getFirst().bodyOptional().isPresent());
                assertTrue(unit.functions().getFirst().body().statements().isEmpty());
                assertEquals(DeclarationKind.DEFINITION, result.declarationKind(unit.functions().getFirst()).orElseThrow());
                assertTrue(DiagnosticCollector.collect(result).isEmpty());
            }
        }
    }

    @Test
    void namedParameterOnlyClassifiedWhenItsCallableIsKnown() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse("int f(int a, int); int f(int a, int b){ return a; } class C { C(int p) {} };");
            for (final var result : List.of(graph, DirectiveLifecycleChecks.roundTrip(graph))) {
                final var unit = (TranslationUnit) result.root();
                assertEquals(DeclarationKind.DECLARATION_ONLY, result.declarationKind(unit.functions().getFirst().parameters().getFirst()).orElseThrow());
                assertTrue(result.declarationKind(unit.functions().getFirst().parameters().getLast()).isEmpty());
                assertEquals(List.of(DeclarationKind.DEFINITION, DeclarationKind.DEFINITION), unit.functions().getLast().parameters()
                    .stream().map(node -> result.declarationKind(node).orElseThrow()).toList());
                final var constructor = assertInstanceOf(com.kniazkov.cpg.tree.Constructor.class, unit.classes().getFirst().members().getFirst());
                assertEquals(DeclarationKind.DEFINITION, result.declarationKind(constructor).orElseThrow());
                assertEquals(DeclarationKind.DEFINITION, result.declarationKind(constructor.parameters().getFirst()).orElseThrow());
            }
        }
    }

    @Test
    void recoveryNeverInventsDefinitionsAndKeepsUnaffectedSiblings() throws Exception {
        final String source = "int a,,b; int bad(int p){ return @; } int good(){} int unfinished(int q){";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            for (final var result : List.of(graph, DirectiveLifecycleChecks.roundTrip(graph))) {
                final var unit = (TranslationUnit) result.root();
                final var group = CppGlobalDeclarationsTest.global(result, 0);
                final var badSlot = assertInstanceOf(ErrorDeclarator.class, group.initDeclarators().get(1));
                assertEquals("expectedToken", badSlot.code());
                assertTrue(result.declarationKind(badSlot).isEmpty());
                assertEquals(DeclarationKind.DEFINITION, result.declarationKind(group.declarators().getFirst()).orElseThrow());
                assertEquals(DeclarationKind.DEFINITION, result.declarationKind(group.declarators().getLast()).orElseThrow());
                final var malformed = unit.functions().getFirst();
                assertTrue(result.declarationKind(malformed).isEmpty());
                assertTrue(result.declarationKind(malformed.parameters().getFirst()).isEmpty());
                final var invalidStatement = assertInstanceOf(ErrorStatement.class, malformed.body().statements().getFirst());
                assertEquals("lexicalError", invalidStatement.code());
                final var invalidRange = invalidStatement.diagnosticFragment().orElseThrow();
                assertEquals("@", source.substring(invalidRange.begin().offset(), invalidRange.end().offset()));
                final var good = unit.functions().get(1);
                assertEquals("good", good.name());
                assertEquals(DeclarationKind.DEFINITION, result.declarationKind(good).orElseThrow());
                final var unfinished = unit.functions().getLast();
                assertEquals("unfinished", unfinished.name());
                assertTrue(result.declarationKind(unfinished).isEmpty());
                assertTrue(result.declarationKind(unfinished.parameters().getFirst()).isEmpty());
                final var eof = assertInstanceOf(ErrorStatement.class, unfinished.body().statements().getLast());
                assertEquals("expectedToken", eof.code());
                assertEquals(source.length(), eof.diagnosticFragment().orElseThrow().begin().offset());
                assertEquals(source.length(), eof.diagnosticFragment().orElseThrow().end().offset());
                assertEquals(3, DiagnosticCollector.collect(result).size());
            }
        }
    }

    @Test
    void forwardClassDeclaresTypeNameWithoutInventingDefinition() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse("class Forward; int value;");
            for (final var result : List.of(graph, DirectiveLifecycleChecks.roundTrip(graph))) {
                final var unit = (TranslationUnit) result.root();
                final var forward = assertInstanceOf(com.kniazkov.cpg.tree.cpp.CppClass.class,
                    unit.declarations().getFirst());
                assertEquals("Forward", forward.name());
                assertFalse(forward.isDefinition());
                assertEquals(List.of(forward), unit.classes());
                assertEquals(DeclarationKind.TYPE_DECLARATION, result.declarationKind(forward).orElseThrow());
                assertTrue(result.declarationKind(forward).orElseThrow().introducesTypeName());
                assertEquals(result.scope(unit), result.scope(forward));
                assertTrue(DirectiveLifecycleChecks.targets(result, forward, Relation.HAS_SCOPE).isEmpty());
                assertEquals(List.of(forward), DirectiveLifecycleChecks.targets(result,
                    result.scope(unit).orElseThrow(), Relation.DECLARES).stream().filter(node -> node == forward).toList());
                final var value = CppGlobalDeclarationsTest.global(result, 1).declarators().getFirst();
                assertEquals("value", value.name());
                assertEquals(DeclarationKind.DEFINITION, result.declarationKind(value).orElseThrow());
                assertTrue(DiagnosticCollector.collect(result).isEmpty());
            }
        }
    }

    @Test
    void syntaxBuilderAndReplacementDoNotCopyDerivedClassificationIntoNodes() throws Exception {
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build())) {
            final var graph = parser.parse("int f(); int g(){} class C{};");
            final var unit = (TranslationUnit) graph.root();
            final var f = unit.functions().getFirst();
            final var g = unit.functions().getLast();
            final var role = f.type().children().stream().filter(item -> item.tag().equals("body")).findFirst().orElseThrow();
            assertTrue(f.children(role.tag()).isEmpty());
            assertEquals(List.of(g.body()), g.children(role.tag()));
            final var builder = new Function.FunctionBuilder().setName("f").setReturnTypeName("int");
            final var rebuilt = builder.create();
            assertTrue(rebuilt.bodyOptional().isEmpty());
            assertTrue(rebuilt.property(Properties.DECLARATION_KIND).isEmpty());
            final var body = new Block(null, List.of());
            final var replacement = new Function(null, "f", "int", body);
            final var changed = assertInstanceOf(TranslationUnit.class, NodeReplacer.replace(unit, Map.of(f, replacement)).orElseThrow());
            assertEquals(3, changed.declarations().size());
            assertSame(replacement, changed.functions().getFirst());
            assertSame(g, changed.functions().getLast());
            assertSame(unit.classes().getFirst(), changed.classes().getFirst());
            assertTrue(replacement.property(Properties.DECLARATION_KIND).isEmpty());
            assertTrue(graph.declarationKind(f).isEmpty());
        }
    }
}
