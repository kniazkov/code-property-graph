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
    private static final Set<String> KNOWN = Set.of(
        "if", "ifdef", "ifndef", "elif", "else", "endif", "include", "define", "undef", "line", "error", "pragma");

    private CppPreprocessor() {
    }

    /** Processes one source without retaining state between translation units. */
    public static Result scan(final StringSource source) {
        final var input = PreprocessingLexer.scan(source);
        final var tokens = input.tokens();
        final var whitespace = input.forbiddenWhitespace();
        final List<DirectiveOccurrence> occurrences = new ArrayList<>();
        final List<Diagnostic> diagnostics = new ArrayList<>();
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
            if (invalid) {
                outcome = Outcome.INVALID_WHITESPACE;
                diagnostics.add(error(whitespace.get(gap), "preprocessing.invalidDirectiveWhitespace", List.of()));
            } else if (name.isEmpty()) {
                outcome = Outcome.NO_EFFECT;
            } else if (KNOWN.contains(name)) {
                outcome = Outcome.DEFERRED;
            } else {
                outcome = Outcome.UNSUPPORTED_DIRECTIVE;
                diagnostics.add(error(following.fragment(), "preprocessing.unsupportedDirective", List.of(name)));
            }
            occurrences.add(new DirectiveOccurrence(range, name, outcome));
        }
        return new Result(occurrences, diagnostics);
    }

    private static Diagnostic error(final Fragment range, final String code, final List<String> args) {
        return new Diagnostic(range, Diagnostic.Phase.PREPROCESSING, Diagnostic.Severity.ERROR, code, args);
    }

    /** The occurrences and errors belonging to a single translation unit. */
    public record Result(List<DirectiveOccurrence> occurrences, List<Diagnostic> diagnostics) {
        public Result {
            occurrences = List.copyOf(occurrences);
            diagnostics = List.copyOf(diagnostics);
        }

        /** Lexes untouched source around the recorded ranges. */
        public CppLexer.Result lexRemaining(final StringSource source) {
            return CppLexer.lex(source, occurrences.stream().map(DirectiveOccurrence::range).toList());
        }
    }
}
