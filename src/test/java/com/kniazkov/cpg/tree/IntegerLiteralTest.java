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

class IntegerLiteralTest {

    @Test
    void builderCreatesValue() {
        final IntegerLiteral.IntegerLiteralBuilder builder =
            new IntegerLiteral.IntegerLiteralBuilder();
        assertFalse(builder.valid());
        builder.setValue(42);
        assertTrue(builder.valid());
        final IntegerLiteral literal = (IntegerLiteral) builder.create();
        assertEquals(42, literal.value());
    }

    @Test
    void typeHasExpectedName() {
        assertEquals("integer", IntegerLiteral.TYPE.name());
    }

    @Test
    void propertiesContainValue() {
        final IntegerLiteral literal = new IntegerLiteral(null, 7);
        assertEquals(7, literal.properties().get(IntegerLiteral.VALUE_PROPERTY));
        assertEquals(7, literal.property(IntegerLiteral.VALUE_PROPERTY).orElseThrow());
    }

    @Test
    void hasNoChildren() {
        final IntegerLiteral literal = new IntegerLiteral(null, 1);
        assertTrue(literal.children("anything").isEmpty());
        assertTrue(literal.type().children().isEmpty());
    }

    @Test
    void setPropertyParsesValue() {
        final IntegerLiteral.IntegerLiteralBuilder builder =
            new IntegerLiteral.IntegerLiteralBuilder();
        assertTrue(builder.setProperty(IntegerLiteral.VALUE_PROPERTY, 15));
        assertTrue(builder.valid());
        assertEquals(15, ((IntegerLiteral) builder.create()).value());
    }

    @Test
    void setPropertyRejectsUnknownName() {
        final IntegerLiteral.IntegerLiteralBuilder builder =
            new IntegerLiteral.IntegerLiteralBuilder();
        assertFalse(builder.setProperty(new Property<>("other", Integer.class), 1));
    }

    @Test
    void setPropertyRejectsNonNumeric() {
        final IntegerLiteral.IntegerLiteralBuilder builder =
            new IntegerLiteral.IntegerLiteralBuilder();
        assertFalse(builder.setProperty(new Property<>("value", String.class), "abc"));
        assertFalse(builder.valid());
    }

    @Test
    void setChildrenReturnsFalse() {
        final IntegerLiteral.IntegerLiteralBuilder builder =
            new IntegerLiteral.IntegerLiteralBuilder();
        assertFalse(builder.setChildren("x", List.of()));
    }

    @Test
    void createThrowsWhenInvalid() {
        final IntegerLiteral.IntegerLiteralBuilder builder =
            new IntegerLiteral.IntegerLiteralBuilder();
        assertThrows(IllegalStateException.class, builder::create);
    }
}
