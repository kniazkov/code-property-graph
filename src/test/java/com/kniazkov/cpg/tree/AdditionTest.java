/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class AdditionTest {

    private static Expression expression(final int value) {
        return new IntegerLiteral(Fragment.EMPTY, value);
    }

    @Test
    void builderCreatesNode() {
        final Expression left = expression(1);
        final Expression right = expression(2);
        final Addition.AdditionBuilder builder = new Addition.AdditionBuilder();
        assertFalse(builder.valid());
        builder.setLeft(left).setRight(right);
        assertTrue(builder.valid());
        final Addition addition = (Addition) builder.create();
        assertSame(left, addition.left());
        assertSame(right, addition.right());
    }

    @Test
    void typeHasExpectedName() {
        assertEquals("addition", Addition.TYPE.name());
    }

    @Test
    void typeDescribesTwoRequiredChildren() {
        final Set<ChildDescriptor> children = Addition.TYPE.children();
        assertEquals(2, children.size());
        for (final ChildDescriptor descriptor : children) {
            assertEquals(Cardinality.REQUIRED, descriptor.cardinality());
            assertTrue("left".equals(descriptor.tag()) || "right".equals(descriptor.tag()));
        }
    }

    @Test
    void childrenByTag() {
        final Expression left = expression(3);
        final Expression right = expression(4);
        final Addition addition = new Addition(Fragment.EMPTY, left, right);
        assertEquals(List.of(left), addition.children("left"));
        assertEquals(List.of(right), addition.children("right"));
        assertTrue(addition.children("unknown").isEmpty());
    }

    @Test
    void setChildrenByTag() {
        final Expression left = expression(5);
        final Expression right = expression(6);
        final Addition.AdditionBuilder builder = new Addition.AdditionBuilder();
        assertTrue(builder.setChildren("left", List.of(left)));
        assertTrue(builder.setChildren("right", List.of(right)));
        assertTrue(builder.valid());
        final Addition addition = (Addition) builder.create();
        assertSame(left, addition.left());
        assertSame(right, addition.right());
    }

    @Test
    void setChildrenRejectsWrongTag() {
        final Addition.AdditionBuilder builder = new Addition.AdditionBuilder();
        assertFalse(builder.setChildren("other", List.of(expression(1))));
    }

    @Test
    void setChildrenRejectsWrongSize() {
        final Addition.AdditionBuilder builder = new Addition.AdditionBuilder();
        assertFalse(builder.setChildren("left", List.of()));
        assertFalse(builder.setChildren("left", List.of(expression(1), expression(2))));
    }

    @Test
    void setPropertyReturnsFalse() {
        final Addition.AdditionBuilder builder = new Addition.AdditionBuilder();
        assertFalse(builder.setProperty("x", "y"));
    }

    @Test
    void createThrowsWhenInvalid() {
        final Addition.AdditionBuilder builder = new Addition.AdditionBuilder();
        assertThrows(IllegalStateException.class, builder::create);
    }

    @Test
    void fragmentIsPreserved() {
        final Fragment fragment = new Fragment(
            Fragment.EMPTY.source(),
            new Position(1, 1, 0),
            new Position(1, 2, 1)
        );
        final Addition addition = new Addition(fragment, expression(1), expression(2));
        assertSame(fragment, addition.fragment());
    }
}
