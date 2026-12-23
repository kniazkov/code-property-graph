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
final class DirectiveOperandExpansion {
    private DirectiveOperandExpansion() {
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
            final var definition = token.kind() == PreprocessingLexer.Kind.IDENTIFIER ? CppPreprocessor.lookup(macros, token.spelling()) : null;
            if (definition == null || definition.functionLike() && !bounded.get(i + 1).spelling().equals("(")) {
                output.add(new Piece(token.spelling(), token.separated(), token.kind() == PreprocessingLexer.Kind.LITERAL));
                continue;
            }
            try {
                final CppPreprocessor.Expansion first;
                int next = i + 1;
                // The same collector used for ordinary source can never pass this local EOF.
                final var tail = new GeneratedOperatorRescan.PhysicalTail(scan, next);
                if (definition.functionLike()) {
                    final var call = MacroArguments.collectBounded(bounded, i, limit, definition);
                    if (call == null || call.issue() != null) {
                        return new Result(null, expansions);
                    }
                    next = call.next();
                    tail.reset(next);
                    first = MacroSubstitution.expand(call, bounded.subList(i + 2, next - 1), macros, tail);
                } else {
                    first = CppPreprocessor.expand(token, macros, tail);
                }
                if (first == null) {
                    return new Result(null, expansions);
                }
                next = tail.next();
                final var rescan = MacroSuffixRescan.join(source, scan, macros, first, next, new ArrayList<>(), tail);
                i = rescan.next() - 1;
                final var expansion = rescan.expansion();
                // The directive reports the final failure once; do not attach a failed rescan as a second diagnostic.
                if (expansion.emissions().size() != expansion.tokens().size()
                    || expansion.tokens().stream().anyMatch(item -> item.kind() == CppToken.Kind.MACRO_ERROR)) {
                    return new Result(null, expansions);
                }
                expansions.add(expansion);
                for (int j = 0; j < expansion.emissions().size(); j++) {
                    final var emission = expansion.emissions().get(j);
                    final boolean literal = expansion.tokens().get(j).kind() == CppToken.Kind.STRING_LITERAL;
                    output.add(new Piece(emission.spelling(), emission.separated(), literal));
                }
            } catch (final TokenPaste.InvalidPaste | GeneratedOperatorRescan.InvalidCall | MacroStringization.InvalidResult invalid) {
                return new Result(null, expansions);
            }
        }
        return new Result(List.copyOf(output), expansions);
    }

    record Piece(String spelling, boolean separated, boolean literal) {
    }

    /** Null pieces denote an expansion fault; an empty list is a successful empty replacement. */
    record Result(List<Piece> pieces, List<CppPreprocessor.Expansion> expansions) {
        Result {
            expansions = List.copyOf(expansions);
        }
    }
}
