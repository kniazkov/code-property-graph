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
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.NameOrder;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Scope;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.util.List;
import org.junit.jupiter.api.Test;

class ClassNameIndexTest {
    @Test
    void malformedImportedDuplicateAnchorsAndForeignOwnersCannotProveAVisibleDefinition() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse("struct S; struct S {}; S x; class U {}; U y;");
            final var unit = (TranslationUnit) graph.root();
            final var first = unit.classes().get(0);
            final var body = unit.classes().get(1);
            final var foreign = unit.classes().get(2);
            final var canonical = type(graph, first);
            final var use = ((Declaration) unit.declarations().get(2)).declarators().getFirst();
            assertEquals(body, ClassNameIndex.visibleDefinition(graph, canonical, use).orElseThrow());
            final var badAnchor = graph.edit().addEdge(canonical, body, Relation.TYPE_DECLARATION).create();
            final var badOwner = graph.edit().addEdge(graph.scope(foreign).orElseThrow(), first, Relation.DECLARES).create();
            final var badType = graph.edit().addEdge(body, type(graph, foreign), Relation.HAS_TYPE).create();
            for (final var malformed : List.of(badAnchor, badOwner, badType)) {
                for (final var imported : List.of(malformed, GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(malformed)))) {
                    final var current = (TranslationUnit) imported.root();
                    final var anchor = type(imported, current.classes().getFirst());
                    final var actualUse = ((Declaration) current.declarations().get(2)).declarators().getFirst();
                    assertTrue(ClassNameIndex.visibleDefinition(imported, anchor, actualUse).isEmpty());
                }
            }
        }
    }

    @Test
    void omittedPriorClassAndMixedLegacyOrderCannotBePromotedToCompleteDefinition() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final var parsed = parser.parse("struct S; struct S {}; S x;");
            final var original = (TranslationUnit) parsed.root();
            final var forward = original.classes().getFirst();
            final var modern = original.classes().getLast();
            final var decl = (Declaration) original.declarations().getLast();
            final var use = decl.typeIdentifier().orElseThrow();
            final var scope = new Scope(null);
            final var omitted = Graph.builder().setRoot(original).addEdge(original, scope, Relation.HAS_SCOPE)
                .addEdge(scope, modern, Relation.DECLARES)
                .addProperty(modern, Properties.DECLARATION_KIND, DeclarationKind.TYPE_DEFINITION.name()).create();
            assertNull(ClassNameIndex.anchor(omitted, modern));
            assertTrue(ClassNameIndex.target(omitted, scope, List.of(modern), use).isEmpty());

            final var legacy = new CppClass(modern.fragment().orElseThrow(), modern.name(), modern.members(),
                NameOrder.ABSENT, modern.key(), true);
            final var unit = new TranslationUnit(original.fragment().orElseThrow(), List.of(forward, legacy, decl));
            final var mixed = Graph.builder().setRoot(unit).addEdge(unit, scope, Relation.HAS_SCOPE)
                .addEdge(scope, forward, Relation.DECLARES).addEdge(scope, legacy, Relation.DECLARES)
                .addProperty(forward, Properties.DECLARATION_KIND, DeclarationKind.TYPE_DECLARATION.name())
                .addProperty(legacy, Properties.DECLARATION_KIND, DeclarationKind.TYPE_DEFINITION.name()).create();
            assertNull(ClassNameIndex.anchor(mixed, legacy));
            assertTrue(ClassNameIndex.target(mixed, scope, List.of(forward, legacy), use).isEmpty());
        }
    }

    @Test
    void completenessDistinguishesProvedForwardBodyAndUnprovedImportedFacts() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final var parsed = parser.parse("struct S; S a; struct S {}; S b; class U {}; U u;");
            final var unit = (TranslationUnit) parsed.root();
            final var anchor = unit.classes().getFirst();
            final var body = unit.classes().get(1);
            final var foreign = unit.classes().getLast();
            final var firstUse = ((Declaration) unit.declarations().get(1)).declarators().getFirst();
            final var lastUse = ((Declaration) unit.declarations().get(3)).declarators().getFirst();
            final var canonical = type(parsed, anchor);
            assertEquals(ClassNameIndex.Completeness.INCOMPLETE, ClassNameIndex.completeness(parsed, anchor, firstUse));
            assertEquals(ClassNameIndex.Completeness.COMPLETE, ClassNameIndex.completeness(parsed, canonical, lastUse));
            assertEquals(ClassNameIndex.Completeness.INCOMPLETE, ClassNameIndex.completeness(parsed, canonical, firstUse));
            assertEquals(ClassNameIndex.Completeness.UNKNOWN, ClassNameIndex.completeness(parsed, body, firstUse));
            final var duplicateAnchor = parsed.edit().addEdge(canonical, body, Relation.TYPE_DECLARATION).create();
            final var extraOwner = parsed.edit().addEdge(parsed.scope(foreign).orElseThrow(), anchor, Relation.DECLARES).create();
            final var wrongBodyType = parsed.edit().addEdge(body, type(parsed, foreign), Relation.HAS_TYPE).create();
            final var wrongUseScope = parsed.edit().addEdge(lastUse, parsed.scope(foreign).orElseThrow(), Relation.HAS_SCOPE).create();
            final var duplicateUseScope = parsed.edit().addEdge(lastUse, new Scope(null), Relation.HAS_SCOPE)
                .addEdge(lastUse, new Scope(null), Relation.HAS_SCOPE).create();
            for (final var malformed : List.of(duplicateAnchor, extraOwner, wrongBodyType, wrongUseScope, duplicateUseScope)) {
                for (final var graph : List.of(malformed, GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(malformed)))) {
                    final var root = (TranslationUnit) graph.root();
                    final var current = type(graph, root.classes().getFirst());
                    final var use = ((Declaration) root.declarations().get(3)).declarators().getFirst();
                    assertEquals(ClassNameIndex.Completeness.UNKNOWN, ClassNameIndex.completeness(graph, current, use));
                }
            }
            // A body with no modern name order does not become a proof just
            // because a legacy tree contains the spelling and braces.
            final var legacy = new CppClass(body.fragment().orElseThrow(), "S", List.of(), NameOrder.ABSENT, body.key(), true);
            final var oldUnit = new TranslationUnit(unit.fragment().orElseThrow(), List.of(anchor, legacy, unit.declarations().get(3)));
            final var scope = new Scope(null);
            final var oldGraph = Graph.builder().setRoot(oldUnit).addEdge(oldUnit, scope, Relation.HAS_SCOPE)
                .addEdge(scope, anchor, Relation.DECLARES).addEdge(scope, legacy, Relation.DECLARES)
                .addProperty(anchor, Properties.DECLARATION_KIND, DeclarationKind.TYPE_DECLARATION.name())
                .addProperty(legacy, Properties.DECLARATION_KIND, DeclarationKind.TYPE_DEFINITION.name()).create();
            assertEquals(ClassNameIndex.Completeness.UNKNOWN, ClassNameIndex.completeness(oldGraph, anchor, lastUse));
        }
    }

    @Test
    void noCompletionInferenceInsideMemberSpecification() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse("struct S; class S { S object; }; S after;");
            final var unit = (TranslationUnit) graph.root();
            final var anchor = unit.classes().getFirst();
            final var body = unit.classes().getLast();
            final var use = ((Declaration) body.members().getFirst()).declarators().getFirst();
            assertEquals(ClassNameIndex.Completeness.UNKNOWN, ClassNameIndex.completeness(graph, anchor, use));
            assertEquals(ClassNameIndex.Completeness.COMPLETE, ClassNameIndex.completeness(graph, anchor,
                ((Declaration) unit.declarations().getLast()).declarators().getFirst()));
        }
    }

    @Test
    void functionMemberProofDoesNotExtendToOrdinaryMembersOrDamagedOwners() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse("struct T; struct S; struct S { S field; static S self(S s){return s;} "
                + "static T other(T t){return t;} }; struct T {}; T after(T t){return t;}");
            for (final var restored : List.of(graph, GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph)))) {
                final var root = (TranslationUnit) restored.root();
                final var t = root.classes().getFirst();
                final var s = root.classes().get(1);
                final var body = root.classes().get(2);
                final var self = (Function) body.members().get(1);
                final var other = (Function) body.members().get(2);
                final var after = root.functions().getFirst();
                assertEquals(ClassNameIndex.Completeness.COMPLETE, ClassNameIndex.functionCompleteness(restored, s, self));
                assertEquals(ClassNameIndex.Completeness.INCOMPLETE, ClassNameIndex.functionCompleteness(restored, t, other));
                assertEquals(ClassNameIndex.Completeness.COMPLETE, ClassNameIndex.functionCompleteness(restored, t, after));
                assertEquals(ClassNameIndex.Completeness.UNKNOWN, ClassNameIndex.completeness(restored, s, self));
                final var wrongOwner = restored.edit().addEdge(restored.scope(root).orElseThrow(), self, Relation.DECLARES).create();
                final var duplicateBodyScope = restored.edit().addEdge(body, new Scope(null), Relation.HAS_SCOPE).create();
                final var wrongScope = restored.edit().addEdge(other, new Scope(null), Relation.HAS_SCOPE).create();
                assertEquals(ClassNameIndex.Completeness.UNKNOWN, ClassNameIndex.functionCompleteness(wrongOwner, s, self));
                assertEquals(ClassNameIndex.Completeness.UNKNOWN, ClassNameIndex.functionCompleteness(duplicateBodyScope, s, self));
                assertEquals(ClassNameIndex.Completeness.UNKNOWN, ClassNameIndex.functionCompleteness(wrongScope, t, other));
            }
        }
    }

    private static ComputedType type(final Graph graph, final Node node) {
        final var matches = graph.edges(node).stream().filter(e -> e.relation() == Relation.HAS_TYPE).toList();
        assertEquals(1, matches.size());
        return assertInstanceOf(ComputedType.class, matches.getFirst().node());
    }
}
