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
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Rescans a bounded stream of generated replacement tokens. */
final class GeneratedOperatorRescan {
    private GeneratedOperatorRescan() {
    }

    static List<Emission> expand(final List<Emission> replacement, final Fragment range,
                                 final Map<String, MacroDefinition> macros, final List<Trace> traces) {
        return scan(replacement.stream().map(token ->
            new Pending(token, Active.ancestry(token.trace(), traces))).toList(), range, macros, traces);
    }

    static List<Emission> expandArgument(final Emission input, final Fragment range,
                                         final Map<String, MacroDefinition> macros, final List<Trace> traces) {
        // The physical call is a provenance parent, not an active replacement during its argument prescan.
        return scan(List.of(new Pending(input, null)), range, macros, traces);
    }

    private static List<Emission> scan(final List<Pending> replacement, final Fragment range,
                                       final Map<String, MacroDefinition> macros, final List<Trace> traces) {
        final var work = new ArrayDeque<Scan>();
        final var root = new Scan(replacement, ignored -> { });
        work.push(root);
        while (!work.isEmpty()) {
            final var scan = work.peek();
            if (scan.continuation != null) {
                final var invocation = scan.continuation;
                scan.continuation = null;
                schedule(work, invocation);
                continue;
            }
            if (scan.pending.isEmpty()) {
                work.pop();
                scan.complete.accept(scan.output);
                continue;
            }
            final var next = scan.pending.removeFirst();
            final var trigger = next.token();
            final var definition = trigger.identifier() ? macros.get(trigger.spelling()) : null;
            if (trigger.unavailable() || definition == null) {
                scan.output.add(trigger);
                continue;
            }
            if (!definition.functionLike()) {
                if (next.active() != null && next.active().contains(definition.name())) {
                    scan.output.add(trigger.suppress(definition.name()));
                } else {
                    final var active = new Active(definition.name(), next.active());
                    push(scan, CppPreprocessor.objectReplacement(definition, trigger, range, macros, traces), active,
                        trigger.separated());
                }
                continue;
            }
            if (scan.pending.isEmpty() || !scan.pending.peekFirst().token().spelling().equals("(")) {
                scan.output.add(trigger);
                continue;
            }
            if (next.active() != null && next.active().contains(definition.name())) {
                scan.output.add(trigger.suppress(definition.name()));
                continue;
            }
            final boolean plain = definition.tokens().stream().noneMatch(item ->
                MacroSubstitution.hash(item.spelling()) || TokenPaste.operator(item.spelling()));
            // Mixed raw/normal uses still need independent argument views.
            if (!plain && !rawOperandsOnly(definition)) {
                return null;
            }
            final var arguments = collect(scan.pending, definition);
            final var call = new MacroArguments.Call(range, definition,
                java.util.Collections.nCopies(arguments.size(), range), null, -1, null, arguments);
            final int trace = traces.size();
            traces.add(new Trace(trigger.written().range(), definition, trigger.trace(), call));
            final var active = new Active(definition.name(), next.active());
            if (plain) {
                // Prescan only this argument's input tokens. Explicit frames keep nested generated calls off
                // the Java stack, and no argument can see the next token in the enclosing scan.
                final var invocation = new Plain(scan, definition, call, trace, next.active(), active, trigger.separated());
                schedule(work, invocation);
            } else {
                push(scan, rawReplacement(definition, call, trace, arguments), active, trigger.separated());
            }
        }
        return root.output;
    }

    private static void schedule(final ArrayDeque<Scan> work, final Plain invocation) {
        while (invocation.index < invocation.call.generated().size()) {
            final int argument = invocation.index++;
            if (!invocation.used[argument]) {
                continue;
            }
            final var input = bind(invocation.call.generated().get(argument), argument, invocation.trace, invocation.call);
            invocation.parent.continuation = invocation;
            work.push(new Scan(input.stream().map(token -> new Pending(token, invocation.before)).toList(),
                result -> invocation.expanded.set(argument, result)));
            return;
        }
        final List<Emission> replacement = new ArrayList<>();
        for (final var token : invocation.definition.tokens()) {
            final int argument = token.identifier() ? parameter(invocation.definition, token.spelling()) : -1;
            if (argument < 0) {
                replacement.add(new Emission(invocation.trace, token, -1, true, null));
            } else {
                final int first = replacement.size();
                replacement.addAll(invocation.expanded.get(argument));
                MacroSubstitution.inheritGap(replacement, first, token.separated());
            }
        }
        push(invocation.parent, replacement, invocation.active, invocation.separated);
    }

    private static void push(final Scan scan, final List<Emission> tokens, final Active active, final boolean gap) {
        for (int index = tokens.size() - 1; index >= 0; index--) {
            final var token = tokens.get(index);
            scan.pending.addFirst(new Pending(index == 0 ? token.withSeparation(gap) : token, active));
        }
    }

    private static List<Emission> bind(final List<Emission> actual, final int argument, final int trace,
                                       final MacroArguments.Call call) {
        return actual.stream().map(source -> new Emission(trace, source.written(), argument,
            source.definitionToken(), call, source.unavailable(), source.generated(), source.separated(),
            List.of(source), source.identifier())).toList();
    }

    private static List<Emission> rawReplacement(final MacroDefinition definition, final MacroArguments.Call call,
                                                 final int trace, final List<List<Emission>> arguments) {
        final List<TokenPaste.Piece> pieces = new ArrayList<>();
        for (int item = 0; item < definition.tokens().size(); item++) {
            final var token = definition.tokens().get(item);
            final int operand = token.identifier() ? parameter(definition, token.spelling()) : -1;
            if (MacroSubstitution.hash(token.spelling())) {
                final int argument = parameter(definition, definition.tokens().get(++item).spelling());
                pieces.add(new TokenPaste.Piece(new Emission(trace, token, argument, true, call, false,
                    spell(arguments.get(argument), true)), false));
            } else if (operand >= 0) {
                final var actual = bind(arguments.get(operand), operand, trace, call);
                for (int offset = 0; offset < actual.size(); offset++) {
                    final var source = actual.get(offset);
                    pieces.add(new TokenPaste.Piece(offset == 0 ? source.withSeparation(token.separated()) : source, false));
                }
                if (actual.isEmpty()) {
                    pieces.add(new TokenPaste.Piece(null, false));
                }
            } else {
                pieces.add(new TokenPaste.Piece(new Emission(trace, token, -1, true, null), TokenPaste.operator(token.spelling())));
            }
        }
        return TokenPaste.reduce(pieces);
    }

    private static final class Scan {
        private final ArrayDeque<Pending> pending;
        private final List<Emission> output = new ArrayList<>();
        private final Consumer<List<Emission>> complete;
        private Plain continuation;

        private Scan(final List<Pending> input, final Consumer<List<Emission>> complete) {
            this.pending = new ArrayDeque<>(input);
            this.complete = complete;
        }
    }

    private static final class Plain {
        private final Scan parent;
        private final MacroDefinition definition;
        private final MacroArguments.Call call;
        private final int trace;
        private final Active before;
        private final Active active;
        private final boolean separated;
        private final boolean[] used;
        private final List<List<Emission>> expanded;
        private int index;

        private Plain(final Scan parent, final MacroDefinition definition, final MacroArguments.Call call,
                      final int trace, final Active before, final Active active, final boolean separated) {
            this.parent = parent;
            this.definition = definition;
            this.call = call;
            this.trace = trace;
            this.before = before;
            this.active = active;
            this.separated = separated;
            this.used = new boolean[definition.parameters().size()];
            this.expanded = new ArrayList<>(java.util.Collections.nCopies(used.length, List.of()));
            for (final var token : definition.tokens()) {
                final int argument = token.identifier() ? parameter(definition, token.spelling()) : -1;
                if (argument >= 0) {
                    used[argument] = true;
                }
            }
        }
    }

    private record Pending(Emission token, Active active) {
    }

    private record Active(String name, Active parent) {
        boolean contains(final String spelling) {
            for (Active item = this; item != null; item = item.parent()) {
                if (item.name().equals(spelling)) {
                    return true;
                }
            }
            return false;
        }

        static Active ancestry(final int trace, final List<Trace> traces) {
            Active result = null;
            for (int index = trace; index >= 0; index = traces.get(index).parent()) {
                result = new Active(traces.get(index).definition().name(), result);
            }
            return result;
        }
    }

    static final class InvalidCall extends RuntimeException {
        private static final long serialVersionUID = 1L;

        private final List<String> parameters;

        private InvalidCall(final String code, final MacroDefinition target, final int actual) {
            super(code);
            parameters = List.of(target.name(), Integer.toString(target.parameters().size()), Integer.toString(actual));
        }

        List<String> parameters() {
            return parameters;
        }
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

    private static List<List<Emission>> collect(final ArrayDeque<Pending> pending, final MacroDefinition definition) {
        final int count = definition.parameters().size();
        pending.removeFirst();
        final List<List<Emission>> arguments = new ArrayList<>();
        List<Emission> current = new ArrayList<>();
        int depth = 0;
        while (!pending.isEmpty()) {
            final var token = pending.removeFirst().token();
            final var spelling = token.spelling();
            if (spelling.equals(")") && depth == 0) {
                if (!current.isEmpty() || count != 0 || !arguments.isEmpty()) {
                    arguments.add(List.copyOf(current));
                }
                if (arguments.size() != count) {
                    throw new InvalidCall("macroArgumentCount", definition, arguments.size());
                }
                if (!validEmptyOperands(definition, arguments)) {
                    throw new InvalidCall("emptyMacroArgument", definition, arguments.size());
                }
                return List.copyOf(arguments);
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
        throw new InvalidCall("unterminatedMacroInvocation", definition, arguments.size());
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
