/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.parser.cpp.CppPreprocessor.Emission;
import com.kniazkov.cpg.parser.cpp.CppPreprocessor.MacroDefinition;
import com.kniazkov.cpg.parser.cpp.CppPreprocessor.MacroToken;
import com.kniazkov.cpg.parser.cpp.CppPreprocessor.Trace;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.StringSource;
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
        return expand(replacement, range, macros, traces, null);
    }

    static List<Emission> expand(final List<Emission> replacement, final Fragment range,
                                 final Map<String, MacroDefinition> macros, final List<Trace> traces,
                                 final PhysicalTail tail) {
        return scan(replacement.stream().map(token ->
            new Pending(token, Active.ancestry(token.trace(), traces))).toList(), range, macros, traces, tail);
    }

    static List<Emission> expandArgument(final Emission input, final Fragment range,
                                         final Map<String, MacroDefinition> macros, final List<Trace> traces,
                                         final PhysicalTail tail) {
        // The physical call is a provenance parent, not an active replacement during its argument prescan.
        return scan(List.of(new Pending(input, null)), range, macros, traces, tail);
    }

    private static List<Emission> scan(final List<Pending> replacement, final Fragment range,
                                       final Map<String, MacroDefinition> macros, final List<Trace> traces,
                                       final PhysicalTail tail) {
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
            final var definition = trigger.identifier() ? CppPreprocessor.lookup(macros, trigger.spelling()) : null;
            if (trigger.unavailable() || definition == null) {
                scan.output.add(trigger);
                continue;
            }
            // Ineligibility belongs to this token occurrence, not just an invocation.
            // A bare function-like name encountered during its own replacement may acquire
            // an opener only after substitution or physical suffix rescan. Do not revive it then.
            if (next.active() != null && next.active().contains(definition.key())) {
                scan.output.add(trigger.suppress(definition.key()));
                continue;
            }
            if (!definition.functionLike()) {
                final var active = new Active(definition.key(), next.active());
                push(scan, CppPreprocessor.objectReplacement(definition, trigger, range, macros, traces), active,
                    trigger.separated());
                continue;
            }
            // Only the root of this scan may read its supplied physical continuation.
            // Generated argument prescans never borrow tokens from the enclosing invocation.
            final var following = scan == root ? tail : null;
            if (scan.pending.isEmpty() || !scan.pending.peekFirst().token().spelling().equals("(")) {
                scan.output.add(trigger);
                continue;
            }
            final var collected = collect(scan.pending, definition, following);
            final var callRange = following == null ? range : following.range(range);
            final var argumentRanges = collected.closing() == null
                ? java.util.Collections.nCopies(collected.arguments().size(), callRange)
                : collected.ranges();
            final var call = new MacroArguments.Call(callRange, definition,
                argumentRanges, collected.closing(), -1, null, collected.arguments(), trigger.spelling());
            final int trace = traces.size();
            traces.add(new Trace(trigger.written().range(), definition, trigger.trace(), call));
            final var active = new Active(definition.key(), next.active());
            // Prescan only ordinary uses in independent frames. Raw operands retain the input
            // tokens of this invocation, which may already have been expanded by an outer macro.
            final var invocation = new Invocation(scan, definition, call, trace, next.active(), active,
                trigger.separated());
            schedule(work, invocation);
        }
        return root.output;
    }

    private static void schedule(final ArrayDeque<Scan> work, final Invocation invocation) {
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
        push(invocation.parent, replacement(invocation), invocation.active, invocation.separated);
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

    private static List<Emission> replacement(final Invocation invocation) {
        final var definition = invocation.definition;
        final List<TokenPaste.Piece> pieces = new ArrayList<>();
        for (int item = 0; item < definition.tokens().size(); item++) {
            final var token = definition.tokens().get(item);
            final int operand = token.identifier() ? parameter(definition, token.spelling()) : -1;
            if (MacroSubstitution.hash(token.spelling())) {
                final int argument = parameter(definition, definition.tokens().get(++item).spelling());
                pieces.add(new TokenPaste.Piece(new Emission(invocation.trace, token, argument, true,
                    invocation.call, false, stringize(invocation.call.generated().get(argument))), false));
            } else if (operand >= 0) {
                final boolean rawOperand = TokenPaste.adjacent(definition.tokens(), item);
                final var actual = rawOperand
                    ? bind(invocation.call.generated().get(operand), operand, invocation.trace, invocation.call)
                    : invocation.expanded.get(operand);
                for (int offset = 0; offset < actual.size(); offset++) {
                    final var source = actual.get(offset);
                    pieces.add(new TokenPaste.Piece(offset == 0 ? source.withSeparation(token.separated()) : source, false));
                }
                // An empty ordinary argument disappears; only a paste operand needs a placemarker.
                if (rawOperand && actual.isEmpty()) {
                    pieces.add(new TokenPaste.Piece(null, false));
                }
            } else {
                pieces.add(new TokenPaste.Piece(new Emission(invocation.trace, token, -1, true, null),
                    TokenPaste.operator(token.spelling())));
            }
        }
        return TokenPaste.reduce(pieces);
    }

    private static final class Scan {
        private final ArrayDeque<Pending> pending;
        private final List<Emission> output = new ArrayList<>();
        private final Consumer<List<Emission>> complete;
        private Invocation continuation;

        private Scan(final List<Pending> input, final Consumer<List<Emission>> complete) {
            this.pending = new ArrayDeque<>(input);
            this.complete = complete;
        }
    }

    private static final class Invocation {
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

        private Invocation(final Scan parent, final MacroDefinition definition, final MacroArguments.Call call,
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
            for (int index = 0; index < definition.tokens().size(); index++) {
                final var token = definition.tokens().get(index);
                final int argument = token.identifier() ? parameter(definition, token.spelling()) : -1;
                if (MacroSubstitution.hash(token.spelling())) {
                    index++;
                } else if (argument >= 0 && !TokenPaste.adjacent(definition.tokens(), index)) {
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
                result = new Active(traces.get(index).definition().key(), result);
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

    private static int parameter(final MacroDefinition definition, final String spelling) {
        for (int index = 0; index < definition.parameters().size(); index++) {
            if (definition.parameters().get(index).key().equals(CppIdentifier.key(spelling))) {
                return index;
            }
        }
        return -1;
    }

    private static Collected collect(final ArrayDeque<Pending> pending, final MacroDefinition definition,
                                     final PhysicalTail tail) {
        final int count = definition.parameters().size();
        final int start = tail == null ? -1 : tail.next();
        // A generated opener may have no closer in the replacement. Consume physical input
        // only until the matching closer, not the rest of the enclosing source.
        pending.removeFirst();
        final List<List<Emission>> arguments = new ArrayList<>();
        final List<Fragment> ranges = new ArrayList<>();
        List<Emission> current = new ArrayList<>();
        boolean physical = true;
        int depth = 0;
        int boundary = -1;
        while (!pending.isEmpty() || tail != null && tail.available()) {
            final boolean written = pending.isEmpty();
            if (written && boundary < 0 && tail.recoveryBoundary()) {
                boundary = tail.next();
            }
            final var token = written ? tail.take() : pending.removeFirst().token();
            final var spelling = token.spelling();
            if (spelling.equals(")") && depth == 0) {
                if (!current.isEmpty() || count != 0 || !arguments.isEmpty()) {
                    arguments.add(List.copyOf(current));
                    ranges.add(physicalRange(current, physical, token, written));
                }
                if (arguments.size() != count) {
                    throw new InvalidCall("macroArgumentCount", definition, arguments.size());
                }
                if (!validEmptyOperands(definition, arguments)) {
                    throw new InvalidCall("emptyMacroArgument", definition, arguments.size());
                }
                return new Collected(List.copyOf(arguments), java.util.Collections.unmodifiableList(ranges),
                    written ? token.written().range() : null);
            }
            if (spelling.equals(",") && depth == 0) {
                arguments.add(List.copyOf(current));
                ranges.add(physicalRange(current, physical, token, written));
                current = new ArrayList<>();
                physical = true;
            } else {
                if (spelling.equals("(")) {
                    depth++;
                } else if (spelling.equals(")")) {
                    depth--;
                }
                current.add(token);
                physical &= written;
            }
        }
        if (tail != null && tail.next() > start) {
            // Semicolons and braces are legal tokens of a *closed* macro invocation.
            // Use the first such token only after failed lookahead, to recover following C++.
            tail.recover(start, boundary);
        }
        throw new InvalidCall("unterminatedMacroInvocation", definition, arguments.size());
    }

    private static Fragment physicalRange(final List<Emission> tokens, final boolean physical,
                                          final Emission delimiter, final boolean written) {
        if (!physical) {
            return null;
        }
        if (tokens.isEmpty()) {
            return written ? ((StringSource) delimiter.written().range().source()).fragment(
                delimiter.written().range().begin().offset(), delimiter.written().range().begin().offset()) : null;
        }
        final var first = tokens.getFirst().written().range();
        final var last = tokens.getLast().written().range();
        return ((StringSource) first.source()).fragment(first.begin().offset(), last.end().offset());
    }

    private record Collected(List<List<Emission>> arguments, List<Fragment> ranges, Fragment closing) {
    }

    /** A demand-driven cursor, limited to one physical input region. */
    static final class PhysicalTail {
        private final List<PreprocessingLexer.Token> raw;
        private final int limit;
        private final int trace;
        private final int argument;
        private final MacroArguments.Call owner;
        private int initial;
        private int next;

        PhysicalTail(final PreprocessingLexer.Scan input, final int next) {
            this(input.tokens(), next, input.tokens().size(), -1, -1, null);
        }

        // For a written outer argument, keep both the exclusive token bound and the
        // owning argument. Borrowed tokens must retain that origin in nested calls.
        PhysicalTail(final List<PreprocessingLexer.Token> raw, final int next, final int limit,
                     final int trace, final int argument, final MacroArguments.Call owner) {
            this.raw = raw;
            this.limit = limit;
            this.trace = trace;
            this.argument = argument;
            this.owner = owner;
            reset(next);
        }

        void reset(final int value) {
            initial = value;
            next = value;
        }

        int next() {
            return next;
        }

        boolean available() {
            if (next >= limit) {
                return false;
            }
            final var token = raw.get(next);
            return token.kind() != PreprocessingLexer.Kind.EOF && !MacroArguments.directive(token);
        }

        boolean recoveryBoundary() {
            final var token = raw.get(next);
            return token.kind() == PreprocessingLexer.Kind.PUNCTUATOR
                && (token.spelling().equals(";") || token.spelling().equals("}"));
        }

        Emission take() {
            final var token = raw.get(next++);
            return new Emission(trace, new MacroToken(token.spelling(), token.separated(),
                token.fragment(), token.kind() == PreprocessingLexer.Kind.IDENTIFIER), argument, false, owner);
        }

        void recover(final int start, final int boundary) {
            // Successful invocations may span lines. Failed lookahead should not claim
            // a later declaration just because its semicolon was the first recovery token.
            final int line = raw.get(start - 1).logicalLine();
            final int limit = boundary >= 0 ? boundary : next;
            next = start;
            while (next < limit && available() && raw.get(next).logicalLine() == line) {
                next++;
            }
        }

        Fragment range(final Fragment anchor) {
            return next == initial ? anchor : ((StringSource) anchor.source()).fragment(
                anchor.begin().offset(), raw.get(next - 1).fragment().end().offset());
        }
    }

    private static boolean validEmptyOperands(final MacroDefinition definition, final List<List<Emission>> arguments) {
        for (int index = 0; index < arguments.size(); index++) {
            if (arguments.get(index).isEmpty()) {
                final var parameter = definition.parameters().get(index).key();
                boolean pasted = false;
                for (int token = 0; token < definition.tokens().size(); token++) {
                    final var item = definition.tokens().get(token);
                    if (item.identifier() && parameter.equals(item.key())) {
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

    private static String stringize(final List<Emission> argument) {
        final var result = new MacroStringization();
        for (final var piece : argument) {
            final var spelling = piece.spelling();
            final boolean literal = spelling.startsWith("\"") || spelling.startsWith("L\"")
                || spelling.startsWith("'") || spelling.startsWith("L'");
            result.append(spelling, piece.separated(), literal);
        }
        return result.finish();
    }

    /** Retains raw argument spelling for the graph, independently of the # operator. */
    static String spell(final List<Emission> argument) {
        final var text = new StringBuilder();
        for (int index = 0; index < argument.size(); index++) {
            final var piece = argument.get(index);
            if (index > 0 && piece.separated()) {
                text.append(' ');
            }
            text.append(piece.spelling());
        }
        return text.toString();
    }
}
