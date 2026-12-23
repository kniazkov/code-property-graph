/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.parser.cpp.CppToken.Kind;
import java.util.Map;

/** C++03's complete alternative token table: same ordinary kind, different written spelling. */
final class CppAlternativeTokens {
    private static final Map<String, Kind> WORDS = Map.ofEntries(
        Map.entry("and", Kind.AND_AND),
        Map.entry("and_eq", Kind.AMPERSAND_ASSIGN),
        Map.entry("bitand", Kind.AMPERSAND),
        Map.entry("bitor", Kind.PIPE),
        Map.entry("compl", Kind.TILDE),
        Map.entry("not", Kind.NOT),
        Map.entry("not_eq", Kind.NOT_EQUAL),
        Map.entry("or", Kind.OR_OR),
        Map.entry("or_eq", Kind.PIPE_ASSIGN),
        Map.entry("xor", Kind.CARET),
        Map.entry("xor_eq", Kind.CARET_ASSIGN));

    private static final Map<String, Kind> DIGRAPHS = Map.of(
        "<%", Kind.LEFT_BRACE, "%>", Kind.RIGHT_BRACE,
        "<:", Kind.LEFT_BRACKET, ":>", Kind.RIGHT_BRACKET,
        "%:", Kind.HASH, "%:%:", Kind.HASH_HASH);

    private CppAlternativeTokens() {
    }

    static Kind word(final String spelling) {
        return WORDS.get(spelling);
    }

    static Map<String, Kind> digraphs() {
        return DIGRAPHS;
    }
}
