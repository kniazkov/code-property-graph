/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.algorithms.TreeCloner;
import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.DeclarationKind;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.ErrorDeclaration;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.NameOrder;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.AccessLabel;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CppNamedClassOccurrenceTest {
    @Test
    void exactGoatAndDistinctForwardEmptyBodies() throws Exception {
        final String goat = Files.readString(Path.of(
            "src/test/resources/fixtures/cpp/03/declarations/named-class-occurrences.cpp"));
        assertEquals("struct S; class S { public: int x; }; union U { int n; char c; };\n", goat);
        final String source = goat + "class C; class C {}; struct T; struct T {}; union V; union V {}; struct S;";
        for (final var config : List.of(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build(),
            ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.DECLARATIONS).build(),
            ParserConfiguration.builder(Language.CPP03).build())) {
            try (var parser = new Parser(config)) {
                final var original = parser.parse(source);
                final var graphs = new ArrayList<>(List.of(original, DirectiveLifecycleChecks.roundTrip(original)));
                if (config.analysisMode() == ParserConfiguration.AnalysisMode.SYNTAX_ONLY) {
                    final var clone = Graph.builder().setRoot(TreeCloner.clone(original.root())).create();
                    assertEquals(GraphSerializer.serialize(original), GraphSerializer.serialize(clone));
                    graphs.add(clone);
                }
                for (final var graph : graphs) {
                    final var unit = assertInstanceOf(TranslationUnit.class, graph.root());
                    final var classes = unit.classes();
                    assertEquals(classes, unit.declarations());
                    assertEquals(classes, unit.children(Identifiers.CPP_CLASS));
                    assertEquals(List.of("S", "S", "U", "C", "C", "T", "T", "V", "V", "S"),
                        classes.stream().map(CppClass::name).toList());
                    assertEquals(List.of("struct S;", "class S { public: int x; };", "union U { int n; char c; };",
                        "class C;", "class C {};", "struct T;", "struct T {};", "union V;", "union V {};",
                        "struct S;"), classes.stream().map(n -> CppMacroArgumentCountStatementTest.text(source, n)).toList());
                    assertEquals(List.of(CppClass.Key.STRUCT, CppClass.Key.CLASS, CppClass.Key.UNION,
                        CppClass.Key.CLASS, CppClass.Key.CLASS, CppClass.Key.STRUCT, CppClass.Key.STRUCT,
                        CppClass.Key.UNION, CppClass.Key.UNION, CppClass.Key.STRUCT),
                        classes.stream().map(CppClass::key).toList());
                    assertEquals(List.of(false, true, true, false, true, false, true, false, true, false),
                        classes.stream().map(CppClass::isDefinition).toList());
                    assertEquals(List.of(0, 2, 2, 0, 0, 0, 0, 0, 0, 0),
                        classes.stream().map(n -> n.members().size()).toList());
                    assertEquals(AccessLabel.Visibility.PUBLIC, classes.getFirst().defaultVisibility());
                    assertEquals(AccessLabel.Visibility.PRIVATE, classes.get(1).defaultVisibility());
                    assertEquals(AccessLabel.Visibility.PUBLIC, classes.get(2).defaultVisibility());
                    assertEquals(AccessLabel.Visibility.PUBLIC,
                        assertInstanceOf(AccessLabel.class, classes.get(1).members().getFirst()).visibility());
                    assertEquals("x", assertInstanceOf(Declaration.class,
                        classes.get(1).members().getLast()).declarators().getFirst().name());
                    assertEquals(List.of("n", "c"), classes.get(2).members().stream().map(Declaration.class::cast)
                        .map(n -> n.declarators().getFirst().name()).toList());
                    int previous = -1;
                    for (final var clazz : classes) {
                        assertSame(unit, graph.parent(clazz).orElseThrow());
                        assertTrue(NameOrder.from(clazz).ordinal() > previous);
                        previous = NameOrder.from(clazz).ordinal();
                        assertEquals(previous + 1, NameOrder.from(clazz).declaration());
                        assertEquals(clazz.key() == CppClass.Key.CLASS, clazz.property(Properties.CLASS_KEY).isEmpty());
                        assertEquals(clazz.isDefinition(), clazz.property(Properties.FORWARD_DECLARATION).isEmpty());
                        if (config.analysisMode() == ParserConfiguration.AnalysisMode.SYNTAX_ONLY) {
                            assertTrue(graph.declarationKind(clazz).isEmpty());
                            assertTrue(graph.scope(clazz).isEmpty());
                        } else {
                            final var kind = graph.declarationKind(clazz).orElseThrow();
                            assertEquals(clazz.isDefinition() ? DeclarationKind.TYPE_DEFINITION
                                : DeclarationKind.TYPE_DECLARATION, kind);
                            assertTrue(kind.introducesTypeName());
                            assertEquals(clazz.isDefinition(), kind.isDefinition());
                            assertEquals(clazz.isDefinition() ? 1 : 0,
                                DirectiveLifecycleChecks.targets(graph, clazz, Relation.HAS_SCOPE).size());
                            if (!clazz.isDefinition()) assertEquals(graph.scope(unit), graph.scope(clazz));
                            assertEquals(Set.of(graph.scope(unit).orElseThrow()), graph.incoming(clazz, Relation.DECLARES));
                        }
                    }
                    assertNotSame(classes.get(0), classes.get(1)); // canonical identity comes in #701.
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
    }

    @Test
    void legacyBuilderAndForwardWithMembersNeverInventBody() {
        final var legacy = new CppClass(null, "C", List.of());
        assertEquals(CppClass.Key.CLASS, legacy.key());
        assertTrue(legacy.isDefinition());
        assertTrue(legacy.property(Properties.CLASS_KEY).isEmpty());
        assertTrue(legacy.property(Properties.FORWARD_DECLARATION).isEmpty());
        final var builder = CppClass.TYPE.builder();
        assertTrue(builder.setProperty(Properties.NAME, "Bad"));
        assertFalse(builder.setProperty(Properties.CLASS_KEY, "enum"));
        assertTrue(builder.setProperty(Properties.FORWARD_DECLARATION, true));
        assertTrue(builder.setChildren(Identifiers.MEMBER, List.of(new AccessLabel(null, AccessLabel.Visibility.PUBLIC))));
        assertFalse(builder.valid());
        assertThrows(IllegalStateException.class, builder::create);
        assertThrows(IllegalArgumentException.class, () -> new CppClass(null, "Bad",
            List.of(new AccessLabel(null, AccessLabel.Visibility.PUBLIC)), NameOrder.ABSENT, CppClass.Key.STRUCT, false));
    }

    @Test
    void negativeFormsRemainRecoveryAndPreserveNextIndependentDefinition() throws Exception {
        final String source = "struct Broken : Base {}; union U* p; enum E; int tail; struct OK {}; ";
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parse(source);
            for (final var graph : List.of(raw, DirectiveLifecycleChecks.roundTrip(raw))) {
                final var unit = assertInstanceOf(TranslationUnit.class, graph.root());
                assertEquals(List.of("OK"), unit.classes().stream().map(CppClass::name).toList());
                assertEquals(2, unit.declarations().stream().filter(ErrorDeclaration.class::isInstance).count());
                final var unresolved = assertInstanceOf(Declaration.class, unit.declarations().get(1));
                assertEquals("union U* p;", CppMacroArgumentCountStatementTest.text(source, unresolved));
                assertEquals("union", unresolved.elaboratedClassKey().orElseThrow());
                assertEquals("U", unresolved.typeName());
                final var name = unresolved.typeIdentifier().orElseThrow();
                assertEquals("U", CppMacroArgumentCountStatementTest.text(source, name));
                final var p = unresolved.declarators().getFirst();
                assertEquals("p", p.name());
                assertTrue(DirectiveLifecycleChecks.targets(graph, name, Relation.REFERS_TO).isEmpty());
                assertTrue(DirectiveLifecycleChecks.targets(graph, p, Relation.HAS_TYPE).isEmpty());
                assertEquals(List.of("tail"), unit.declarations().stream().filter(Declaration.class::isInstance)
                    .map(Declaration.class::cast).filter(group -> group != unresolved)
                    .flatMap(group -> group.declarators().stream()).map(node -> node.name()).toList());
                final var errors = DiagnosticCollector.collect(graph);
                assertEquals(List.of("expectedToken", "expectedToken"), errors.stream().map(d -> d.code()).toList());
                assertEquals(List.of(List.of("LEFT_BRACE", "COLON"), List.of("type name", "ENUM")),
                    errors.stream().map(d -> d.parameters()).toList());
                assertTrue(unit.declarations().stream().filter(ErrorDeclaration.class::isInstance)
                    .allMatch(n -> graph.declarationKind(n).isEmpty()));
            }
        }
    }
}
