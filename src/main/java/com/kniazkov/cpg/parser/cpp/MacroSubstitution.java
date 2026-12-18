/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.parser.cpp.CppPreprocessor.Emission;
import com.kniazkov.cpg.parser.cpp.CppPreprocessor.Expansion;
import com.kniazkov.cpg.parser.cpp.CppPreprocessor.MacroDefinition;
import com.kniazkov.cpg.parser.cpp.CppPreprocessor.MacroToken;
import com.kniazkov.cpg.parser.cpp.CppPreprocessor.Trace;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Performs ordinary argument substitution within one collected invocation. */
final class MacroSubstitution {
    private static final Set<String> SPECIAL = Set.of("#", "##", "%:", "%:%:");

    private MacroSubstitution() {
    }

    static Expansion expand(final MacroArguments.Call call, final List<PreprocessingLexer.Token> raw,
                            final Map<String, MacroDefinition> macros) {
        final var definition = call.definition();
        if (definition.tokens().stream().anyMatch(token -> SPECIAL.contains(token.spelling()))) {
            return null;
        }
        final List<Trace> traces = new ArrayList<>();
        traces.add(new Trace(call.range(), definition, -1, call));
        final List<Emission> emissions = new ArrayList<>();
        final Map<String, Integer> parameters = new HashMap<>();
        final Map<Integer, List<Emission>> expanded = new HashMap<>();
        for (int index = 0; index < definition.parameters().size(); index++) {
            parameters.put(definition.parameters().get(index).spelling(), index);
        }
        for (final var replacement : definition.tokens()) {
            final var parameter = replacement.identifier() ? parameters.get(replacement.spelling()) : null;
            if (parameter == null) {
                final var nested = replacement.identifier() ? macros.get(replacement.spelling()) : null;
                if (nested != null && !nested.functionLike()) {
                    CppPreprocessor.rescan(nested, replacement.range(), macros, Set.of(definition.name()), traces,
                        emissions, 0, -1, null);
                } else {
                    emissions.add(new Emission(0, replacement, -1, true, null));
                }
            } else {
                // Prescan only used arguments, once each. The parser receives new tokens for every use.
                if (!expanded.containsKey(parameter)) {
                    final var argument = prescan(call, raw, macros, traces, parameter);
                    if (argument == null) {
                        return null;
                    }
                    expanded.put(parameter, argument);
                }
                emissions.addAll(expanded.get(parameter));
            }
        }
        return hasFunctionInvocation(emissions, macros) ? null
            : CppPreprocessor.materialize(call.range(), traces, emissions);
    }

    private static List<Emission> prescan(final MacroArguments.Call call, final List<PreprocessingLexer.Token> raw,
                                         final Map<String, MacroDefinition> macros, final List<Trace> traces,
                                         final int argument) {
        final var range = call.arguments().get(argument);
        final List<Emission> expanded = new ArrayList<>();
        for (int index = firstAt(raw, range.begin().offset()); index < raw.size(); index++) {
            final var token = raw.get(index);
            if (token.fragment().end().offset() > range.end().offset()) {
                break;
            }
            final boolean identifier = token.kind() == PreprocessingLexer.Kind.IDENTIFIER;
            final var nested = identifier ? macros.get(token.spelling()) : null;
            if (nested == null || nested.functionLike()) {
                expanded.add(new Emission(0, new MacroToken(token.spelling(), token.separated(), token.fragment(),
                    identifier), argument, false, call));
            } else {
                CppPreprocessor.rescan(nested, token.fragment(), macros, Set.of(), traces, expanded, 0, argument, call);
            }
        }
        return hasFunctionInvocation(expanded, macros) ? null : expanded;
    }

    private static int firstAt(final List<PreprocessingLexer.Token> raw, final int offset) {
        // A used argument's physical range excludes the outer separators. Start directly at its first token.
        int low = 0;
        int high = raw.size();
        while (low < high) {
            final int middle = low + (high - low) / 2;
            if (raw.get(middle).fragment().begin().offset() < offset) {
                low = middle + 1;
            } else {
                high = middle;
            }
        }
        return low;
    }

    private static boolean hasFunctionInvocation(final List<Emission> tokens, final Map<String, MacroDefinition> macros) {
        // Leave unsupported nested invocations pending rather than presenting them as evaluated C++ calls.
        for (int index = 0; index + 1 < tokens.size(); index++) {
            final var token = tokens.get(index).written();
            final var nested = token.identifier() ? macros.get(token.spelling()) : null;
            if (nested != null && nested.functionLike() && tokens.get(index + 1).written().spelling().equals("(")) {
                return true;
            }
        }
        return false;
    }
}
