/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.cpp.DirectiveOccurrence;
import com.kniazkov.cpg.tree.cpp.DirectiveOccurrence.Outcome;
import com.kniazkov.cpg.tree.cpp.InactiveCode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Processes supported directives for one translation unit without macro expansion. */
public final class CppPreprocessor {
    private static final Set<String> DEFERRED = Set.of(
        "include", "define", "undef", "line");

    private CppPreprocessor() {
    }

    /** Processes one source without retaining state between translation units. */
    public static Result scan(final StringSource source) {
        return scan(source, tokens -> tokens.equals(List.of("0")) ? Optional.of(false)
            : tokens.equals(List.of("1")) ? Optional.of(true) : Optional.empty());
    }

    /** Classifies an eligible condition, or returns empty if this evaluator does not recognize it. */
    @FunctionalInterface
    public interface ConditionEvaluator {
        Optional<Boolean> evaluate(List<String> tokens);
    }

    /** Processes one source with a caller-supplied condition evaluator. */
    public static Result scan(final StringSource source, final ConditionEvaluator evaluator) {
        final var groups = new ConditionalGroups(source, evaluator);
        final var input = PreprocessingLexer.scan(source);
        final var tokens = input.tokens();
        final var whitespace = input.forbiddenWhitespace();
        final List<DirectiveOccurrence> occurrences = new ArrayList<>();
        final List<Report> reports = new ArrayList<>();
        int gap = 0;
        for (int index = 0; index < tokens.size() - 1; index++) {
            final var hash = tokens.get(index);
            if (!hash.lineStart() || hash.kind() != PreprocessingLexer.Kind.PUNCTUATOR
                || !(hash.spelling().equals("#") || hash.spelling().equals("%:"))) {
                continue;
            }
            final var following = tokens.get(index + 1);
            // Use the untranslated directive name spelling after phase three; no macro lookup.
            final String name = following.kind() == PreprocessingLexer.Kind.EOF
                || following.logicalLine() != hash.logicalLine() ? "" : following.spelling();
            final Fragment range = source.fragment(hash.fragment().begin().offset(),
                input.lineEnds().get(hash.logicalLine()));
            while (gap < whitespace.size() && whitespace.get(gap).begin().offset() < hash.fragment().end().offset()) {
                gap++;
            }
            final boolean structural = ConditionalGroups.structural(name);
            if (!structural && !groups.active()) {
                continue;
            }
            final boolean invalid = gap < whitespace.size() && whitespace.get(gap).begin().offset() < range.end().offset();
            final Outcome outcome;
            Diagnostic diagnostic = null;
            String pragmaName = null;
            if (structural) {
                final boolean inspectWhitespace = groups.active();
                final var occurrence = new DirectiveOccurrence(range, name,
                    name.equals("ifdef") || name.equals("ifndef") ? Outcome.DEFERRED : Outcome.CONDITIONAL);
                final var operands = operandTokens(tokens, index + 2, hash.logicalLine());
                final String fault = groups.transition(occurrence, message(tokens, index + 2, hash.logicalLine()), operands);
                // A malformed boundary still updates a recoverable stack, e.g. "endif extra" closes the group.
                occurrences.add(occurrence);
                if (fault != null) {
                    reports.add(new Report(occurrence, report(range, Diagnostic.Severity.ERROR,
                        "preprocessing." + fault, List.of(name))));
                } else if (inspectWhitespace && invalid) {
                    reports.add(new Report(occurrence, report(whitespace.get(gap), Diagnostic.Severity.ERROR,
                        "preprocessing.invalidDirectiveWhitespace", List.of())));
                }
                continue;
            }
            if (invalid) {
                outcome = Outcome.INVALID_WHITESPACE;
                diagnostic = report(whitespace.get(gap), Diagnostic.Severity.ERROR,
                    "preprocessing.invalidDirectiveWhitespace", List.of());
            } else if (name.isEmpty()) {
                outcome = Outcome.NO_EFFECT;
            } else if (name.equals("error") || name.equals("warning")) {
                final boolean error = name.equals("error");
                outcome = error ? Outcome.REPORTED_ERROR : Outcome.REPORTED_WARNING;
                final String message = message(tokens, index + 2, hash.logicalLine());
                diagnostic = report(range, error ? Diagnostic.Severity.ERROR : Diagnostic.Severity.WARNING,
                    error ? "preprocessing.errorDirective" : "preprocessing.warningDirective", List.of(message));
            } else if (name.equals("pragma")) {
                outcome = Outcome.IGNORED_PRAGMA;
                final var operand = tokens.get(index + 2);
                pragmaName = operand.kind() != PreprocessingLexer.Kind.EOF && operand.logicalLine() == hash.logicalLine()
                    ? operand.spelling() : "";
            } else if (DEFERRED.contains(name)) {
                outcome = Outcome.DEFERRED;
            } else {
                outcome = Outcome.UNSUPPORTED_DIRECTIVE;
                diagnostic = report(following.fragment(), Diagnostic.Severity.ERROR,
                    "preprocessing.unsupportedDirective", List.of(name));
            }
            final var occurrence = new DirectiveOccurrence(range, name, outcome, pragmaName);
            occurrences.add(occurrence);
            if (diagnostic != null) {
                reports.add(new Report(occurrence, diagnostic));
            }
        }
        for (final var opener : groups.finish()) {
            reports.add(new Report(opener, report(opener.range(), Diagnostic.Severity.ERROR,
                "preprocessing.unclosedConditional", List.of(opener.name()))));
        }
        return new Result(occurrences, reports, groups.inactive());
    }

    private static List<String> operandTokens(final List<PreprocessingLexer.Token> tokens, final int start,
                                              final int line) {
        final List<String> spellings = new ArrayList<>();
        for (int index = start; index < tokens.size(); index++) {
            final var token = tokens.get(index);
            if (token.kind() == PreprocessingLexer.Kind.EOF || token.logicalLine() != line) {
                break;
            }
            spellings.add(token.spelling());
        }
        return List.copyOf(spellings);
    }

    private static String message(final List<PreprocessingLexer.Token> tokens, final int start, final int line) {
        final var text = new StringBuilder();
        for (int index = start; index < tokens.size(); index++) {
            final var token = tokens.get(index);
            if (token.kind() == PreprocessingLexer.Kind.EOF || token.logicalLine() != line) {
                break;
            }
            if (!text.isEmpty() && token.separated()) {
                text.append(' ');
            }
            // Normalize token gaps, never characters inside a spelling or macro-expand an identifier.
            text.append(token.spelling());
        }
        return text.toString();
    }

    private static Diagnostic report(final Fragment range, final Diagnostic.Severity severity,
                                     final String code, final List<String> args) {
        return new Diagnostic(range, Diagnostic.Phase.PREPROCESSING, severity, code, args);
    }

    /** A diagnostic anchored to the directive that emitted it. */
    public record Report(DirectiveOccurrence occurrence, Diagnostic diagnostic) {
    }

    /** The occurrences and errors belonging to a single translation unit. */
    public record Result(List<DirectiveOccurrence> occurrences, List<Report> reports, List<InactiveCode> inactive) {
        public Result {
            occurrences = List.copyOf(occurrences);
            reports = List.copyOf(reports);
            inactive = List.copyOf(inactive);
        }

        /** Lexes untouched source around the recorded ranges. */
        public CppLexer.Result lexRemaining(final StringSource source) {
            final List<Fragment> skipped = new ArrayList<>();
            occurrences.forEach(item -> skipped.add(item.range()));
            inactive.forEach(item -> skipped.add(item.range()));
            skipped.sort(Comparator.comparingInt(item -> item.begin().offset()));
            return CppLexer.lex(source, skipped);
        }
    }
}
