/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.parser.cpp.CppToken.Kind;
import java.util.List;

/** Independent published C++03 token-pair inventory shared by the statement checks. */
final class CppAlternativeTokenCases {
    record Pair(String alternative, String primary, Kind kind) {
    }

    static final List<Pair> PAIRS = List.of(
        new Pair("<%", "{", Kind.LEFT_BRACE), new Pair("%>", "}", Kind.RIGHT_BRACE),
        new Pair("<:", "[", Kind.LEFT_BRACKET), new Pair(":>", "]", Kind.RIGHT_BRACKET),
        new Pair("%:", "#", Kind.HASH), new Pair("%:%:", "##", Kind.HASH_HASH),
        new Pair("and", "&&", Kind.AND_AND), new Pair("and_eq", "&=", Kind.AMPERSAND_ASSIGN),
        new Pair("bitand", "&", Kind.AMPERSAND), new Pair("bitor", "|", Kind.PIPE),
        new Pair("compl", "~", Kind.TILDE), new Pair("not", "!", Kind.NOT),
        new Pair("not_eq", "!=", Kind.NOT_EQUAL), new Pair("or", "||", Kind.OR_OR),
        new Pair("or_eq", "|=", Kind.PIPE_ASSIGN), new Pair("xor", "^", Kind.CARET),
        new Pair("xor_eq", "^=", Kind.CARET_ASSIGN));

    private CppAlternativeTokenCases() {
    }
}
