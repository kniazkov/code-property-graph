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

    private static ComputedType type(final Graph graph, final Node node) {
        final var matches = graph.edges(node).stream().filter(e -> e.relation() == Relation.HAS_TYPE).toList();
        assertEquals(1, matches.size());
        return assertInstanceOf(ComputedType.class, matches.getFirst().node());
    }
}
