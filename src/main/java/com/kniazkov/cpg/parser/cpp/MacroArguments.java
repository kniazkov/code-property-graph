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

/** Collects raw argument slices without expanding or parsing their contents. */
final class MacroArguments {
    private MacroArguments() {
    }

    static boolean directive(final PreprocessingLexer.Token token) {
        return token.lineStart() && token.kind() == PreprocessingLexer.Kind.PUNCTUATOR
            && (token.spelling().equals("#") || token.spelling().equals("%:"));
    }

    static Call collect(final StringSource source, final PreprocessingLexer.Scan input, final int start,
                        final CppPreprocessor.MacroDefinition definition) {
        final var tokens = input.tokens();
        final int eof = tokens.size() - 1;
        int boundary = -1;
        int depth = 0;
        int cursor = start + 2;
        for (; cursor < eof; cursor++) {
            final var token = tokens.get(cursor);
            if (directive(token)) {
                break;
            }
            if (punct(token, "(")) {
                depth++;
            } else if (punct(token, ")")) {
                if (depth == 0) {
                    return finish(source, tokens, start, cursor, cursor + 1,
                        token.fragment().end().offset(), definition, token.fragment());
                }
                depth--;
            } else if (depth == 0 && boundary < 0 && (punct(token, ";") || punct(token, "}"))) {
                // A semicolon is legal preprocessing input. Remember it only for failed lookahead.
                boundary = cursor;
            }
        }
        if (boundary >= 0) {
            cursor = boundary;
        } else if (cursor == eof) {
            final int line = tokens.get(start).logicalLine();
            cursor = start + 2;
            while (cursor < eof && tokens.get(cursor).logicalLine() == line) {
                cursor++;
            }
            final int end = Math.max(tokens.get(start + 1).fragment().end().offset(), input.lineEnds().get(line));
            return finish(source, tokens, start, cursor, cursor, end, definition, null);
        }
        return finish(source, tokens, start, cursor, cursor, tokens.get(cursor).fragment().begin().offset(), definition, null);
    }

    /** Reads an invocation strictly within the bounds of a single written argument. */
    static Call collectBounded(final List<PreprocessingLexer.Token> tokens, final int start, final int limit,
                               final CppPreprocessor.MacroDefinition definition) {
        int depth = 0;
        for (int index = start + 2; index < limit; index++) {
            final var token = tokens.get(index);
            if (punct(token, "(")) {
                depth++;
            } else if (punct(token, ")") && depth-- == 0) {
                return finish((StringSource) token.fragment().source(), tokens, start, index, index + 1,
                    token.fragment().end().offset(), definition, token.fragment());
            }
        }
        return null;
    }

    private static Call finish(final StringSource source, final List<PreprocessingLexer.Token> tokens, final int start,
                               final int limit, final int next, final int end,
                               final CppPreprocessor.MacroDefinition definition, final Fragment closing) {
        final List<Fragment> arguments = new ArrayList<>();
        int from = start + 2;
        int depth = 0;
        for (int index = from; index < limit; index++) {
            final var token = tokens.get(index);
            if (punct(token, "(")) {
                depth++;
            } else if (punct(token, ")")) {
                depth--;
            } else if (depth == 0 && punct(token, ",")) {
                arguments.add(argument(source, tokens, from, index, token.fragment().begin().offset()));
                from = index + 1;
            }
        }
        if (limit > start + 2 || !definition.parameters().isEmpty()) {
            final int insertion = closing == null ? end : closing.begin().offset();
            arguments.add(argument(source, tokens, from, limit, insertion));
        }
        final String issue = closing == null ? "unterminatedMacroInvocation"
            : arguments.size() != definition.parameters().size() ? "macroArgumentCount"
            : emptyNotPasted(definition, arguments) ? "emptyMacroArgument" : null;
        return new Call(source.fragment(tokens.get(start).fragment().begin().offset(), end), definition,
            List.copyOf(arguments), closing, next, issue, List.of(), tokens.get(start).spelling());
    }

    private static boolean emptyNotPasted(final CppPreprocessor.MacroDefinition definition,
                                          final List<Fragment> arguments) {
        for (int argument = 0; argument < arguments.size(); argument++) {
            final var range = arguments.get(argument);
            if (!range.begin().equals(range.end())) {
                continue;
            }
            boolean pasted = false;
            for (int index = 0; index < definition.tokens().size(); index++) {
                final var token = definition.tokens().get(index);
                if (token.identifier() && definition.parameters().get(argument).key().equals(token.key())) {
                    if (!TokenPaste.adjacent(definition.tokens(), index)) {
                        return true;
                    }
                    pasted = true;
                }
            }
            if (!pasted) {
                return true;
            }
        }
        return false;
    }

    private static Fragment argument(final StringSource source, final List<PreprocessingLexer.Token> tokens,
                                     final int from, final int end, final int insertion) {
        return from == end ? source.fragment(insertion, insertion)
            : source.fragment(tokens.get(from).fragment().begin().offset(), tokens.get(end - 1).fragment().end().offset());
    }

    private static boolean punct(final PreprocessingLexer.Token token, final String spelling) {
        return token.kind() == PreprocessingLexer.Kind.PUNCTUATOR && token.spelling().equals(spelling);
    }

    record Call(Fragment range, CppPreprocessor.MacroDefinition definition, List<Fragment> arguments,
                Fragment closing, int next, String issue, List<List<CppPreprocessor.Emission>> generated,
                String operatorSpelling) {
        Call(final Fragment range, final CppPreprocessor.MacroDefinition definition, final List<Fragment> arguments,
             final Fragment closing, final int next, final String issue) {
            this(range, definition, arguments, closing, next, issue, List.of(), definition.name());
        }
    }
}
