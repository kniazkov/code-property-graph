/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.parser.cpp.CppPreprocessor.Emission;
import com.kniazkov.cpg.parser.cpp.CppPreprocessor.MacroDefinition;
import com.kniazkov.cpg.parser.cpp.CppPreprocessor.MacroToken;
import com.kniazkov.cpg.tree.StringSource;
import java.util.ArrayList;
import java.util.List;

/** Reduces explicitly marked definition operators before the resulting tokens are rescanned. */
final class TokenPaste {
    private TokenPaste() {
    }

    static boolean operator(final String spelling) {
        return spelling.equals("##") || spelling.equals("%:%:");
    }

    static boolean present(final MacroDefinition definition) {
        return definition.tokens().stream().anyMatch(token -> operator(token.spelling()));
    }

    static boolean validPlacement(final List<MacroToken> tokens) {
        return tokens.isEmpty() || !operator(tokens.getFirst().spelling()) && !operator(tokens.getLast().spelling());
    }

    static boolean adjacent(final List<MacroToken> tokens, final int index) {
        return index > 0 && operator(tokens.get(index - 1).spelling())
            || index + 1 < tokens.size() && operator(tokens.get(index + 1).spelling());
    }

    static List<Emission> object(final MacroDefinition definition, final int trace) {
        final List<Piece> pieces = new ArrayList<>();
        for (final var token : definition.tokens()) {
            pieces.add(new Piece(new Emission(trace, token, -1, true, null), operator(token.spelling())));
        }
        return reduce(pieces);
    }

    static List<Emission> reduce(final List<Piece> pieces) {
        final List<Emission> stack = new ArrayList<>();
        for (int index = 0; index < pieces.size(); index++) {
            final var piece = pieces.get(index);
            if (!piece.operator()) {
                stack.add(piece.emission());
            } else {
                if (stack.isEmpty() || index + 1 >= pieces.size() || pieces.get(index + 1).operator()) {
                    throw new InvalidPaste();
                }
                // The graph keeps the left and right origins; null is an internal placemarker, not a token.
                final var left = stack.removeLast();
                final var right = pieces.get(++index).emission();
                stack.add(join(left, right));
            }
        }
        return stack.stream().filter(java.util.Objects::nonNull).toList();
    }

    private static Emission join(final Emission left, final Emission right) {
        if (left == null) {
            return right;
        }
        if (right == null) {
            return left;
        }
        final String spelling = left.spelling() + right.spelling();
        final var source = new StringSource("<paste>", spelling);
        final var tokens = PreprocessingLexer.lex(source);
        if (tokens.size() != 2 || !pasteable(tokens.getFirst())
            || !tokens.getFirst().spelling().equals(spelling)
            || tokens.getFirst().fragment().begin().offset() != 0
            || tokens.getFirst().fragment().end().offset() != spelling.length()) {
            throw new InvalidPaste();
        }
        final boolean identifier = tokens.getFirst().kind() == PreprocessingLexer.Kind.IDENTIFIER;
        return left.pasted(spelling, identifier, List.of(left, right));
    }

    private static boolean pasteable(final PreprocessingLexer.Token token) {
        return switch (token.kind()) {
            case IDENTIFIER, NUMBER, PUNCTUATOR -> true;
            case STRING_LITERAL, CHARACTER_LITERAL -> completeLiteral(token.spelling());
            default -> false;
        };
    }

    private static boolean completeLiteral(final String spelling) {
        final int first = spelling.startsWith("L") ? 1 : 0;
        final char quote = spelling.charAt(first);
        for (int index = first + 1; index < spelling.length(); index++) {
            final char unit = spelling.charAt(index);
            if (unit == '\\') {
                index++;
            } else if (unit == quote) {
                return index == spelling.length() - 1 && (quote != '\'' || index > first + 1);
            }
        }
        return false;
    }

    record Piece(Emission emission, boolean operator) {
    }

    static final class InvalidPaste extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }
}
