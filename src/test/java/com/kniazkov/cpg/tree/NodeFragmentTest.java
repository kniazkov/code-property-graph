/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class NodeFragmentTest {

    @Test
    void allBuildersDistinguishAbsentFragmentsFromRealZeroLengthRanges() {
        final var point = new StringSource("example.cpp", "1 + 2").fragment(0, 0);
        final var declarator = new Declarator(Optional.empty(), "x");
        final var operand = new IntegerLiteral(Optional.empty(), 1);
        final List<Builder> builders = List.of(
            new Addition.AdditionBuilder().setLeft(operand).setRight(operand),
            new Declaration.DeclarationBuilder().setTypeName("int")
                .setDeclarators(List.of(declarator)),
            new Declarator.DeclaratorBuilder().setName("x"),
            new IntegerLiteral.IntegerLiteralBuilder().setValue(1),
            new Variable.VariableBuilder().setName("x")
        );

        for (final Builder builder : builders) {
            final Node absent = builder.create();
            assertTrue(absent.fragment().isEmpty());
            assertThrows(NullPointerException.class, () -> builder.setFragment(null));
            builder.setFragment(point);
            assertSame(point, builder.create().fragment().orElseThrow());
            assertTrue(absent.fragment().isEmpty());
        }

        assertEquals(new Position(1, 1, 0), point.begin());
        assertEquals(point.begin(), point.end());
    }

    @Test
    void keepsChildFragmentsWhenTheParentHasNoSingleSourceRange() {
        final var leftFragment = new StringSource("main.cpp", "1").fragment(0, 1);
        final var rightFragment = new StringSource("value.h", "42").fragment(0, 2);
        final var left = new IntegerLiteral(Optional.of(leftFragment), 1);
        final var right = new IntegerLiteral(Optional.of(rightFragment), 42);
        final var parent = (Addition) new Addition.AdditionBuilder()
            .setLeft(left).setRight(right).create();

        assertTrue(parent.fragment().isEmpty());
        assertSame(leftFragment, parent.left().fragment().orElseThrow());
        assertSame(rightFragment, parent.right().fragment().orElseThrow());
    }
}
