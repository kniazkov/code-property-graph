/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.StringSource;
import java.util.List;
import java.util.Map;

/** Interprets the bounded replacement of a computed include operand. */
final class ComputedHeader {
    private ComputedHeader() {
    }

    static Result expand(final StringSource source, final PreprocessingLexer.Scan input, final int start,
                         final int line, final Fragment directive, final Map<String, CppPreprocessor.MacroDefinition> macros) {
        final var result = DirectiveOperandExpansion.expand(source, input, start, line, directive, macros);
        return new Result(result.pieces() == null ? null : form(result.pieces()), result.expansions());
    }

    private static String form(final List<DirectiveOperandExpansion.Piece> pieces) {
        if (pieces.size() == 1) {
            final var one = pieces.getFirst();
            // The token supplies the spelling, not a decoded string value.
            return one.literal() && one.spelling().length() > 2
                && one.spelling().startsWith("\"") && one.spelling().endsWith("\"") ? one.spelling() : null;
        }
        if (pieces.size() < 3 || !pieces.getFirst().spelling().equals("<") || !pieces.getLast().spelling().equals(">")) {
            return null;
        }
        final var name = new StringBuilder("<");
        for (int i = 1; i < pieces.size() - 1; i++) {
            final var piece = pieces.get(i);
            if (piece.spelling().contains(">")) {
                return null;
            }
            // Include the gap after '<' and internal gaps; never consume the gap before '>'.
            if (piece.separated()) {
                name.append(' ');
            }
            name.append(piece.spelling());
        }
        return name.append('>').toString();
    }

    record Result(String spelling, List<CppPreprocessor.Expansion> expansions) {
        Result {
            expansions = List.copyOf(expansions);
        }
    }
}
