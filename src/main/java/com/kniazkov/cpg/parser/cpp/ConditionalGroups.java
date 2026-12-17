/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.cpp.DirectiveOccurrence;
import com.kniazkov.cpg.tree.cpp.InactiveCode;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** One source occurrence's conditional stack. It has no effect on other translation units. */
final class ConditionalGroups {
    private final StringSource source;
    private final CppPreprocessor.ConditionEvaluator evaluator;
    private final ArrayDeque<Frame> stack = new ArrayDeque<>();
    private final List<InactiveCode> inactive = new ArrayList<>();

    ConditionalGroups(final StringSource source, final CppPreprocessor.ConditionEvaluator evaluator) {
        this.source = source;
        this.evaluator = evaluator;
    }

    boolean active() {
        return stack.isEmpty() || stack.peek().active;
    }

    static boolean structural(final String name) {
        return switch (name) {
            case "if", "ifdef", "ifndef", "elif", "else", "endif" -> true;
            default -> false;
        };
    }

    String transition(final DirectiveOccurrence directive, final String condition, final List<String> tokens) {
        final String name = directive.name();
        final Fragment range = directive.range();
        final int begin = range.begin().offset();
        final int bodyStart = afterNewline(range.end().offset());
        if (name.equals("if") || name.equals("ifdef") || name.equals("ifndef")) {
            final var frame = new Frame(active(), directive, !name.equals("if"));
            stack.push(frame);
            final boolean ordinaryIf = name.equals("if");
            final String test = ordinaryIf ? condition
                : (name.equals("ifndef") ? "!defined(" : "defined(") + condition + ")";
            // ifdef/ifndef are still deferred; track their nesting rather than pretending to look up a macro.
            return frame.select(test, tokens, bodyStart);
        }
        final Frame frame = stack.peek();
        if (frame == null) {
            return "unexpectedConditional";
        }
        if (name.equals("endif")) {
            closeBranch(frame, begin);
            stack.pop();
            return frame.parentActive && !tokens.isEmpty() ? "conditionalTrailingTokens" : null;
        }
        if (frame.hasElse) {
            return frame.parentActive ? (name.equals("else") ? "duplicateElse" : "elifAfterElse") : null;
        }
        closeBranch(frame, begin);
        if (name.equals("else")) {
            frame.hasElse = true;
            frame.guard = frame.guardBefore();
            frame.bodyStart = bodyStart;
            frame.active = frame.parentActive && (frame.deferred || !frame.selected);
            return frame.parentActive && !tokens.isEmpty() ? "conditionalTrailingTokens" : null;
        }
        return frame.select(condition, tokens, bodyStart);
    }

    List<DirectiveOccurrence> finish() {
        final List<DirectiveOccurrence> unclosed = new ArrayList<>();
        while (!stack.isEmpty()) {
            final Frame frame = stack.pop();
            closeBranch(frame, source.text().length());
            if (frame.parentActive) {
                unclosed.add(frame.opener);
            }
        }
        return unclosed;
    }

    List<InactiveCode> inactive() {
        return List.copyOf(inactive);
    }

    private void closeBranch(final Frame frame, final int end) {
        if (!frame.active && frame.bodyStart <= end) {
            inactive.add(new InactiveCode(source.fragment(frame.bodyStart, end), frame.guard));
        }
    }

    private int afterNewline(int offset) {
        final String text = source.text();
        if (offset < text.length() && text.charAt(offset) == '\r') {
            offset++;
        }
        if (offset < text.length() && text.charAt(offset) == '\n') {
            offset++;
        }
        return offset;
    }

    private final class Frame {
        private final boolean parentActive;
        private final DirectiveOccurrence opener;
        private final boolean deferred;
        private final List<String> previous = new ArrayList<>();
        private boolean selected;
        private boolean hasElse;
        private boolean active;
        private int bodyStart;
        private String guard;

        Frame(final boolean parentActive, final DirectiveOccurrence opener, final boolean deferred) {
            this.parentActive = parentActive;
            this.opener = opener;
            this.deferred = deferred;
        }

        String guardBefore() {
            return String.join(" && ", previous);
        }

        String select(final String condition, final List<String> tokens, final int start) {
            bodyStart = start;
            final String test = condition.isEmpty() ? "<missing>" : condition;
            guard = previous.isEmpty() ? test : guardBefore() + " && (" + test + ")";
            previous.add("!(" + test + ")");
            active = false;
            if (!parentActive || selected) {
                // Do not evaluate skipped conditions, even if unsupported or malformed.
                return null;
            }
            if (deferred) {
                // Leave selection to the macro-aware phase; retain the earlier pass-through behavior.
                active = true;
                return null;
            } else {
                final var result = evaluator.evaluate(tokens);
                if (result.isEmpty()) {
                    return "unsupportedCondition";
                }
                active = result.get();
            }
            selected |= active;
            return null;
        }
    }
}
