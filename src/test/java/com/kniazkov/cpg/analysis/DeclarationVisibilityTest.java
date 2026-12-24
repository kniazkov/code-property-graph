/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.ErrorExpression;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.NameOrder;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.Variable;
import java.util.List;
import org.junit.jupiter.api.Test;

class DeclarationVisibilityTest {
    @Test
    void legacyFallbackRequiresBothCoordinatesAbsentAndOneSourceOccurrence() {
        final var source = new StringSource("same.cpp", "x x");
        final var other = new StringSource("same.cpp", "x x");
        final var legacy = new Declarator(source.fragment(0, 1), "x");
        final var modern = new Declarator(source.fragment(0, 1), "x", List.of(), null, new NameOrder(0, 1));
        final var oldUse = new Variable(source.fragment(2, 3), "x");
        final var newUse = new Variable(source.fragment(2, 3), "x", new NameOrder(2, null));
        final var otherUse = new Variable(other.fragment(2, 3), "x");
        assertEquals(DeclarationVisibility.VISIBLE, compare(legacy, oldUse));
        assertEquals(DeclarationVisibility.UNKNOWN, compare(legacy, newUse));
        assertEquals(DeclarationVisibility.UNKNOWN, compare(modern, oldUse));
        assertEquals(DeclarationVisibility.UNKNOWN, compare(legacy, otherUse));
    }

    @Test
    void recoveryBuilderIsExplicitAndCannotAttachToAnOrdinarySyntaxError() {
        final var builder = ErrorExpression.TYPE.builder();
        assertTrue(builder.setProperty(Properties.ERROR_CODE, "syntax.expectedExpression"));
        assertFalse(builder.setProperty(Properties.RECOVERY_ORDINAL, -1));
        assertTrue(builder.setProperty(Properties.RECOVERY_ORDINAL, 3));
        assertFalse(builder.valid());
        assertTrue(builder.setProperty(Properties.ERROR_CODE, "preprocessing.macroArgumentCount"));
        assertTrue(builder.valid());
        assertEquals(3, builder.create().property(Properties.RECOVERY_ORDINAL).orElseThrow());
        final var old = new ErrorExpression(null, "preprocessing.macroArgumentCount", List.of());
        assertTrue(old.property(Properties.RECOVERY_ORDINAL).isEmpty());
    }

    private static DeclarationVisibility compare(final Declarator declaration, final Variable use) {
        final var root = new Block(null, List.of(new Declaration(null, "int", List.of(declaration)),
            new ExpressionStatement(null, use)));
        final Graph graph = Graph.builder().setRoot(root).addProperty(declaration, Properties.DECLARATION_OFFSET, 1).create();
        return DeclarationVisibility.at(graph, declaration, use, true);
    }
}
