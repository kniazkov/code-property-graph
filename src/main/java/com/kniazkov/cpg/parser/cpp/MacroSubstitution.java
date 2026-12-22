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
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Performs ordinary argument substitution within one collected invocation. */
final class MacroSubstitution {

    private MacroSubstitution() {
    }

    static Expansion expand(final MacroArguments.Call call, final List<PreprocessingLexer.Token> raw,
                            final Map<String, MacroDefinition> macros) {
        final var frames = new ArrayDeque<Frame>();
        final List<Trace> traces = new ArrayList<>();
        final var root = new Frame(call, -1, traces);
        frames.push(root);
        while (!frames.isEmpty()) {
            final var frame = frames.peek();
            if (frame.parameter == frame.call.arguments().size()) {
                final var result = GeneratedOperatorRescan.expand(
                    substitute(frame, raw, macros, traces), frame.call.range(), macros, traces);
                if (result == null) {
                    return null;
                }
                frames.pop();
                if (frames.isEmpty()) {
                    return CppPreprocessor.materialize(call.range(), traces, result);
                }
                final var parent = frames.peek();
                for (final var token : result) {
                    parent.argument().add(token.argument() >= 0 ? token
                        : new Emission(token.trace(), token.written(), parent.parameter, token.definitionToken(), parent.call, token.unavailable(), token.generated(), token.separated(), token.inputs(), token.generatedIdentifier()));
                }
                continue;
            }
            if (frame.cursor < 0) {
                frame.cursor = firstAt(raw, frame.call.arguments().get(frame.parameter).begin().offset());
            }
            final var range = frame.call.arguments().get(frame.parameter);
            if (!frame.used.contains(frame.parameter) || frame.cursor >= raw.size()
                || raw.get(frame.cursor).fragment().end().offset() > range.end().offset()) {
                frame.parameter++;
                frame.cursor = -1;
                continue;
            }
            final var token = raw.get(frame.cursor++);
            final boolean identifier = token.kind() == PreprocessingLexer.Kind.IDENTIFIER;
            final var nested = identifier ? macros.get(token.spelling()) : null;
            if (nested != null && nested.functionLike() && frame.cursor < raw.size()
                && raw.get(frame.cursor).spelling().equals("(")
                && raw.get(frame.cursor).fragment().end().offset() <= range.end().offset()) {
                final var nestedCall = MacroArguments.collectBounded(raw, frame.cursor - 1,
                    firstAt(raw, range.end().offset()), nested);
                if (nestedCall == null || nestedCall.issue() != null) {
                    return null;
                }
                frame.cursor = nestedCall.next();
                frames.push(new Frame(nestedCall, frame.trace, traces));
            } else if (nested != null && !nested.functionLike()) {
                final var argument = frame.argument();
                final int start = argument.size();
                CppPreprocessor.rescan(nested, new Emission(frame.trace,
                    new MacroToken(token.spelling(), token.separated(), token.fragment(), true),
                    frame.parameter, false, frame.call), token.fragment(), macros, Set.of(), traces, argument, frame.trace);
                inheritGap(argument, start, token.separated());
            } else {
                frame.argument().add(new Emission(frame.trace,
                    new MacroToken(token.spelling(), token.separated(), token.fragment(), identifier),
                    frame.parameter, false, frame.call));
            }
        }
        throw new IllegalStateException("Missing root rescan frame");
    }

    private static List<Emission> substitute(final Frame frame, final List<PreprocessingLexer.Token> raw,
                                             final Map<String, MacroDefinition> macros,
                                             final List<Trace> traces) {
        final var definition = frame.call.definition();
        if (TokenPaste.present(definition)) {
            return paste(frame, raw, macros, traces);
        }
        final List<Emission> emissions = new ArrayList<>();
        for (int index = 0; index < definition.tokens().size(); index++) {
            final var replacement = definition.tokens().get(index);
            if (hash(replacement.spelling())) {
                final int argument = frame.parameters.get(definition.tokens().get(++index).spelling());
                emissions.add(new Emission(frame.trace, replacement, argument, true, frame.call, false,
                    stringize(raw, frame.call.arguments().get(argument))));
                continue;
            }
            final var parameter = replacement.identifier() ? frame.parameters.get(replacement.spelling()) : null;
            if (parameter == null) {
                final var nested = replacement.identifier() ? macros.get(replacement.spelling()) : null;
                if (nested != null && !nested.functionLike()) {
                    final int start = emissions.size();
                    CppPreprocessor.rescan(nested, new Emission(frame.trace, replacement, -1, true, null),
                        frame.call.range(), macros, Set.of(definition.name()), traces, emissions, frame.trace);
                    inheritGap(emissions, start, replacement.separated());
                } else {
                    emissions.add(new Emission(frame.trace, replacement, -1, true, null));
                }
            } else {
                final var argument = frame.expanded.getOrDefault(parameter, List.of());
                if (!argument.isEmpty()) {
                    // The use site supplies the boundary gap, not the argument's original leading whitespace.
                    emissions.add(argument.getFirst().withSeparation(replacement.separated()));
                    emissions.addAll(argument.subList(1, argument.size()));
                }
            }
        }
        // A blocked occurrence carries its state when copied into a later replacement.
        return emissions.stream().map(token -> token.suppress(definition.name())).toList();
    }

    private static List<Emission> paste(final Frame frame, final List<PreprocessingLexer.Token> raw,
                                        final Map<String, MacroDefinition> macros, final List<Trace> traces) {
        final var definition = frame.call.definition();
        final List<TokenPaste.Piece> pieces = new ArrayList<>();
        for (int index = 0; index < definition.tokens().size(); index++) {
            final var token = definition.tokens().get(index);
            final var parameter = token.identifier() ? frame.parameters.get(token.spelling()) : null;
            if (hash(token.spelling())) {
                final int number = frame.parameters.get(definition.tokens().get(++index).spelling());
                pieces.add(new TokenPaste.Piece(new Emission(frame.trace, token, number, true, frame.call, false,
                    stringize(raw, frame.call.arguments().get(number))), false));
            } else if (parameter == null) {
                pieces.add(new TokenPaste.Piece(new Emission(frame.trace, token, -1, true, null),
                    TokenPaste.operator(token.spelling())));
            } else if (TokenPaste.adjacent(definition.tokens(), index)) {
                final var range = frame.call.arguments().get(parameter);
                final int first = firstAt(raw, range.begin().offset());
                int cursor = first;
                while (!range.begin().equals(range.end()) && cursor < raw.size()
                    && raw.get(cursor).fragment().end().offset() <= range.end().offset()) {
                    final var original = raw.get(cursor);
                    final var written = new MacroToken(original.spelling(), original.separated(), original.fragment(),
                        original.kind() == PreprocessingLexer.Kind.IDENTIFIER);
                    final var emission = new Emission(frame.trace, written, parameter, false, frame.call);
                    pieces.add(new TokenPaste.Piece(cursor == first ? emission.withSeparation(token.separated()) : emission,
                        false));
                    cursor++;
                }
                if (cursor == first) {
                    pieces.add(new TokenPaste.Piece(null, false));
                }
            } else {
                final var argument = frame.expanded.getOrDefault(parameter, List.of());
                for (int item = 0; item < argument.size(); item++) {
                    final var emission = argument.get(item);
                    pieces.add(new TokenPaste.Piece(item == 0 ? emission.withSeparation(token.separated()) : emission, false));
                }
            }
        }
        final List<Emission> output = new ArrayList<>();
        for (final var token : TokenPaste.reduce(pieces)) {
            final var nested = token.identifier() ? macros.get(token.spelling()) : null;
            if (!token.unavailable() && nested != null && !nested.functionLike() && nested != definition) {
                final List<Emission> replacement = new ArrayList<>();
                CppPreprocessor.rescan(nested, token, frame.call.range(), macros, Set.of(definition.name()), traces,
                    replacement, token.trace());
                inheritGap(replacement, 0, token.separated());
                replacement.forEach(piece -> output.add(piece.carryInputs(token.inputs())));
            } else {
                output.add(token.suppress(definition.name()));
            }
        }
        return output;
    }

    /** A suspended argument prescan, separate from the expansion's provenance ancestry. */
    private static final class Frame {
        private final MacroArguments.Call call;
        private final int trace;
        private final Map<String, Integer> parameters = new HashMap<>();
        private final Map<Integer, List<Emission>> expanded = new HashMap<>();
        private final Set<Integer> used = new java.util.HashSet<>();
        private int parameter;
        private int cursor = -1;

        private Frame(final MacroArguments.Call call, final int parent, final List<Trace> traces) {
            this.call = call;
            this.trace = traces.size();
            traces.add(new Trace(call.range(), call.definition(), parent, call));
            for (int index = 0; index < call.definition().parameters().size(); index++) {
                parameters.put(call.definition().parameters().get(index).spelling(), index);
            }
            for (int index = 0; index < call.definition().tokens().size(); index++) {
                final var token = call.definition().tokens().get(index);
                if (hash(token.spelling())) {
                    // A parameter used only by # must never trigger argument prescan.
                    index++;
                } else if (token.identifier() && parameters.containsKey(token.spelling())
                    && !TokenPaste.adjacent(call.definition().tokens(), index)) {
                    used.add(parameters.get(token.spelling()));
                }
            }
        }

        private List<Emission> argument() {
            return expanded.computeIfAbsent(parameter, ignored -> new ArrayList<>());
        }
    }

    static void inheritGap(final List<Emission> output, final int start, final boolean separated) {
        if (start < output.size()) {
            output.set(start, output.get(start).withSeparation(separated));
        }
    }

    static boolean hash(final String spelling) {
        return spelling.equals("#") || spelling.equals("%:");
    }

    private static String stringize(final List<PreprocessingLexer.Token> raw, final com.kniazkov.cpg.tree.Fragment range) {
        final int first = firstAt(raw, range.begin().offset());
        final var spelling = new StringBuilder("\"");
        for (int index = first; index < raw.size(); index++) {
            final var token = raw.get(index);
            if (token.fragment().end().offset() > range.end().offset()) {
                break;
            }
            if (index > first && token.separated()) {
                spelling.append(' ');
            }
            for (int offset = 0; offset < token.spelling().length(); offset++) {
                final char unit = token.spelling().charAt(offset);
                if (token.kind() == PreprocessingLexer.Kind.LITERAL && (unit == '"' || unit == '\\')) {
                    spelling.append('\\');
                }
                spelling.append(unit);
            }
        }
        return spelling.append('"').toString();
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

}
