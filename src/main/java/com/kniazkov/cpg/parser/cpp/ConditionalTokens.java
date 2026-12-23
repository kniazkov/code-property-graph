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
    private static final Set<String> NAMED_CASTS = Set.of("static_cast", "dynamic_cast", "reinterpret_cast", "const_cast");
    private static final Set<String> TYPE_PUNCTUATION = Set.of("::", "*", "&", ",");
    private static final Set<String> NON_TYPE_KEYWORDS = Set.of("asm", "auto", "break", "case", "catch", "continue",
        "default", "delete", "do", "else", "explicit", "export", "extern", "false", "for", "friend", "goto", "if",
        "inline", "mutable", "namespace", "new", "operator", "private", "protected", "public", "register", "return",
        "sizeof", "static", "switch", "this", "throw", "true", "try", "typedef", "typeid", "using", "virtual", "while");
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
            if (CppIdentifier.key(raw.get(operand).spelling()) == null) {
                return Result.failure(raw.get(operand).fragment());
            }
            dependencies.add(raw.get(operand).spelling());
            index = operand + (grouped ? 1 : 0);
            // Consume the written operand first, so a macro spelling in that position is never expanded.
            final var range = CppParser.span(token.fragment(), raw.get(index).fragment());
            normalized.add(new PreprocessingLexer.Token(PreprocessingLexer.Kind.NUMBER,
                macros.containsKey(CppIdentifier.key(raw.get(operand).spelling())) ? "1" : "0", token.separated(), false, line, range));
        }

        final int end = directive.end().offset();
        normalized.add(new PreprocessingLexer.Token(PreprocessingLexer.Kind.EOF, "", false, false, line,
            source.fragment(end, end)));
        // The sentinel makes the existing suffix rescan stop at this directive, not at the next source line.
        final var bounded = new PreprocessingLexer.Scan(normalized, input.lineEnds(), List.of());
        final List<OperandToken> remaining = new ArrayList<>();
        final List<String> result = new ArrayList<>();
        final List<ConditionOperand> operands = new ArrayList<>();
        final List<CppPreprocessor.Expansion> expansions = new ArrayList<>();
        for (int index = 0; index < normalized.size() - 1; index++) {
            final var token = normalized.get(index);
            if (token.kind() == PreprocessingLexer.Kind.IDENTIFIER && macroName(token.spelling())) {
                dependencies.add(token.spelling());
            }
            if (token.kind() == PreprocessingLexer.Kind.IDENTIFIER && CppIdentifier.key(token.spelling()) == null) {
                return Result.failure(token.fragment());
            }
            final var macro = token.kind() == PreprocessingLexer.Kind.IDENTIFIER ? CppPreprocessor.lookup(macros, token.spelling()) : null;
            if (macro == null || macro.functionLike() && !following(normalized, index).equals("(")) {
                remaining.add(new OperandToken(token.kind(), token.spelling(), token.fragment()));
                continue;
            }
            try {
                final CppPreprocessor.Expansion initial;
                int next = index + 1;
                // Continuation sees only the normalized logical operand and its EOF sentinel.
                // In particular, a written defined(...) that we already consumed stays a number.
                final var tail = new GeneratedOperatorRescan.PhysicalTail(bounded, next);
                if (macro.functionLike()) {
                    final var call = MacroArguments.collectBounded(normalized, index, normalized.size() - 1, macro);
                    if (call == null || call.issue() != null) {
                        return Result.failure(token.fragment());
                    }
                    tail.reset(call.next());
                    initial = MacroSubstitution.expand(call, normalized.subList(index + 2, call.next() - 1), macros, tail);
                } else {
                    initial = CppPreprocessor.expand(token, macros, tail);
                }
                if (initial == null) {
                    return Result.failure(token.fragment());
                }
                next = tail.next();
                final var rescanned = MacroSuffixRescan.join(source, bounded, macros, initial, next, new ArrayList<>(), tail);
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
                    if (emitted.size() != 2) {
                        return Result.failure(expansion.invocation());
                    }
                    remaining.add(new OperandToken(emitted.getFirst().kind(), emitted.getFirst().spelling(), expansion.invocation()));
                }
            } catch (final TokenPaste.InvalidPaste | GeneratedOperatorRescan.InvalidCall | MacroStringization.InvalidResult invalid) {
                return Result.failure(token.fragment());
            }
        }
        for (int index = 0; index < remaining.size(); index++) {
            final var token = remaining.get(index);
            // Inspect the actual expanded cast shape before ordinary names become zero.
            if (token.kind() == PreprocessingLexer.Kind.IDENTIFIER && CppIdentifier.key(token.spelling()) == null
                || namedCast(remaining, index) || !add(result, operands, token.kind(), token.spelling(), token.range())) {
                return Result.failure(token.range());
            }
        }
        return result.isEmpty() ? Result.failure(directive) : new Result(List.copyOf(result), List.copyOf(operands), null, List.copyOf(expansions), Set.copyOf(dependencies));
    }

    private record OperandToken(PreprocessingLexer.Kind kind, String spelling, Fragment range) { }

    private static boolean namedCast(final List<OperandToken> tokens, final int start) {
        if (!NAMED_CASTS.contains(tokens.get(start).spelling()) || start + 2 >= tokens.size()
            || !tokens.get(start + 1).spelling().equals("<")) {
            return false;
        }
        int cursor = start + 2;
        if (tokens.get(cursor).spelling().equals("::") && ++cursor == tokens.size()) {
            return false;
        }
        // A comparison against a numeral is not a named cast, even if followed by > (expression).
        if (!typeIdentifier(tokens.get(cursor))) {
            return false;
        }
        int depth = 1;
        for (; cursor < tokens.size(); cursor++) {
            final var token = tokens.get(cursor);
            if (token.spelling().equals("<")) {
                depth++;
            } else if (token.spelling().equals(">")) {
                if (--depth == 0) {
                    return cursor + 1 < tokens.size() && tokens.get(cursor + 1).spelling().equals("(");
                }
            } else if (!typeIdentifier(token) && (depth == 1 || token.kind() != PreprocessingLexer.Kind.NUMBER)
                && !TYPE_PUNCTUATION.contains(token.spelling())) {
                return false;
            }
        }
        return false;
    }

    private static boolean typeIdentifier(final OperandToken token) {
        return token.kind() == PreprocessingLexer.Kind.IDENTIFIER && !NON_TYPE_KEYWORDS.contains(token.spelling())
            && !NAMED_CASTS.contains(token.spelling()) && !OPERATORS.contains(token.spelling())
            && !token.spelling().equals("defined");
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
            final var operand = ConditionLiteralDecoder.decode(range, spelling,
                kind == PreprocessingLexer.Kind.IDENTIFIER && ConditionSyntax.typeWord(spelling) ? "0" : output.get(index), index);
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
            if (spelling.equals("defined")) {
                return false;
            }
            output.add(spelling.equals("true") ? "1" : spelling.equals("false") ? "0"
                : OPERATORS.contains(spelling) || ConditionSyntax.typeWord(spelling) ? spelling : "0");
            return true;
        }
        final boolean valid = switch (kind) {
            case NUMBER -> ConditionLiteralDecoder.INTEGER.matcher(spelling).matches();
            case PUNCTUATOR -> OPERATORS.contains(spelling);
            case CHARACTER_LITERAL -> (spelling.startsWith("'") || spelling.startsWith("L'")) && spelling.endsWith("'");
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
