/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.kniazkov.cpg.parser.PrecedenceParser.Associativity;
import com.kniazkov.cpg.parser.PrecedenceParser.Infix;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PrecedenceParserTest {

    @Test
    void genericTableCanChooseRightAssociativityAndLeavesDelimitersToTheLanguage() {
        final var tokens = new TokenCursor<>(List.of("a", "^", "b", "^", "c", ";", "<eof>"));
        final var table = Map.of("^", new Infix<String, String>(10, Associativity.RIGHT,
            (operator, left, right) -> "(" + left + operator + right + ")"));
        final var parser = new PrecedenceParser<>(tokens, token -> token, tokens::advance, Map.of(), table);

        assertEquals("(a^(b^c))", parser.parse());
        assertEquals(";", tokens.peek());
    }
}
