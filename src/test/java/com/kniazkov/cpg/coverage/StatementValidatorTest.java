/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.coverage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class StatementValidatorTest {

    private static final Map<String, String> TITLES = Map.of("6.5.3/1", "The for Statement");

    @Test
    void rejectsUnknownLocator() {
        assertInvalid(Unknown.class, "Unknown published statement 9.99/1");
    }

    @Test
    void rejectsInexactTitle() {
        assertInvalid(WrongTitle.class, "expected 'The for Statement'");
    }

    @Test
    void rejectsTwoGroupsForOneLocator() {
        final var error = assertThrows(IllegalArgumentException.class, () ->
            StatementValidator.validate(List.of(ExampleStatementFixture.class, Duplicate.class), TITLES)
        );
        assertTrue(error.getMessage().contains("Duplicate statement group for 6.5.3/1"));
    }

    @Test
    void readsMissingRequirementsInOrder() {
        final var group = StatementValidator.validate(List.of(ExampleStatementFixture.class), TITLES).getFirst();
        assertEquals("6.5.3/1", group.id());
        assertEquals("The for Statement", group.title());
        assertEquals(List.of("Check the continue target.", "Check the initializer scope."), group.missing());
    }

    private static void assertInvalid(final Class<?> group, final String text) {
        final var error = assertThrows(IllegalArgumentException.class,
            () -> StatementValidator.validate(List.of(group), TITLES));
        assertTrue(error.getMessage().contains(text), error::getMessage);
    }

    @Statement(id = "9.99/1", title = "Unknown")
    private static final class Unknown {
    }

    @Statement(id = "6.5.3/1", title = "The For Statement")
    private static final class WrongTitle {
    }

    @Statement(id = "6.5.3/1", title = "The for Statement")
    private static final class Duplicate {
    }
}
