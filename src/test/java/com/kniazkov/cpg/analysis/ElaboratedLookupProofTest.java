/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.DeclarationKind;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import java.util.concurrent.Executors;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Identifier;
import com.kniazkov.cpg.tree.NameOrder;
import com.kniazkov.cpg.tree.cpp.CppClass;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Scope;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.util.List;
import org.junit.jupiter.api.Test;

class ElaboratedLookupProofTest {
    @Test
    void absenceIsDifferentFromRecoveryAndUnsupportedEnumeration() throws Exception {
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build())) {
            assertState(ordinary(parser, "struct Missing* p;"), "p", ElaboratedLookup.State.ABSENT);
            assertState(ordinary(parser, "enum Missing* p;"), "p", ElaboratedLookup.State.ABSENT);
            assertState(ordinary(parser, "enum E { v }; enum E* p;"), "p", ElaboratedLookup.State.UNKNOWN);
            assertState(ordinary(parser, "struct Broken : Base {}; struct Missing* p;"), "p", ElaboratedLookup.State.UNKNOWN);
            assertState(ordinary(parser, "struct C; void f(){Unknown*C; struct C* p;}"), "p", ElaboratedLookup.State.UNKNOWN);
        }
    }

    @Test
    void damagedImportedScopesCandidateOrderAndMissingOwnersCannotProveAClassOrAbsence() throws Exception {
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build())) {
            final var actual = ordinary(parser, "class C; class C* p; struct Missing* m;");
            final var unit = (TranslationUnit) actual.root();
            final var clazz = unit.classes().getFirst();
            final var use = base(actual, "p");
            final var missing = base(actual, "m");
            final var scope = actual.scope(unit).orElseThrow();
            assertState(actual, "p", ElaboratedLookup.State.FOUND_CLASS);
            assertState(actual, "m", ElaboratedLookup.State.ABSENT);
            final var omitted = Graph.builder().setRoot(unit).addEdge(unit, scope, Relation.HAS_SCOPE).create();
            assertState(omitted, "p", ElaboratedLookup.State.UNKNOWN);
            assertState(omitted, "m", ElaboratedLookup.State.UNKNOWN);
            final var missingObjects = Graph.builder().setRoot(unit).addEdge(unit, scope, Relation.HAS_SCOPE)
                .addEdge(scope, clazz, Relation.DECLARES)
                .addProperty(clazz, Properties.DECLARATION_KIND, DeclarationKind.TYPE_DECLARATION.name()).create();
            assertState(missingObjects, "p", ElaboratedLookup.State.UNKNOWN);
            assertState(missingObjects, "m", ElaboratedLookup.State.UNKNOWN);
            for (final Graph malformed : List.of(
                actual.edit().addEdge(unit, new Scope(null), Relation.HAS_SCOPE).create(),
                actual.edit().addEdge(scope, new Scope(null), Relation.PARENT_SCOPE).create(),
                actual.edit().addEdge(new Scope(null), clazz, Relation.DECLARES).create(),
                actual.edit().addEdge(use, new Scope(null), Relation.HAS_SCOPE).create())) {
                assertState(malformed, "p", ElaboratedLookup.State.UNKNOWN);
            }
            final int ordinal = use.property(Properties.TOKEN_ORDINAL).orElseThrow();
            final var duplicate = new CppClass(clazz.fragment().orElseThrow(), clazz.name(), List.of(),
                new NameOrder(ordinal, ordinal + 1), clazz.key(), false);
            final var legacy = new CppClass(clazz.fragment().orElseThrow(), clazz.name(), List.of(),
                NameOrder.ABSENT, clazz.key(), false);
            for (final CppClass unproved : List.of(duplicate, legacy)) {
                final var replaced = new TranslationUnit(unit.fragment().orElseThrow(), List.of(unproved,
                    unit.declarations().get(1), unit.declarations().get(2)));
                final var imported = Graph.builder().setRoot(replaced).addEdge(replaced, scope, Relation.HAS_SCOPE)
                    .addEdge(scope, unproved, Relation.DECLARES)
                    .addProperty(unproved, Properties.DECLARATION_KIND, DeclarationKind.TYPE_DECLARATION.name()).create();
                assertState(imported, "p", ElaboratedLookup.State.UNKNOWN);
            }
            final var badAbsence = actual.edit().addEdge(missing, new Scope(null), Relation.HAS_SCOPE).create();
            assertState(badAbsence, "m", ElaboratedLookup.State.UNKNOWN);
        }
    }

    @Test
    void structurallyLaterClassCannotForgeEarlierVisibleBoundary() throws Exception {
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build())) {
            final var actual = ordinary(parser, "int prefix; struct Missing* p; class Missing;");
            assertState(actual, "p", ElaboratedLookup.State.ABSENT);
            final var unit = (TranslationUnit) actual.root();
            final var use = base(actual, "p");
            final var earlier = (Declaration) unit.declarations().getFirst();
            final var group = (Declaration) unit.declarations().get(1);
            final var clazz = unit.classes().getFirst();
            final int ordinal = use.property(Properties.TOKEN_ORDINAL).orElseThrow() - 1;
            final var forged = new CppClass(clazz.fragment().orElseThrow(), clazz.name(), List.of(),
                new NameOrder(ordinal, ordinal + 1), clazz.key(), false);
            final var reordered = new TranslationUnit(unit.fragment().orElseThrow(), List.of(earlier, group, forged));
            final var scope = new Scope(null);
            final var imported = Graph.builder().setRoot(reordered).addEdge(reordered, scope, Relation.HAS_SCOPE)
                .addEdge(scope, earlier.declarators().getFirst(), Relation.DECLARES)
                .addEdge(scope, group.declarators().getFirst(), Relation.DECLARES)
                .addEdge(scope, forged, Relation.DECLARES)
                .addProperty(earlier.declarators().getFirst(), Properties.DECLARATION_KIND, DeclarationKind.DEFINITION.name())
                .addProperty(group.declarators().getFirst(), Properties.DECLARATION_KIND, DeclarationKind.DEFINITION.name())
                .addProperty(forged, Properties.DECLARATION_KIND, DeclarationKind.TYPE_DECLARATION.name()).create();
            assertState(imported, "p", ElaboratedLookup.State.UNKNOWN);
        }
    }

    /** A tests its original committed ordinary index, before B3 production. */
    private static Graph ordinary(final Parser parser, final String source) throws Exception {
        try (var workers = Executors.newSingleThreadExecutor()) {
            final var scoped = GraphPassGroup.run(parser.parse(source), List.of(new ScopePass()), workers);
            return GraphPassGroup.run(scoped, List.of(new DeclarationPass(false)), workers);
        }
    }

    private static void assertState(final Graph graph, final String object, final ElaboratedLookup.State expected) throws Exception {
        final Graph restored = GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph));
        for (final Graph variant : List.of(graph, restored)) {
            final var proof = ElaboratedLookup.prove(variant, base(variant, object), new UnresolvedNameShadows(variant));
            assertEquals(expected, proof.state(), object);
        }
    }

    private static Identifier base(final Graph graph, final String object) {
        return graph.treeNodes().stream().filter(Declaration.class::isInstance).map(Declaration.class::cast)
            .filter(decl -> decl.declarators().stream().anyMatch(item -> item.name().equals(object))).findFirst().orElseThrow()
            .typeIdentifier().orElseThrow();
    }
}
