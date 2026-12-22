/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.parser.cpp.CppPreprocessor.MacroDefinition;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.StringSource;
import java.util.ArrayList;
import java.util.List;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import com.kniazkov.cpg.tree.cpp.ConditionOperand;

/** Prepares one eligible directive's operand without parsing or evaluating expression structure. */
final class ConditionalTokens {
    private static final Set<String> OPERATORS = Set.of("(", ")", "+", "-", "*", "/", "%", "~", "!",
        "<<", ">>", "<", "<=", ">", ">=", "==", "!=", "&", "^", "|", "&&", "||", "?", ":", ",",
        "not", "compl", "bitand", "bitor", "xor", "and", "or", "not_eq");
    private static final Set<String> RESERVED = Set.of("static_cast", "dynamic_cast", "reinterpret_cast",
        "const_cast", "sizeof", "typeid", "new", "delete", "throw");
    private ConditionalTokens() {
    }

    static Result prepare(final StringSource source, final PreprocessingLexer.Scan input,
                          final int start, final int line, final Map<String, MacroDefinition> macros, final Fragment directive) {
        final List<PreprocessingLexer.Token> raw = new ArrayList<>();
        for (int index = start; index < input.tokens().size(); index++) {
            final var token = input.tokens().get(index);
            if (token.logicalLine() != line || token.kind() == PreprocessingLexer.Kind.EOF) {
                break;
            }
            raw.add(token);
        }
        final Set<String> dependencies = new HashSet<>();
        final List<PreprocessingLexer.Token> normalized = new ArrayList<>();
        for (int index = 0; index < raw.size(); index++) {
            final var token = raw.get(index);
            if (!token.spelling().equals("defined")) {
                normalized.add(token);
                continue;
            }
            final boolean grouped = following(raw, index).equals("(");
            final int operand = index + (grouped ? 2 : 1);
            if (operand >= raw.size() || raw.get(operand).kind() != PreprocessingLexer.Kind.IDENTIFIER
                || grouped && !following(raw, operand).equals(")")) {
                return Result.failure(token.fragment());
            }
            dependencies.add(raw.get(operand).spelling());
            index = operand + (grouped ? 1 : 0);
            // Consume the written operand first, so a macro spelling in that position is never expanded.
            final var range = CppParser.span(token.fragment(), raw.get(index).fragment());
            normalized.add(new PreprocessingLexer.Token(PreprocessingLexer.Kind.NUMBER,
                macros.containsKey(raw.get(operand).spelling()) ? "1" : "0", token.separated(), false, line, range));
        }

        final int end = directive.end().offset();
        normalized.add(new PreprocessingLexer.Token(PreprocessingLexer.Kind.EOF, "", false, false, line,
            source.fragment(end, end)));
        // The sentinel makes the existing suffix rescan stop at this directive, not at the next source line.
        final var bounded = new PreprocessingLexer.Scan(normalized, input.lineEnds(), List.of());
        final List<String> result = new ArrayList<>();
        final List<ConditionOperand> operands = new ArrayList<>();
        final List<CppPreprocessor.Expansion> expansions = new ArrayList<>();
        for (int index = 0; index < normalized.size() - 1; index++) {
            final var token = normalized.get(index);
            if (token.kind() == PreprocessingLexer.Kind.IDENTIFIER && macroName(token.spelling())) {
                dependencies.add(token.spelling());
            }
            final var macro = token.kind() == PreprocessingLexer.Kind.IDENTIFIER ? macros.get(token.spelling()) : null;
            if (macro == null || macro.functionLike() && !following(normalized, index).equals("(")) {
                if (!add(result, operands, token.kind(), token.spelling(), token.fragment())) {
                    return Result.failure(token.fragment());
                }
                continue;
            }
            try {
                final CppPreprocessor.Expansion initial;
                int next = index + 1;
                if (macro.functionLike()) {
                    final var call = MacroArguments.collectBounded(normalized, index, normalized.size() - 1, macro);
                    if (call == null || call.issue() != null) {
                        return Result.failure(token.fragment());
                    }
                    initial = MacroSubstitution.expand(call, normalized.subList(index + 2, call.next() - 1), macros);
                    next = call.next();
                } else {
                    initial = CppPreprocessor.expand(token, macros);
                }
                if (initial == null) {
                    return Result.failure(token.fragment());
                }
                final var rescanned = MacroSuffixRescan.join(source, bounded, macros, initial, next, new ArrayList<>());
                index = rescanned.next() - 1;
                final var expansion = rescanned.expansion();
                expansions.add(expansion);
                expansion.traces().forEach(trace -> dependencies.add(trace.definition().name()));
                if (expansion.emissions().size() != expansion.tokens().size()) {
                    return Result.failure(expansion.invocation());
                }
                for (final var emission : expansion.emissions()) {
                    if (emission.identifier() && !emission.unavailable() && macroName(emission.spelling())) {
                        dependencies.add(emission.spelling());
                    }
                    final var emitted = PreprocessingLexer.lex(new StringSource(emission.spelling()));
                    if (emitted.size() != 2 || !add(result, operands, emitted.getFirst().kind(), emitted.getFirst().spelling(), expansion.invocation())) {
                        // A defined produced by a macro is rejected by the project profile, not guessed.
                        return Result.failure(expansion.invocation());
                    }
                }
            } catch (final TokenPaste.InvalidPaste invalid) {
                return Result.failure(token.fragment());
            }
        }
        return result.isEmpty() ? Result.failure(directive) : new Result(List.copyOf(result), List.copyOf(operands), null, List.copyOf(expansions), Set.copyOf(dependencies));
    }

    private static boolean macroName(final String spelling) {
        return !OPERATORS.contains(spelling) && !spelling.equals("true") && !spelling.equals("false");
    }

    private static String following(final List<PreprocessingLexer.Token> tokens, final int index) {
        return index + 1 < tokens.size() ? tokens.get(index + 1).spelling() : "";
    }

    private static boolean add(final List<String> output, final List<ConditionOperand> operands,
                               final PreprocessingLexer.Kind kind, final String spelling, final Fragment range) {
        if (!admit(output, kind, spelling)) {
            return false;
        }
        final int index = output.size() - 1;
        try {
            final var operand = ConditionLiteralDecoder.decode(range, spelling, output.get(index), index);
            if (operand != null) {
                operands.add(operand);
            }
            return true;
        } catch (final IllegalArgumentException invalidLiteral) {
            return false;
        }
    }

    private static boolean admit(final List<String> output, final PreprocessingLexer.Kind kind, final String spelling) {
        if (kind == PreprocessingLexer.Kind.IDENTIFIER) {
            if (spelling.equals("defined") || RESERVED.contains(spelling)) {
                return false;
            }
            output.add(spelling.equals("true") ? "1" : spelling.equals("false") ? "0"
                : OPERATORS.contains(spelling) || ConditionSyntax.typeWord(spelling) ? spelling : "0");
            return true;
        }
        final boolean valid = switch (kind) {
            case NUMBER -> ConditionLiteralDecoder.INTEGER.matcher(spelling).matches();
            case PUNCTUATOR -> OPERATORS.contains(spelling);
            case LITERAL -> (spelling.startsWith("'") || spelling.startsWith("L'")) && spelling.endsWith("'");
            default -> false;
        };
        if (valid) {
            output.add(spelling);
        }
        return valid;
    }

    record Result(List<String> tokens, List<ConditionOperand> operands, Fragment invalid,
                  List<CppPreprocessor.Expansion> expansions, Set<String> dependencies) {
        static Result failure(final Fragment range) {
            return new Result(List.of(), List.of(), range, List.of(), Set.of());
        }
    }
}
