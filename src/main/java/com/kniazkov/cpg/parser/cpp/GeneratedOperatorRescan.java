/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.parser.cpp.CppPreprocessor.Emission;
import com.kniazkov.cpg.parser.cpp.CppPreprocessor.MacroDefinition;
import com.kniazkov.cpg.parser.cpp.CppPreprocessor.Trace;
import com.kniazkov.cpg.tree.Fragment;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/** Rescans complete generated invocations that use parameters as raw operator operands. */
final class GeneratedOperatorRescan {
    private GeneratedOperatorRescan() {
    }

    static List<Emission> expand(final List<Emission> replacement, final Fragment range,
                                 final Map<String, MacroDefinition> macros, final List<Trace> traces) {
        final var pending = new ArrayDeque<>(replacement);
        final List<Emission> output = new ArrayList<>();
        while (!pending.isEmpty()) {
            final var trigger = pending.removeFirst();
            final var definition = trigger.identifier() ? macros.get(trigger.spelling()) : null;
            if (trigger.unavailable() || definition == null || !definition.functionLike()
                || pending.isEmpty() || !pending.peekFirst().spelling().equals("(")) {
                output.add(trigger);
                continue;
            }
            final var disabled = new HashSet<String>();
            for (int index = trigger.trace(); index >= 0; index = traces.get(index).parent()) {
                disabled.add(traces.get(index).definition().name());
            }
            if (disabled.contains(definition.name())) {
                output.add(trigger.suppress(definition.name()));
                continue;
            }
            if (!rawOperandsOnly(definition)) {
                return null;
            }
            final var arguments = collect(pending, definition);
            if (arguments == null) {
                return null;
            }
            // Generated argument text is not a source slice. Keep the containing invocation
            // as a range and retain each input token's independent provenance in the graph.
            final var call = new MacroArguments.Call(range, definition,
                java.util.Collections.nCopies(arguments.size(), range), null, -1, null, arguments);
            final int trace = traces.size();
            traces.add(new Trace(trigger.written().range(), definition, trigger.trace(), call));
            disabled.add(definition.name());
            final List<TokenPaste.Piece> pieces = new ArrayList<>();
            for (int item = 0; item < definition.tokens().size(); item++) {
                final var token = definition.tokens().get(item);
                final int operand = token.identifier() ? parameter(definition, token.spelling()) : -1;
                if (MacroSubstitution.hash(token.spelling())) {
                    final int argument = parameter(definition, definition.tokens().get(++item).spelling());
                    pieces.add(new TokenPaste.Piece(new Emission(trace, token, argument, true, call, false,
                        spell(arguments.get(argument), true)), false));
                } else if (operand >= 0) {
                    final var actual = arguments.get(operand);
                    for (int offset = 0; offset < actual.size(); offset++) {
                        final var source = actual.get(offset);
                        // A raw operand belongs to this call, but still links to the incoming occurrence.
                        pieces.add(new TokenPaste.Piece(new Emission(trace, source.written(), operand,
                            source.definitionToken(), call, source.unavailable(), source.generated(),
                            offset == 0 ? token.separated() : source.separated(), List.of(source), source.identifier()), false));
                    }
                    if (actual.isEmpty()) {
                        pieces.add(new TokenPaste.Piece(null, false));
                    }
                } else {
                    pieces.add(new TokenPaste.Piece(new Emission(trace, token, -1, true, null), TokenPaste.operator(token.spelling())));
                }
            }
            final List<Emission> expanded = new ArrayList<>();
            for (final var piece : TokenPaste.reduce(pieces)) {
                final var object = piece.identifier() ? macros.get(piece.spelling()) : null;
                if (!piece.unavailable() && object != null && !object.functionLike() && !disabled.contains(object.name())) {
                    final List<Emission> nested = new ArrayList<>();
                    CppPreprocessor.rescan(object, piece.written().range(), macros, disabled, traces, nested, trace,
                        piece.argument(), piece.call());
                    MacroSubstitution.inheritGap(nested, 0, piece.separated());
                    nested.forEach(emission -> expanded.add(emission.carryInputs(piece.inputs())));
                } else {
                    expanded.add(disabled.contains(piece.spelling()) ? piece.suppress(piece.spelling()) : piece);
                }
            }
            for (int i = expanded.size() - 1; i >= 0; i--) {
                pending.addFirst(expanded.get(i));
            }
        }
        return output;
    }

    private static boolean rawOperandsOnly(final MacroDefinition definition) {
        boolean usesHash = false;
        for (int index = 0; index < definition.tokens().size(); index++) {
            final var token = definition.tokens().get(index);
            if (MacroSubstitution.hash(token.spelling())) {
                usesHash = true;
                index++;
            } else if (TokenPaste.operator(token.spelling())) {
                usesHash = true;
            } else if (token.identifier() && parameter(definition, token.spelling()) >= 0
                && !TokenPaste.adjacent(definition.tokens(), index)) {
                return false;
            }
        }
        return usesHash;
    }

    private static int parameter(final MacroDefinition definition, final String spelling) {
        for (int index = 0; index < definition.parameters().size(); index++) {
            if (definition.parameters().get(index).spelling().equals(spelling)) {
                return index;
            }
        }
        return -1;
    }

    private static List<List<Emission>> collect(final ArrayDeque<Emission> pending, final MacroDefinition definition) {
        final int count = definition.parameters().size();
        pending.removeFirst();
        final List<List<Emission>> arguments = new ArrayList<>();
        List<Emission> current = new ArrayList<>();
        int depth = 0;
        while (!pending.isEmpty()) {
            final var token = pending.removeFirst();
            final var spelling = token.spelling();
            if (spelling.equals(")") && depth == 0) {
                if (!current.isEmpty() || count != 0 || !arguments.isEmpty()) {
                    arguments.add(List.copyOf(current));
                }
                return arguments.size() == count && validEmptyOperands(definition, arguments) ? List.copyOf(arguments) : null;
            }
            if (spelling.equals(",") && depth == 0) {
                arguments.add(List.copyOf(current));
                current = new ArrayList<>();
            } else {
                if (spelling.equals("(")) {
                    depth++;
                } else if (spelling.equals(")")) {
                    depth--;
                }
                current.add(token);
            }
        }
        return null;
    }

    private static boolean validEmptyOperands(final MacroDefinition definition, final List<List<Emission>> arguments) {
        for (int index = 0; index < arguments.size(); index++) {
            if (arguments.get(index).isEmpty()) {
                final var parameter = definition.parameters().get(index).spelling();
                boolean pasted = false;
                for (int token = 0; token < definition.tokens().size(); token++) {
                    final var item = definition.tokens().get(token);
                    if (item.identifier() && item.spelling().equals(parameter)) {
                        if (!TokenPaste.adjacent(definition.tokens(), token)) {
                            return false;
                        }
                        pasted = true;
                    }
                }
                if (!pasted) {
                    return false;
                }
            }
        }
        return true;
    }

    static String spell(final List<Emission> argument, final boolean quote) {
        final var text = new StringBuilder();
        if (quote) {
            text.append('"');
        }
        for (int index = 0; index < argument.size(); index++) {
            final var piece = argument.get(index);
            final var spelling = piece.spelling();
            if (index > 0 && piece.separated()) {
                text.append(' ');
            }
            final boolean literal = spelling.startsWith("\"") || spelling.startsWith("L\"")
                || spelling.startsWith("'") || spelling.startsWith("L'");
            for (int offset = 0; offset < spelling.length(); offset++) {
                final char unit = spelling.charAt(offset);
                if (quote && literal && (unit == '"' || unit == '\\')) {
                    text.append('\\');
                }
                text.append(unit);
            }
        }
        return quote ? text.append('"').toString() : text.toString();
    }
}
