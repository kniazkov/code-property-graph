/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.parser.cpp.CppPreprocessor.Emission;
import com.kniazkov.cpg.parser.cpp.CppPreprocessor.Expansion;
import com.kniazkov.cpg.parser.cpp.CppPreprocessor.MacroDefinition;
import com.kniazkov.cpg.parser.cpp.CppPreprocessor.Trace;
import com.kniazkov.cpg.tree.StringSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Joins the final emitted token of a replacement with a following physical argument list. */
final class MacroSuffixRescan {
    private MacroSuffixRescan() {
    }

    static Result join(final StringSource source, final PreprocessingLexer.Scan input,
                       final Map<String, MacroDefinition> macros, final Expansion first, final int following,
                       final List<MacroArguments.Call> calls) {
        if (first.emissions().isEmpty() || !input.tokens().get(following).spelling().equals("(")) {
            return new Result(first, following);
        }
        final int start = first.invocation().begin().offset();
        final var traces = new ArrayList<>(first.traces());
        final var output = new ArrayList<>(first.emissions());
        int next = following;
        var range = first.invocation();
        while (!output.isEmpty() && input.tokens().get(next).spelling().equals("(")) {
            final var trigger = output.getLast();
            final var definition = trigger.written().identifier() ? macros.get(trigger.written().spelling()) : null;
            if (definition == null || !definition.functionLike() || active(traces, trigger.trace(), definition)) {
                break;
            }
            // Only the opener and its arguments are original here. The collector still owns physical recovery;
            // its provisional name location (the token just before the opener) must not replace our real origin.
            final var collected = MacroArguments.collect(source, input, next - 1, definition);
            range = source.fragment(start, collected.range().end().offset());
            final var call = new MacroArguments.Call(range, definition, collected.arguments(),
                collected.closing(), collected.next(), collected.issue());
            calls.add(call);
            final var child = call.issue() == null
                ? MacroSubstitution.expand(call, input.tokens().subList(next + 1, call.next() - 1), macros) : null;
            next = call.next();
            output.removeLast();
            if (child == null) {
                final var partial = CppPreprocessor.materialize(range, traces, output);
                final var tokens = new ArrayList<>(partial.tokens());
                tokens.add(call.issue() == null ? new CppToken(CppToken.Kind.MACRO_PENDING, definition.name(), range)
                    : new CppToken(CppToken.Kind.MACRO_ERROR, call.issue(), range));
                return new Result(new Expansion(range, tokens, traces, output), next);
            }
            final int offset = traces.size();
            for (final Trace trace : child.traces()) {
                // Keep the written replacement token as the trigger and the collected source range as its call.
                traces.add(trace.parent() < 0 ? new Trace(trigger.written().range(), trace.definition(), trigger.trace(), call)
                    : new Trace(trace.invocation(), trace.definition(), trace.parent() + offset, trace.call()));
            }
            for (final Emission emission : child.emissions()) {
                output.add(new Emission(emission.trace() + offset, emission.written(), emission.argument(),
                    emission.definitionToken(), emission.call()));
            }
        }
        return new Result(next == following ? first : CppPreprocessor.materialize(range, traces, output), next);
    }

    private static boolean active(final List<Trace> traces, final int current, final MacroDefinition definition) {
        // Direct ancestry catches a name produced by its own active expansion. The general
        // per-token suppression and nested argument rescan are handled separately.
        for (int index = current; index >= 0; index = traces.get(index).parent()) {
            if (traces.get(index).definition() == definition) {
                return true;
            }
        }
        return false;
    }

    record Result(Expansion expansion, int next) {
    }
}
