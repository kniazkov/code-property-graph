/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.StringSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Rescans one directive operand without exposing tokens on the next logical line. */
final class ComputedHeader {
    private ComputedHeader() {
    }

    static Result expand(final StringSource source, final PreprocessingLexer.Scan input, final int start,
                         final int line, final Fragment directive, final Map<String, CppPreprocessor.MacroDefinition> macros) {
        final var bounded = new ArrayList<PreprocessingLexer.Token>();
        for (int i = start; i < input.tokens().size(); i++) {
            final var token = input.tokens().get(i);
            if (token.kind() == PreprocessingLexer.Kind.EOF || token.logicalLine() != line) {
                break;
            }
            bounded.add(token);
        }
        final int limit = bounded.size();
        final int end = directive.end().offset();
        bounded.add(new PreprocessingLexer.Token(PreprocessingLexer.Kind.EOF, "", false, false, line, source.fragment(end, end)));
        final var scan = new PreprocessingLexer.Scan(bounded, input.lineEnds(), List.of());
        final List<Piece> output = new ArrayList<>();
        final List<CppPreprocessor.Expansion> expansions = new ArrayList<>();
        for (int i = 0; i < limit; i++) {
            final var token = bounded.get(i);
            final var definition = token.kind() == PreprocessingLexer.Kind.IDENTIFIER ? macros.get(token.spelling()) : null;
            if (definition == null || definition.functionLike() && !bounded.get(i + 1).spelling().equals("(")) {
                output.add(new Piece(token.spelling(), token.separated(), token.kind() == PreprocessingLexer.Kind.LITERAL));
                continue;
            }
            try {
                final CppPreprocessor.Expansion first;
                int next = i + 1;
                if (definition.functionLike()) {
                    final var call = MacroArguments.collectBounded(bounded, i, limit, definition);
                    if (call == null || call.issue() != null) {
                        return new Result(null, expansions);
                    }
                    next = call.next();
                    first = MacroSubstitution.expand(call, bounded.subList(i + 2, next - 1), macros);
                } else {
                    first = CppPreprocessor.expand(token, macros);
                }
                if (first == null) {
                    return new Result(null, expansions);
                }
                final var rescan = MacroSuffixRescan.join(source, scan, macros, first, next, new ArrayList<>());
                i = rescan.next() - 1;
                final var expansion = rescan.expansion();
                if (expansion.emissions().size() != expansion.tokens().size()) {
                    return new Result(null, expansions);
                }
                expansions.add(expansion);
                for (int j = 0; j < expansion.emissions().size(); j++) {
                    final var emission = expansion.emissions().get(j);
                    final boolean literal = expansion.tokens().get(j).kind() == CppToken.Kind.STRING_LITERAL;
                    output.add(new Piece(emission.spelling(), emission.separated(), literal));
                }
            } catch (final TokenPaste.InvalidPaste invalid) {
                return new Result(null, expansions);
            }
        }
        return new Result(form(output), expansions);
    }

    private static String form(final List<Piece> pieces) {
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

    private record Piece(String spelling, boolean separated, boolean literal) {
    }

    record Result(String spelling, List<CppPreprocessor.Expansion> expansions) {
        Result {
            expansions = List.copyOf(expansions);
        }
    }
}
