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
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Processes supported directives for one translation unit without macro expansion. */
public final class CppPreprocessor {
    private static final Set<String> DEFERRED = Set.of(
        "include", "line");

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
        // Lifetime is the scan, not a C++ block or the Parser instance.
        final Map<String, MacroDefinition> macros = new LinkedHashMap<>();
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
            String macroName = null;
            String replacement = null;
            if (structural) {
                final boolean inspectWhitespace = groups.active();
                final boolean definedness = name.equals("ifdef") || name.equals("ifndef");
                final var operands = operandTokens(tokens, index + 2, hash.logicalLine());
                final boolean validOperand = operands.size() == 1
                    && tokens.get(index + 2).kind() == PreprocessingLexer.Kind.IDENTIFIER;
                final boolean malformed = inspectWhitespace && definedness && !validOperand;
                // Do not consult the table for skipped groups or negate a malformed #ifndef operand.
                final boolean selected = inspectWhitespace && definedness && validOperand && !invalid
                    && (isDefined(macros, operands.getFirst()) == name.equals("ifdef"));
                final var occurrence = new DirectiveOccurrence(range, name,
                    malformed ? Outcome.INVALID_CONDITION : Outcome.CONDITIONAL);
                final String fault = groups.transition(
                    occurrence, message(tokens, index + 2, hash.logicalLine()), operands, selected);
                // A malformed boundary still updates a recoverable stack, e.g. "endif extra" closes the group.
                occurrences.add(occurrence);
                if (malformed) {
                    reports.add(new Report(occurrence, report(range, Diagnostic.Severity.ERROR,
                        "preprocessing.invalidCondition", List.of(name))));
                } else if (fault != null) {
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
            } else if (name.equals("define") || name.equals("undef")) {
                final var operand = tokens.get(index + 2);
                final boolean validName = operand.logicalLine() == hash.logicalLine()
                    && operand.kind() == PreprocessingLexer.Kind.IDENTIFIER;
                final var rest = validName ? replacementTokens(tokens, index + 3, hash.logicalLine()) : List.<MacroToken>of();
                if (!validName || name.equals("undef") && !rest.isEmpty()) {
                    outcome = Outcome.INVALID_MACRO_DIRECTIVE;
                    diagnostic = report(range, Diagnostic.Severity.ERROR, "preprocessing.invalidMacroDirective", List.of(name));
                } else {
                    macroName = operand.spelling();
                    if (name.equals("undef")) {
                        outcome = macros.remove(macroName) == null ? Outcome.NO_EFFECT : Outcome.MACRO_UNDEFINED;
                    } else if (!rest.isEmpty() && rest.getFirst().spelling().equals("(")
                        && !tokens.get(index + 3).separated()) {
                        // The function-like form belongs to a later phase; do not register it as object-like.
                        outcome = Outcome.DEFERRED;
                    } else if (!rest.isEmpty() && !tokens.get(index + 3).separated()) {
                        outcome = Outcome.INVALID_MACRO_DIRECTIVE;
                        diagnostic = report(range, Diagnostic.Severity.ERROR,
                            "preprocessing.invalidMacroDirective", List.of(name));
                    } else {
                        final var previous = macros.get(macroName);
                        if (previous != null && !sameReplacement(previous.tokens(), rest)) {
                            outcome = Outcome.INVALID_MACRO_DIRECTIVE;
                            diagnostic = report(range, Diagnostic.Severity.ERROR,
                                "preprocessing.macroRedefinition", List.of(macroName));
                        } else {
                            outcome = Outcome.MACRO_DEFINED;
                            replacement = message(tokens, index + 3, hash.logicalLine());
                            macros.putIfAbsent(macroName, new MacroDefinition(range, rest));
                        }
                    }
                }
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
            final var occurrence = new DirectiveOccurrence(range, name, outcome, pragmaName, macroName, replacement);
            occurrences.add(occurrence);
            if (diagnostic != null) {
                reports.add(new Report(occurrence, diagnostic));
            }
        }
        for (final var opener : groups.finish()) {
            reports.add(new Report(opener, report(opener.range(), Diagnostic.Severity.ERROR,
                "preprocessing.unclosedConditional", List.of(opener.name()))));
        }
        return new Result(occurrences, reports, groups.inactive(), macros);
    }

    // Shared membership operation for directive checks and the future defined operator.
    static boolean isDefined(final Map<String, MacroDefinition> macros, final String name) {
        return macros.containsKey(name);
    }

    private static List<MacroToken> replacementTokens(final List<PreprocessingLexer.Token> tokens,
                                                       final int start, final int line) {
        final List<MacroToken> replacement = new ArrayList<>();
        for (int index = start; index < tokens.size(); index++) {
            final var token = tokens.get(index);
            if (token.kind() == PreprocessingLexer.Kind.EOF || token.logicalLine() != line) {
                break;
            }
            replacement.add(new MacroToken(token.spelling(), index != start && token.separated(), token.fragment()));
        }
        return List.copyOf(replacement);
    }

    private static boolean sameReplacement(final List<MacroToken> first, final List<MacroToken> second) {
        if (first.size() != second.size()) {
            return false;
        }
        for (int index = 0; index < first.size(); index++) {
            final var a = first.get(index);
            final var b = second.get(index);
            if (!a.spelling().equals(b.spelling()) || a.separated() != b.separated()) {
                return false;
            }
        }
        return true;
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

    /** A replacement token retains original coordinates and whether an internal gap preceded it. */
    public record MacroToken(String spelling, boolean separated, Fragment range) {
    }

    /** An object-like macro's defining range and ordered replacement tokens. */
    public record MacroDefinition(Fragment range, List<MacroToken> tokens) {
        public MacroDefinition {
            tokens = List.copyOf(tokens);
        }
    }

    /** Scan product, with an immutable snapshot of definitions just before translation-unit EOF. */
    public record Result(List<DirectiveOccurrence> occurrences, List<Report> reports, List<InactiveCode> inactive,
                         Map<String, MacroDefinition> macros) {
        public Result {
            occurrences = List.copyOf(occurrences);
            reports = List.copyOf(reports);
            inactive = List.copyOf(inactive);
            macros = Map.copyOf(macros);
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
