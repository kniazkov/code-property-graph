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
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Recognizes and records directives in one translation unit; does not execute them. */
public final class CppPreprocessor {
    private static final Set<String> DEFERRED = Set.of(
        "if", "ifdef", "ifndef", "elif", "else", "endif", "include", "define", "undef", "line");

    private CppPreprocessor() {
    }

    /** Processes one source without retaining state between translation units. */
    public static Result scan(final StringSource source) {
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
            final boolean invalid = gap < whitespace.size() && whitespace.get(gap).begin().offset() < range.end().offset();
            final Outcome outcome;
            Diagnostic diagnostic = null;
            String pragmaName = null;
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
        return new Result(occurrences, reports);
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
    public record Result(List<DirectiveOccurrence> occurrences, List<Report> reports) {
        public Result {
            occurrences = List.copyOf(occurrences);
            reports = List.copyOf(reports);
        }

        /** Lexes untouched source around the recorded ranges. */
        public CppLexer.Result lexRemaining(final StringSource source) {
            return CppLexer.lex(source, occurrences.stream().map(DirectiveOccurrence::range).toList());
        }
    }
}
