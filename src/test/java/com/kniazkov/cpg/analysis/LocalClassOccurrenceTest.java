/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.graph.DeclarationKind;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Identifier;
import com.kniazkov.cpg.tree.NameOrder;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Scope;
import com.kniazkov.cpg.tree.StatementType;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.Project;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.AmbiguousStatement;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;

class LocalClassOccurrenceTest {
    private static final String GOAT = "void f(){ struct Local; Local *p; struct Local { int value; }; Local x; }";

    @Test
    void actualGoatLocalClassOwnsOneCanonicalTypeAndNoExecutedClassDeclaration() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(GOAT))) {
                final var unit = (TranslationUnit) graph.root();
                final Block block = unit.functions().getFirst().bodyOptional().orElseThrow();
                assertEquals(4, block.statements().size());
                final var forward = assertInstanceOf(CppClass.class, block.statements().getFirst());
                final var body = assertInstanceOf(CppClass.class, block.statements().get(2));
                assertTrue(forward.type().isSubtypeOf(StatementType.INSTANCE));
                assertEquals("struct Local;", written(GOAT, forward));
                assertEquals("struct Local { int value; };", written(GOAT, body));
                assertFalse(forward.isDefinition());
                assertTrue(body.isDefinition());
                assertSame(block, graph.parent(forward).orElseThrow());
                assertSame(block, graph.parent(body).orElseThrow());
                final var scope = graph.scope(block).orElseThrow();
                assertEquals(Set.of(scope), graph.incoming(forward, Relation.DECLARES));
                assertEquals(Set.of(scope), graph.incoming(body, Relation.DECLARES));
                assertEquals(DeclarationKind.TYPE_DECLARATION, graph.declarationKind(forward).orElseThrow());
                assertEquals(DeclarationKind.TYPE_DEFINITION, graph.declarationKind(body).orElseThrow());
                assertEquals(forward.property(Properties.TOKEN_ORDINAL).orElseThrow() + 1,
                    forward.property(Properties.DECLARATION_ORDER).orElseThrow());
                final var canonical = type(graph, forward);
                assertSame(canonical, type(graph, body));
                assertEquals(List.of(forward), targets(graph, canonical, Relation.TYPE_DECLARATION));
                final var p = object(graph, "p");
                final var x = object(graph, "x");
                assertEquals(List.of(forward), targets(graph, base(graph, p), Relation.REFERS_TO));
                assertEquals(List.of(body), targets(graph, base(graph, x), Relation.REFERS_TO));
                assertEquals(List.of(canonical), targets(graph, type(graph, p), Relation.TYPE_ELEMENT));
                assertSame(canonical, type(graph, x));
                assertEquals(ClassNameIndex.Completeness.INCOMPLETE, ClassNameIndex.completeness(graph, canonical, p));
                assertEquals(ClassNameIndex.Completeness.COMPLETE, ClassNameIndex.completeness(graph, canonical, x));
                assertTrue(ClassNameIndex.visibleDefinition(graph, canonical, p).isEmpty());
                assertSame(body, ClassNameIndex.visibleDefinition(graph, canonical, x).orElseThrow());
                assertEquals(List.of(x), targets(graph, p, Relation.CFG_NEXT));
                for (final Node node : List.of(forward, body, object(graph, "value"))) {
                    assertTrue(graph.edges(node).stream().noneMatch(edge -> flow(edge.relation())));
                    assertTrue(graph.nodes().stream().noneMatch(other -> graph.edges(other).stream()
                        .anyMatch(edge -> edge.node() == node && flow(edge.relation()))));
                }
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
        try (var syntax = new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build())) {
            final var graph = syntax.parse(GOAT);
            final var block = ((TranslationUnit) graph.root()).functions().getFirst().bodyOptional().orElseThrow();
            assertInstanceOf(CppClass.class, block.statements().getFirst());
            assertInstanceOf(AmbiguousStatement.class, block.statements().get(1));
            assertInstanceOf(CppClass.class, block.statements().get(2));
        }
    }

    @Test
    void localVisibilityShadowsOuterTypesOnlyInActualBlocksAndIntroducesProvedAbsentName() throws Exception {
        final String source = "struct T {int global;}; void f(){ struct T; T* outer;"
            + " {class T {int inner;}; T innerObject;} T* after; }"
            + " void g(){struct T {int other;}; T another;} T outside;"
            + " void h(){ Local prior; struct Local; struct Local* known; struct Absent* unresolved; } Local afterH;";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                final var unit = (TranslationUnit) graph.root();
                final var global = unit.classes().getFirst();
                final var f = unit.functions().getFirst().bodyOptional().orElseThrow();
                final var outer = (CppClass) f.statements().getFirst();
                final var nested = (Block) f.statements().get(2);
                final var inner = (CppClass) nested.statements().getFirst();
                final var second = (CppClass) unit.functions().get(1).bodyOptional().orElseThrow().statements().getFirst();
                final var local = (CppClass) unit.functions().get(2).bodyOptional().orElseThrow().statements().get(1);
                final var types = List.of(type(graph, global), type(graph, outer), type(graph, inner), type(graph, second), type(graph, local));
                assertEquals(5, Set.copyOf(types).size());
                assertEquals(List.of(outer), targets(graph, base(graph, object(graph, "outer")), Relation.REFERS_TO));
                assertEquals(List.of(outer), targets(graph, base(graph, object(graph, "after")), Relation.REFERS_TO));
                assertSame(types.get(2), type(graph, object(graph, "innerObject")));
                assertSame(types.get(3), type(graph, object(graph, "another")));
                assertSame(types.getFirst(), type(graph, object(graph, "outside")));
                assertEquals(List.of(local), targets(graph, base(graph, object(graph, "known")), Relation.REFERS_TO));
                for (final String name : List.of("prior", "afterH")) {
                    assertTrue(targets(graph, object(graph, name), Relation.HAS_TYPE).isEmpty());
                    assertTrue(targets(graph, base(graph, object(graph, name)), Relation.REFERS_TO).isEmpty());
                }
                final var introduced = base(graph, object(graph, "unresolved"));
                assertEquals(List.of(introduced),graph.identifierDeclarationClaims());
                assertEquals(Set.of(graph.scope(introduced).orElseThrow()),graph.incoming(introduced,Relation.DECLARES));
                assertEquals(DeclarationKind.TYPE_DECLARATION,graph.declarationKind(introduced).orElseThrow());
                assertEquals(introduced.property(Properties.TOKEN_ORDINAL).orElseThrow()+1,
                    graph.property(introduced,Properties.DECLARATION_ORDER).orElseThrow());
                assertTrue(targets(graph,introduced,Relation.REFERS_TO).isEmpty());
                assertEquals(List.of(introduced),targets(graph,type(graph,introduced),Relation.TYPE_DECLARATION));
                assertEquals(List.of(type(graph,introduced)),targets(graph,type(graph,object(graph,"unresolved")),Relation.TYPE_ELEMENT));
                assertTrue(graph.treeNodes().stream().filter(CppClass.class::isInstance).map(CppClass.class::cast)
                    .noneMatch(clazz -> clazz.name().equals("Absent")));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void siblingBlocksAndTranslationUnitsDoNotShareLocalClassIdentity() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final var raw = parser.parseProject(List.of(
                new StringSource("a.cpp", "void f(){ {struct X {}; X left;} {struct X {}; X right;} X outside; }"),
                new StringSource("b.cpp", "void f(){struct X {}; X foreign;}")));
            for (final var graph : variants(raw)) {
                final var project = (Project) graph.root();
                assertEquals(2,project.translationUnits().size());
                final var first = project.translationUnits().getFirst().functions().getFirst().bodyOptional().orElseThrow();
                final var left = (CppClass)((Block)first.statements().getFirst()).statements().getFirst();
                final var right = (CppClass)((Block)first.statements().get(1)).statements().getFirst();
                final var foreign = (CppClass)project.translationUnits().getLast().functions().getFirst()
                    .bodyOptional().orElseThrow().statements().getFirst();
                assertEquals(3, Set.of(type(graph,left),type(graph,right),type(graph,foreign)).size());
                assertSame(type(graph,left),type(graph,object(graph,"left")));
                assertSame(type(graph,right),type(graph,object(graph,"right")));
                assertSame(type(graph,foreign),type(graph,object(graph,"foreign")));
                assertTrue(targets(graph,object(graph,"outside"),Relation.HAS_TYPE).isEmpty());
                assertTrue(ClassNameIndex.visibleDefinition(graph,type(graph,left),object(graph,"foreign")).isEmpty());
                assertTrue(ClassNameIndex.visibleDefinition(graph,type(graph,right),object(graph,"left")).isEmpty());
            }
        }
    }

    @Test
    void exactLocalIncompleteObjectKeyConflictAndDuplicateDefinitionKeepEarlierIdentity() throws Exception {
        final String source = "void f(){struct C; C incomplete; class C* good; class C {int value;};"
            + " C ok; union C; struct C* wrong; int tail; }"
            + "void g(){struct D {}; D first; struct D {}; D second; int last; }";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                final var unit = (TranslationUnit) graph.root();
                final var first = (CppClass) unit.functions().getFirst().bodyOptional().orElseThrow().statements().getFirst();
                assertSame(type(graph, first), type(graph, object(graph, "incomplete")));
                assertSame(type(graph, first), type(graph, object(graph, "ok")));
                assertEquals(List.of(type(graph, first)), targets(graph, type(graph, object(graph, "good")), Relation.TYPE_ELEMENT));
                assertTrue(targets(graph, object(graph, "wrong"), Relation.HAS_TYPE).isEmpty());
                assertTrue(targets(graph, object(graph, "second"), Relation.HAS_TYPE).isEmpty());
                assertEquals(ComputedType.Kind.INT, type(graph, object(graph, "tail")).kind());
                assertEquals(ComputedType.Kind.INT, type(graph, object(graph, "last")).kind());
                final var errors = DiagnosticCollector.collect(graph);
                assertEquals(List.of(DiagnosticCodes.INCOMPLETE_OBJECT_DEFINITION, DiagnosticCodes.CONFLICTING_CLASS_KEY,
                    DiagnosticCodes.DUPLICATE_CLASS_DEFINITION), errors.stream().map(d -> d.code()).toList());
                assertEquals(List.of("incomplete","C","D"), errors.stream().map(d -> written(source,d)).toList());
            }
        }
    }

    @Test
    void localStandaloneGrammarDoesNotAdmitClassSpecifierInCallableHeaderOrWithObject() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final var header = parser.parse("void f(){class R {int x;} bad(); int tail;}");
            assertTrue(header.treeNodes().stream().noneMatch(CppClass.class::isInstance));
            assertEquals(ComputedType.Kind.INT,type(header,object(header,"tail")).kind());
            assertTrue(DiagnosticCollector.collect(header).stream().anyMatch(d -> d.code().equals("syntax.typeDefinitionInFunctionHeader")));
            final String source = "void f(){struct C {int x;} object; int tail;}";
            for (final var combined : variants(parser.parse(source))) {
                final var unit = assertInstanceOf(TranslationUnit.class, combined.root());
                final var f = unit.functions().getFirst();
                final var block = f.bodyOptional().orElseThrow();
                final var group = assertInstanceOf(Declaration.class, block.statements().getFirst());
                final var clazz = group.namedClassSpecifier().orElseThrow();
                final var field = object(combined, "x");
                final var actual = object(combined, "object");
                final var tail = object(combined, "tail");
                assertEquals("struct C {int x;} object;", written(source, group));
                assertEquals("struct C {int x;}", written(source, clazz));
                assertEquals("C", clazz.name());
                assertEquals(6, clazz.property(Properties.TOKEN_ORDINAL).orElseThrow());
                assertEquals(7, clazz.property(Properties.DECLARATION_ORDER).orElseThrow());
                assertSame(group, combined.parent(clazz).orElseThrow());
                assertSame(actual, group.declarators().getFirst());
                assertEquals("object", written(source, actual));
                assertEquals(12, actual.property(Properties.TOKEN_ORDINAL).orElseThrow());
                assertEquals(13, actual.property(Properties.DECLARATION_ORDER).orElseThrow());
                assertEquals(Set.of(combined.scope(clazz).orElseThrow()), combined.incoming(field, Relation.DECLARES));
                assertEquals(ComputedType.Kind.INT, type(combined, field).kind());
                assertEquals(Set.of(combined.scope(block).orElseThrow()), combined.incoming(actual, Relation.DECLARES));
                assertEquals(DeclarationKind.DEFINITION, combined.declarationKind(actual).orElseThrow());
                assertEquals(Set.of(combined.scope(block).orElseThrow()), combined.incoming(clazz, Relation.DECLARES));
                assertEquals(DeclarationKind.TYPE_DEFINITION, combined.declarationKind(clazz).orElseThrow());
                assertEquals(17, combined.property(clazz, Properties.DECLARATION_OFFSET).orElseThrow());
                final var canonical = type(combined, clazz);
                assertEquals(ComputedType.Kind.CLASS, canonical.kind());
                assertSame(canonical, type(combined, actual));
                assertEquals(List.of(clazz), targets(combined, canonical, Relation.TYPE_DECLARATION));
                assertEquals(Set.of(canonical), combined.incoming(clazz, Relation.TYPE_DECLARATION));
                assertEquals(ComputedType.Kind.INT, type(combined, tail).kind());
                assertEquals("tail", written(source, tail));
                assertEquals("COMPLETE", combined.property(f, Properties.DEFAULT_ARGUMENT_STATUS).orElseThrow());
                assertSame(f, combined.entityDefinition(combined.declarationEntity(f).orElseThrow()).orElseThrow());
                final var entry = targets(combined, f, Relation.HAS_ENTRY).getFirst();
                final var exit = targets(combined, f, Relation.HAS_EXIT).getFirst();
                assertEquals(List.of(actual), targets(combined, entry, Relation.CFG_NEXT));
                assertEquals(List.of(tail), targets(combined, actual, Relation.CFG_NEXT));
                assertEquals(List.of(exit), targets(combined, tail, Relation.CFG_NEXT));
                assertTrue(DiagnosticCollector.collect(combined).isEmpty());
            }
        }
    }

    @Test
    void localOwnClassNameUsesActualBodyAndIncompleteFieldProof() throws Exception {
        final String source = "void f(){struct C; class C { struct C* next; C* ordinary; C bad; }; C x;}";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                final var block = ((TranslationUnit) graph.root()).functions().getFirst().bodyOptional().orElseThrow();
                final var forward = (CppClass) block.statements().getFirst();
                final var body = (CppClass) block.statements().get(1);
                for (final String name : List.of("next","ordinary")) {
                    final var field = object(graph, name);
                    assertEquals(List.of(body), targets(graph, base(graph, field), Relation.REFERS_TO));
                    assertEquals(List.of(type(graph, forward)), targets(graph, type(graph, field), Relation.TYPE_ELEMENT));
                    assertSame(body, ClassNameIndex.injectedClassName(graph, graph.scope(body).orElseThrow(),
                        base(graph, field)).orElseThrow());
                }
                final var errors = DiagnosticCollector.collect(graph);
                assertEquals(1, errors.size());
                assertEquals(DiagnosticCodes.INCOMPLETE_OBJECT_DEFINITION, errors.getFirst().code());
                assertEquals("bad", written(source, errors.getFirst()));
            }
        }
    }

    @Test
    void importedLocalWrongOwnerScopeDuplicateOrderAndLegacyNeverProveIdentity() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(GOAT);
            final var block = ((TranslationUnit) graph.root()).functions().getFirst().bodyOptional().orElseThrow();
            final var forward = (CppClass) block.statements().getFirst();
            final var body = (CppClass) block.statements().get(2);
            final var x = object(graph, "x");
            final var scope = graph.scope(block).orElseThrow();
            final var canonical = type(graph, forward);
            for (final Graph bad : List.of(
                graph.edit().addEdge(new Scope(null), forward, Relation.DECLARES).create(),
                graph.edit().addEdge(x, new Scope(null), Relation.HAS_SCOPE).create(),
                graph.edit().addEdge(scope, new Scope(null), Relation.PARENT_SCOPE).create(),
                graph.edit().addEdge(canonical, body, Relation.TYPE_DECLARATION).create())) {
                for (final var variant : variants(bad)) {
                    final var actualBlock = ((TranslationUnit) variant.root()).functions().getFirst().bodyOptional().orElseThrow();
                    final var actualForward = (CppClass) actualBlock.statements().getFirst();
                    final var actualX = object(variant,"x");
                    assertTrue(ClassNameIndex.visibleDefinition(variant, type(variant, actualForward), actualX).isEmpty());
                    assertEquals(ClassNameIndex.Completeness.UNKNOWN,
                        ClassNameIndex.completeness(variant, type(variant, actualForward), actualX));
                }
            }
            final var ordinal = forward.property(Properties.TOKEN_ORDINAL).orElseThrow();
            for (final var order : List.of(new NameOrder(ordinal, ordinal + 1), NameOrder.ABSENT)) {
                final var corrupt = new CppClass(body.fragment().orElseThrow(), body.name(), body.members(), order, body.key(), true);
                final var changed = GraphTreeReplacer.replace(graph, Map.of(body, corrupt)).orElseThrow();
                try (var workers = Executors.newSingleThreadExecutor()) {
                    final var scoped = GraphPassGroup.run(changed, List.of(new ScopePass()), workers);
                    final var indexed = GraphPassGroup.run(scoped, List.of(new DeclarationPass(false)), workers);
                    assertNull(ClassNameIndex.anchor(indexed, corrupt));
                    assertNull(ClassNameIndex.anchor(indexed, forward));
                }
            }
        }
    }

    private static boolean flow(final Relation relation) {
        return relation.name().startsWith("CFG_") || relation.name().startsWith("DFG_");
    }

    private static String written(final String source, final Node node) {
        final var fragment = node.fragment().orElseThrow();
        return source.substring(fragment.begin().offset(),fragment.end().offset());
    }

    private static List<Graph> variants(final Graph graph) throws Exception {
        final String json = GraphSerializer.serialize(graph);
        final Graph restored = GraphDeserializer.deserializeOrThrow(json);
        // Detached vertex enumeration is not wire identity. The structural
        // syntax must round-trip byte-for-byte; every semantic assertion runs
        // against both snapshots and the CLI verifies whole-graph isomorphism.
        assertEquals(GraphSerializer.serialize(Graph.builder().setRoot(graph.root()).create()),
            GraphSerializer.serialize(Graph.builder().setRoot(restored.root()).create()));
        assertEquals(graph.nodes().size(), restored.nodes().size());
        assertEquals(graph.nodes().stream().mapToInt(node -> graph.edges(node).size()).sum(),
            restored.nodes().stream().mapToInt(node -> restored.edges(node).size()).sum());
        return List.of(graph,restored);
    }

    private static List<Node> targets(final Graph graph, final Node node, final Relation relation) {
        return graph.edges(node).stream().filter(edge -> edge.relation()==relation).map(edge -> edge.node()).toList();
    }

    private static ComputedType type(final Graph graph, final Node node) {
        final var targets = targets(graph,node,Relation.HAS_TYPE);
        assertEquals(1,targets.size(),node.toString());
        return assertInstanceOf(ComputedType.class, targets.getFirst());
    }

    private static Declarator object(final Graph graph, final String name) {
        final var matches=graph.treeNodes().stream().filter(Declarator.class::isInstance).map(Declarator.class::cast)
            .filter(decl -> decl.name().equals(name)).toList();
        assertEquals(1,matches.size(),name);
        return matches.getFirst();
    }

    private static Identifier base(final Graph graph, final Declarator object) {
        return ((Declaration) graph.parent(object).orElseThrow()).typeIdentifier().orElseThrow();
    }
}
