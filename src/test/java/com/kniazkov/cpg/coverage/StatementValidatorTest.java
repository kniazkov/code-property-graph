/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.coverage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class StatementValidatorTest {

    private static final Map<String, Map<String, String>> CATALOGS =
        Map.of("cpp/03", Map.of("6.5.3/1", "The for Statement"));

    @Test
    void rejectsUnknownLocator() {
        assertInvalid(Unknown.class, "Unknown published statement cpp/03:9.99/1");
    }

    @Test
    void rejectsInexactTitle() {
        assertInvalid(WrongTitle.class, "expected 'The for Statement'");
    }

    @Test
    void rejectsTwoGroupsForOneLocator() {
        final var error = assertThrows(IllegalArgumentException.class, () ->
            StatementValidator.validate(List.of(ExampleStatementFixture.class, Duplicate.class), CATALOGS)
        );
        assertTrue(error.getMessage().contains("Duplicate statement group for cpp/03:6.5.3/1"));
    }

    @Test
    void readsMissingRequirementsInOrder() {
        final var group = StatementValidator.validate(List.of(ExampleStatementFixture.class), CATALOGS).getFirst();
        assertEquals("6.5.3/1", group.id());
        assertEquals("The for Statement", group.title());
        assertEquals(List.of("Check the continue target.", "Check the initializer scope."), group.missing());
    }

    @Test
    void rejectsAnUnknownCorpusEvenIfTheLocatorExistsInAnotherCorpus() {
        assertInvalid(OtherCorpus.class, "Unknown statement corpus fixture/02");
    }

    @Test
    void discoversTwoCorporaAndValidatesTheSameLocatorIndependently(@TempDir final Path root)
        throws Exception {
        createCorpus(root.resolve("cpp/03"), "The for Statement");
        createCorpus(root.resolve("fixture/02"), "A fixture-only heading");

        final var groups = StatementValidator.validate(
            List.of(OtherCorpus.class, ExampleStatementFixture.class), StatementCatalog.load(root)
        );

        assertEquals(List.of("cpp/03:6.5.3/1 The for Statement",
            "fixture/02:6.5.3/1 A fixture-only heading"),
            groups.stream().map(StatementValidator.Group::label).toList());
    }

    private static void createCorpus(final Path corpus, final String title) throws Exception {
        Files.createDirectories(corpus.resolve("meta"));
        Files.createDirectories(corpus.resolve("statements"));
        Files.writeString(corpus.resolve("meta/paragraphs.jsonl"), """
            {"paragraph":"6.5.3/1","status":"published","file":"statements/6.5.3-1.md"}
            """);
        Files.writeString(corpus.resolve("statements/6.5.3-1.md"), "# " + title + "\n");
    }

    private static void assertInvalid(final Class<?> group, final String text) {
        final var error = assertThrows(IllegalArgumentException.class,
            () -> StatementValidator.validate(List.of(group), CATALOGS));
        assertTrue(error.getMessage().contains(text), error::getMessage);
    }

    @Statement(corpus = "cpp/03", id = "9.99/1", title = "Unknown")
    private static final class Unknown {
    }

    @Statement(corpus = "cpp/03", id = "6.5.3/1", title = "The For Statement")
    private static final class WrongTitle {
    }

    @Statement(corpus = "cpp/03", id = "6.5.3/1", title = "The for Statement")
    private static final class Duplicate {
    }
    @Statement(corpus = "fixture/02", id = "6.5.3/1", title = "A fixture-only heading")
    private static final class OtherCorpus {
    }
}
