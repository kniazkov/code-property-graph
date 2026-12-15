/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis.dataflow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.Assignment;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Constructor;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.For;
import com.kniazkov.cpg.tree.If;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.util.Set;
import org.junit.jupiter.api.Test;

class LocalFieldDefinitionsTest {

    @Test
    void fieldsShareTheirDeclarationButNotTheirReceiverOrOtherFields() {
        final String source = """
            class Counter {
            public:
                int value, other;
                Counter() : value(0), other(1) {}
            };
            int f() {
                Counter a, b;
                a.value = 2;
                a.other;
                b.value;
                return a.value;
            }
            """;
        try (var parser = parser()) {
            final var graph = parser.parse(source);
            final var root = (TranslationUnit) graph.root();
            final var clazz = root.classes().getFirst();
            final var fields = ((Declaration) clazz.members().get(1)).declarators();
            final var constructor = (Constructor) clazz.members().getLast();
            final var f = root.functions().getFirst();
            final var stmts = f.body().statements();
            final var objects = ((Declaration) stmts.getFirst()).declarators();
            final var aValue = new StorageLocation.Field(objects.getFirst(), fields.getFirst());
            final var bValue = new StorageLocation.Field(objects.getLast(), fields.getFirst());
            final var aOther = new StorageLocation.Field(objects.getFirst(), fields.getLast());
            assertNotEquals(aValue, bValue);
            assertNotEquals(aValue, aOther);
            assertEquals(0, ((IntegerLiteral) constructor.initializers().getFirst().arguments().getFirst()).value());
            final var store = (Assignment) ((ExpressionStatement) stmts.get(1)).expression().orElseThrow();
            final var other = ((ExpressionStatement) stmts.get(2)).expression().orElseThrow();
            final var bRead = ((ExpressionStatement) stmts.get(3)).expression().orElseThrow();
            final var aRead = ((Return) stmts.getLast()).expression().orElseThrow();
            final var reads = LocalReachingDefinitions.readSites(graph, f);
            assertFalse(reads.containsKey(store.left()));
            assertEquals(Set.of(constructor.initializers().getLast()), reads.get(other));
            assertEquals(Set.of(constructor.initializers().getFirst()), reads.get(bRead));
            assertEquals(Set.of(store), reads.get(aRead));
        }
    }

    @Test
    void aBranchJoinsInitializerAndWriteOnlyForTheExplicitReceiver() {
        final String source = """
            class Counter {
            public:
                int value;
                Counter() : value(0) {}
            };
            int f(int n) {
                Counter a, b;
                if (n) a.value = 4;
                b.value;
                return a.value;
            }
            """;
        try (var parser = parser()) {
            final var graph = parser.parse(source);
            final var root = (TranslationUnit) graph.root();
            final var ctor = (Constructor) root.classes().getFirst().members().getLast();
            final var init = ctor.initializers().getFirst();
            final var f = root.functions().getFirst();
            final var stmts = f.body().statements();
            final var branch = (If) stmts.get(1);
            final var write = ((ExpressionStatement) branch.thenBranch()).expression().orElseThrow();
            final var bRead = ((ExpressionStatement) stmts.get(2)).expression().orElseThrow();
            final var aRead = ((Return) stmts.getLast()).expression().orElseThrow();
            final var reads = LocalReachingDefinitions.readSites(graph, f);
            assertEquals(Set.of(init), reads.get(bRead));
            assertEquals(Set.of(init, write), reads.get(aRead));
        }
    }

    @Test
    void doesNotInferAUniqueObjectForLoopDeclarationsOrPointerReceivers() {
        final String source = """
            class Counter {
            public:
                int value;
                Counter() : value(0) {}
            };
            int f(int n, Counter *p) {
                for (int i = 0; i < n; ++i) { Counter a; a.value; }
                return p->value;
            }
            """;
        try (var parser = parser()) {
            final var graph = parser.parse(source);
            final var f = ((TranslationUnit) graph.root()).functions().getFirst();
            final var stmts = f.body().statements();
            final var loop = (For) stmts.getFirst();
            final var body = (Block) loop.body();
            final var loopRead = ((ExpressionStatement) body.statements().getLast()).expression().orElseThrow();
            final var pointerRead = ((Return) stmts.getLast()).expression().orElseThrow();
            final var reads = LocalReachingDefinitions.readSites(graph, f);
            assertFalse(reads.containsKey(loopRead));
            assertFalse(reads.containsKey(pointerRead));
        }
    }

    private static Parser parser() {
        return new Parser(ParserConfiguration.builder(Language.CPP03)
            .analysis(AnalysisResult.CFG, AnalysisResult.REFERS_TO, AnalysisResult.HAS_TYPE).build());
    }
}
