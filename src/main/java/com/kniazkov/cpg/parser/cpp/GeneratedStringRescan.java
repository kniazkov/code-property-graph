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

/** Rescans complete generated invocations that use their arguments only for stringizing. */
final class GeneratedStringRescan {
    private GeneratedStringRescan() {
    }

    static List<Emission> expand(final List<Emission> replacement, final Fragment range,
                                 final Map<String, MacroDefinition> macros, final List<Trace> traces) {
        final var pending = new ArrayDeque<>(replacement);
        final List<Emission> output = new ArrayList<>();
        while (!pending.isEmpty()) {
            final var trigger = pending.removeFirst();
            final var definition = trigger.written().identifier() ? macros.get(trigger.spelling()) : null;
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
            if (!stringizingOnly(definition)) {
                return null;
            }
            final var arguments = collect(pending, definition.parameters().size());
            if (arguments == null) {
                return null;
            }
            // Generated argument text is not a source slice. Keep the containing invocation
            // as a range and retain each input token's independent provenance in the graph.
            final var call = new MacroArguments.Call(range, definition,
                java.util.Collections.nCopies(arguments.size(), range), null, -1, null, arguments);
            final int trace = traces.size();
            traces.add(new Trace(trigger.written().range(), definition, trigger.trace(), call));
            final List<Emission> expanded = new ArrayList<>();
            disabled.add(definition.name());
            for (int item = 0; item < definition.tokens().size(); item++) {
                final var token = definition.tokens().get(item);
                if (MacroSubstitution.hash(token.spelling())) {
                    final int argument = parameter(definition, definition.tokens().get(++item).spelling());
                    expanded.add(new Emission(trace, token, argument, true, call, false,
                        spell(arguments.get(argument), true)));
                } else {
                    final var object = token.identifier() ? macros.get(token.spelling()) : null;
                    if (object != null && !object.functionLike() && !disabled.contains(object.name())) {
                        final int start = expanded.size();
                        CppPreprocessor.rescan(object, token.range(), macros, disabled, traces, expanded, trace, -1, null);
                        MacroSubstitution.inheritGap(expanded, start, token.separated());
                    } else {
                        expanded.add(new Emission(trace, token, -1, true, null, disabled.contains(token.spelling())));
                    }
                }
            }
            for (int i = expanded.size() - 1; i >= 0; i--) {
                pending.addFirst(expanded.get(i));
            }
        }
        return output;
    }

    private static boolean stringizingOnly(final MacroDefinition definition) {
        boolean usesHash = false;
        for (int index = 0; index < definition.tokens().size(); index++) {
            final var token = definition.tokens().get(index);
            if (MacroSubstitution.hash(token.spelling())) {
                usesHash = true;
                index++;
            } else if (token.spelling().equals("##") || token.spelling().equals("%:%:")
                || token.identifier() && parameter(definition, token.spelling()) >= 0) {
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

    private static List<List<Emission>> collect(final ArrayDeque<Emission> pending, final int count) {
        pending.removeFirst();
        final List<List<Emission>> arguments = new ArrayList<>();
        List<Emission> current = new ArrayList<>();
        int depth = 0;
        while (!pending.isEmpty()) {
            final var token = pending.removeFirst();
            final var spelling = token.spelling();
            if (spelling.equals(")") && depth == 0) {
                if (!current.isEmpty()) {
                    arguments.add(List.copyOf(current));
                } else if (count != 0 || !arguments.isEmpty()) {
                    return null;
                }
                return arguments.size() == count ? List.copyOf(arguments) : null;
            }
            if (spelling.equals(",") && depth == 0) {
                if (current.isEmpty()) {
                    return null;
                }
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
