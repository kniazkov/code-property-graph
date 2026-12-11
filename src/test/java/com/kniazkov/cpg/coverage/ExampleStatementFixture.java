/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.coverage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Exercises the suite wiring only. These are not tests of a C++03 analyzer.
 */
@Statement(
    corpus = "cpp/03",
    id = "6.5.3/1",
    title = "The for Statement",
    missing = {"Check the continue target.", "Check the initializer scope."}
)
@Tag("spec-fixture")
class ExampleStatementFixture {

    @Test
    void firstScenario() {
        assertEquals(1, Integer.parseInt("1"));
    }

    @Test
    void anotherScenario() {
        assertEquals(2, Integer.parseInt("2"));
    }
}
