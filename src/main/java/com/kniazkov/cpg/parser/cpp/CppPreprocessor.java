/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.parser.SourceProvider;
import com.kniazkov.cpg.parser.TranslationUnitOptions;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.Position;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.DirectiveOccurrence;
import com.kniazkov.cpg.tree.cpp.ConditionOperand;
import com.kniazkov.cpg.tree.cpp.DirectiveOccurrence.Outcome;
import com.kniazkov.cpg.tree.cpp.InactiveCode;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.TextStyle;
import java.util.Locale;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Comparator;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/** Processes supported directives and macro expansions for one translation unit. */
public final class CppPreprocessor {
    private CppPreprocessor() {
    }

    /** Processes one source without retaining state between translation units. */
    public static Result scan(final StringSource source) {
        return scan(source, TranslationUnitOptions.DEFAULT);
    }

    public static Result scan(final StringSource source, final TranslationUnitOptions options) {
        return process(snapshot(source), options);
    }

    /** An opaque, immutable token snapshot of one source version, before any directives run. */
    public static final class Snapshot {
        private final StringSource source;
        private final PreprocessingLexer.Scan input;

        private Snapshot(final StringSource source) {
            this.source = source;
            this.input = PreprocessingLexer.scan(source);
        }

        /** The canonical physical source for all fragments in this snapshot. */
        public StringSource source() {
            return source;
        }
    }

    /** Lexes the source without applying per-unit options or evaluating directives. */
    public static Snapshot snapshot(final StringSource source) {
        return new Snapshot(source);
    }

    /** Processes the shared input using new state for each translation unit. */
    public static Result process(final Snapshot snapshot, final TranslationUnitOptions options) {
        return process(snapshot, options, path -> Optional.empty());
    }

    /** Processes input and resolves direct includes through the supplied source provider. */
    public static Result process(final Snapshot snapshot, final TranslationUnitOptions options,
                                 final SourceProvider provider) {
        return run(snapshot, options, provider, defaultEvaluator(), null, snapshot.source().name(), Clock.systemUTC()).aggregate();
    }

    private static ConditionEvaluator defaultEvaluator() {
        return new ConditionEvaluator() {
            @Override public Optional<Boolean> evaluate(final List<String> tokens) {
                return Optional.empty();
            }

            @Override public Optional<Boolean> evaluateOperands(final ConditionSyntax.Expression expression,
                                                               final List<String> tokens,
                                                               final List<ConditionOperand> operands) {
                return Optional.of(ConditionArithmetic.evaluate(expression, tokens, operands).nonzero());
            }
        };
    }

    /** Classifies an eligible condition, or returns empty if this evaluator does not recognize it. */
    @FunctionalInterface
    public interface ConditionEvaluator {
        Optional<Boolean> evaluate(List<String> tokens);

        /** Receives validated syntax; token-based clients can keep their existing callback. */
        default Optional<Boolean> evaluateParsed(final ConditionSyntax.Expression expression, final List<String> tokens) {
            return evaluate(tokens);
        }

        /** Supplies individually decoded values while preserving existing syntactic callbacks. */
        default Optional<Boolean> evaluateOperands(final ConditionSyntax.Expression expression,
                                                   final List<String> tokens, final List<ConditionOperand> operands) {
            return evaluateParsed(expression, tokens);
        }
    }

    /** Processes one source with a caller-supplied condition evaluator. */
    public static Result scan(final StringSource source, final ConditionEvaluator evaluator) {
        return run(snapshot(source), TranslationUnitOptions.DEFAULT, path -> Optional.empty(), evaluator, null,
            source.name(), Clock.systemUTC()).aggregate();
    }

    /** Complete syntax and preprocessing products for an ordered translation-unit scan. */
    public record Translation(TranslationUnit tree, Result preprocessing) {
    }

    /** Parses direct includes from an in-memory source's declared entry name. */
    public static Translation parseTranslation(final Snapshot snapshot, final TranslationUnitOptions options,
                                               final SourceProvider provider, final Function<StringSource, Snapshot> snapshots,
                                               final Function<StringSource, CppLexer.Result> ordinaryTokens) {
        return parseTranslation(snapshot, options, provider, snapshots, ordinaryTokens, snapshot.source().name());
    }

    /** Parses direct includes with snapshots scoped to the caller's project run. */
    public static Translation parseTranslation(final Snapshot snapshot, final TranslationUnitOptions options,
                                               final SourceProvider provider, final Function<StringSource, Snapshot> snapshots,
                                               final Function<StringSource, CppLexer.Result> ordinaryTokens,
                                               final String entryPath) {
        return parseTranslation(snapshot, options, provider, snapshots, ordinaryTokens, entryPath, Clock.systemUTC());
    }

    /** Parses an independent translation unit with the configured clock as its default time source. */
    public static Translation parseTranslation(final Snapshot snapshot, final TranslationUnitOptions options,
                                               final SourceProvider provider, final Function<StringSource, Snapshot> snapshots,
                                               final Function<StringSource, CppLexer.Result> ordinaryTokens,
                                               final String entryPath, final Clock clock) {
        final var unit = run(snapshot, options, provider, defaultEvaluator(), snapshots, entryPath, clock);
        final var result = unit.aggregate();
        final TranslationUnit tree;
        final boolean physicalCommentReports = result.reports().stream().anyMatch(Report::unterminatedComment);
        if (unit.frames().size() == 1) {
            final var input = result.occurrences().isEmpty() && result.expansions().isEmpty() && !result.hasInvocations()
                ? ordinaryTokens.apply(snapshot.source()) : result.lexRemaining(snapshot.source());
            tree = CppParser.parseSyntaxInput(CppSyntaxInput.fromLexer(input, result.recoveredArguments()), physicalCommentReports,
                options.cppDataModel().characterProfile());
        } else {
            tree = CppParser.parseSyntaxInput(unit.syntaxInput(), physicalCommentReports, options.cppDataModel().characterProfile());
        }
        return new Translation(tree, result);
    }

    private static ScannedUnit run(final Snapshot snapshot, final TranslationUnitOptions options,
                                   final SourceProvider provider, final ConditionEvaluator evaluator,
                                   final Function<StringSource, Snapshot> snapshots, final String entryPath, final Clock clock) {
        // Never sample on macro expansion or header entry: all frames share this translation instance.
        final Instant instant = options.translationInstant() == null ? clock.instant() : options.translationInstant();
        final var macros = new MacroTable(instant);
        final var once = new OnceState();
        final var headerEffects = new HeaderEffects();
        final var root = new Frame(snapshot, false, entryPath);
        final var frames = new ArrayList<Frame>();
        final var stack = new ArrayDeque<Frame>();
        seed(options, macros, root);
        stack.push(root);
        frames.add(root);
        while (!stack.isEmpty()) {
            final var frame = stack.peek();
            macros.frame = frame;
            final var request = scanFrame(frame, options, provider, evaluator, macros, snapshots != null, stack, once, headerEffects);
            if (request == null) {
                stack.pop();
            } else {
                final var child = new Frame(snapshots.apply(request.source()), true, request.entryPath());
                frame.children.add(new Insertion(request.offset(), child));
                // A header entered from a contingent branch inherits that occurrence's presence.
                child.conditionalEntry = frame.conditionalEntry || !frame.groups.stableSelection();
                child.entry = new IncludeEntry(request.directive(), child.source, frames.size(), request.entryPath(), request.spelling());
                stack.push(child);
                frames.add(child);
            }
        }
        // Result.macros() exposes written/configured bindings, not internal predefined providers.
        final Map<String, MacroDefinition> explicit = new LinkedHashMap<>(macros);
        explicit.values().removeIf(MacroDefinition::builtIn);
        return new ScannedUnit(root, frames, explicit);
    }

    private static Request scanFrame(final Frame frame, final TranslationUnitOptions options, final SourceProvider provider,
                                     final ConditionEvaluator evaluator, final Map<String, MacroDefinition> macros,
                                     final boolean enterHeaders, final ArrayDeque<Frame> stack, final OnceState once,
                                     final HeaderEffects headerEffects) {
        final var source = frame.source;
        final var groups = frame.groups;
        final var input = frame.input;
        final var tokens = input.tokens();
        final var whitespace = input.forbiddenWhitespace();
        final var occurrences = frame.occurrences;
        final var reports = frame.reports;
        final var conditionData = frame.conditions;
        final var expansions = frame.expansions;
        final var calls = frame.calls;
        final var definitions = frame.definitions;
        int gap = frame.gap;
        int directiveLine = frame.directiveLine;
        for (int index = frame.index; index < tokens.size() - 1; index++) {
            final var hash = tokens.get(index);
            if (hash.logicalLine() == directiveLine) {
                continue;
            }
            if (!MacroArguments.directive(hash)) {
                if (groups.active() && hash.kind() == PreprocessingLexer.Kind.IDENTIFIER) {
                    final var definition = CppPreprocessor.lookup(macros, hash.spelling());
                    if (definition != null) {
                        Expansion expansion = null;
                        int next = index + 1;
                        final var tail = new GeneratedOperatorRescan.PhysicalTail(input, next);
                        try {
                            if (!definition.functionLike()) {
                                expansion = expand(hash, macros, tail);
                            } else if (tokens.get(next).spelling().equals("(")) {
                                final var call = MacroArguments.collect(source, input, index, definition);
                                calls.add(call);
                                next = call.next();
                                tail.reset(next);
                                if (call.issue() == null) {
                                    expansion = MacroSubstitution.expand(call, tokens.subList(index + 2, next - 1),
                                        macros, tail);
                                }
                            }
                            next = tail.next();
                            if (expansion != null) {
                                final var rescanned = MacroSuffixRescan.join(source, input, macros, expansion,
                                    next, calls, tail);
                                expansions.add(rescanned.expansion());
                                next = rescanned.next();
                            }
                        } catch (final TokenPaste.InvalidPaste | GeneratedOperatorRescan.InvalidCall | MacroStringization.InvalidResult invalid) {
                            next = tail.next();
                            final int end = next == index + 1 ? hash.fragment().end().offset()
                                : tokens.get(next - 1).fragment().end().offset();
                            final var range = source.fragment(hash.fragment().begin().offset(), end);
                            final String code = invalid instanceof TokenPaste.InvalidPaste ? "invalidTokenPaste" : invalid.getMessage();
                            if (invalid instanceof GeneratedOperatorRescan.InvalidCall call) {
                                // Generated input has no physical argument ranges to publish as recovered syntax.
                                reports.add(new Report(null, report(range, Diagnostic.Severity.ERROR,
                                    "preprocessing." + code, call.parameters())));
                            }
                            expansions.add(new Expansion(range, List.of(new CppToken(CppToken.Kind.MACRO_ERROR,
                                code, range)), List.of(new Trace(range, definition, -1, null, hash.spelling())), List.of()));
                        }
                        // Only original tokens consumed by the collector advance the physical scan.
                        index = next - 1;
                    }
                }
                continue;
            }
            // The original directive stream is final. A generated hash never enters this recognition path.
            directiveLine = hash.logicalLine();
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
                // A different choice can make this write execute. Do not expand or evaluate the inactive branch.
                if ((name.equals("define") || name.equals("undef"))
                    && stack.stream().allMatch(item -> item.groups.possiblyActive())) {
                    final var operand = tokens.get(index + 2);
                    if (operand.logicalLine() == hash.logicalLine() && operand.kind() == PreprocessingLexer.Kind.IDENTIFIER) {
                        if (!MacroTable.protectedName(operand.spelling())) {
                            headerEffects.invalidate(operand.spelling());
                        }
                    }
                }
                continue;
            }
            final boolean invalid = gap < whitespace.size() && whitespace.get(gap).begin().offset() < range.end().offset();
            final Outcome outcome;
            Diagnostic diagnostic = null;
            String pragmaName = null;
            String macroName = null;
            String replacement = null;
            String resolvedIncludeName = null;
            String includeHeaderSpelling = null;
            String includeWrittenSpelling = null;
            StringSource openedHeader = null;
            String openedPath = null;
            String openedSpelling = null;
            ComputedHeader.Result computed = null;
            DirectiveOperandExpansion.Result computedLine = null;
            String failureKind = null;
            String failedCandidate = null;
            int lineStart = 0;
            int presumedStart = 0;
            String presumedName = null;
            if (structural) {
                final boolean inspectWhitespace = groups.examines(name);
                final boolean definedness = name.equals("ifdef") || name.equals("ifndef");
                final var operands = operandTokens(tokens, index + 2, hash.logicalLine());
                final boolean validOperand = operands.size() == 1
                    && tokens.get(index + 2).kind() == PreprocessingLexer.Kind.IDENTIFIER
                    && CppIdentifier.key(tokens.get(index + 2).spelling()) != null;
                final boolean expression = name.equals("if") || name.equals("elif");
                final var prepared = expression && inspectWhitespace
                    ? ConditionalTokens.prepare(source, input, index + 2, hash.logicalLine(), macros, range) : null;
                ConditionSyntax.Expression parsed = null;
                Fragment conditionFault = prepared == null ? null : prepared.invalid();
                if (inspectWhitespace && definedness && operands.size() == 1
                    && tokens.get(index + 2).kind() == PreprocessingLexer.Kind.IDENTIFIER && !validOperand) {
                    conditionFault = tokens.get(index + 2).fragment();
                }
                if (prepared != null && conditionFault == null) {
                    try {
                        parsed = ConditionSyntax.parse(prepared.tokens());
                    } catch (final ConditionSyntax.InvalidCondition invalidSyntax) {
                        conditionFault = range;
                    }
                }
                String evaluationFault = null;
                Boolean evaluated = null;
                final var decoded = prepared == null ? List.<ConditionOperand>of() : prepared.operands();
                // Do not evaluate until the complete eligible expression has passed syntax validation.
                if (parsed != null && !invalid) {
                    try {
                        evaluated = evaluator.evaluateOperands(parsed, prepared.tokens(), decoded).orElse(null);
                    } catch (final ConditionArithmetic.Fault arithmetic) {
                        conditionFault = range;
                        evaluationFault = arithmetic.getMessage();
                    }
                }
                final boolean malformed = inspectWhitespace && (definedness && !validOperand || conditionFault != null);
                // Do not consult the table for skipped groups or negate a malformed #ifndef operand.
                final boolean selected = inspectWhitespace && definedness && validOperand && !invalid
                    && (isDefined(macros, operands.getFirst()) == name.equals("ifdef"));
                final var occurrence = new DirectiveOccurrence(range, name,
                    malformed ? Outcome.INVALID_CONDITION : Outcome.CONDITIONAL);
                final String fault = groups.transition(
                    occurrence, message(tokens, index + 2, hash.logicalLine()),
                    prepared == null ? operands : prepared.tokens(),
                    definedness ? Boolean.valueOf(selected) : malformed || invalid ? Boolean.FALSE : evaluated);
                // Track dependency separately from the observed selection and never inspect a skipped condition.
                final boolean mayChange = inspectWhitespace && !malformed && !invalid && fault == null
                    && (definedness ? headerEffects.affects(operands.getFirst())
                        : evaluated != null && prepared.dependencies().stream().anyMatch(headerEffects::affects));
                if (mayChange) {
                    groups.markUncertain();
                }
                if (mayChange || prepared != null && (!decoded.isEmpty() || !prepared.expansions().isEmpty())) {
                    conditionData.add(new ConditionData(occurrence, decoded,
                        prepared == null ? List.of() : prepared.expansions(), mayChange));
                }
                // A malformed boundary still updates a recoverable stack, e.g. "endif extra" closes the group.
                occurrences.add(occurrence);
                if (malformed) {
                    reports.add(new Report(occurrence, report(conditionFault == null ? range : conditionFault, Diagnostic.Severity.ERROR,
                        evaluationFault == null ? "preprocessing.invalidCondition" : "preprocessing." + evaluationFault,
                        List.of(name))));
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
                    && operand.kind() == PreprocessingLexer.Kind.IDENTIFIER
                    && CppIdentifier.key(operand.spelling()) != null;
                final var rest = validName ? replacementTokens(tokens, index + 3, hash.logicalLine()) : List.<MacroToken>of();
                if (!validName || name.equals("undef") && !rest.isEmpty()) {
                    outcome = Outcome.INVALID_MACRO_DIRECTIVE;
                    diagnostic = report(operand.logicalLine() == hash.logicalLine()
                        && operand.kind() == PreprocessingLexer.Kind.IDENTIFIER
                        && CppIdentifier.key(operand.spelling()) == null ? operand.fragment() : range,
                        Diagnostic.Severity.ERROR, "preprocessing.invalidMacroDirective", List.of(name));
                } else {
                    macroName = operand.spelling();
                    final var rejected = MacroTable.rejectMutation(macroName, "#" + name, range, 0);
                    if (rejected != null) {
                        outcome = Outcome.INVALID_MACRO_DIRECTIVE;
                        diagnostic = rejected;
                    } else if (name.equals("undef")) {
                        outcome = macros.remove(CppIdentifier.key(macroName)) == null ? Outcome.NO_EFFECT : Outcome.MACRO_UNDEFINED;
                        headerEffects.write(macroName, stack);
                    } else {
                        final boolean adjacent = !rest.isEmpty() && !tokens.get(index + 3).separated();
                        final var definition = adjacent && !rest.getFirst().spelling().equals("(") ? null
                            : parseDefinition(macroName, range, operand.fragment(), adjacent, rest);
                        if (definition == null) {
                            outcome = Outcome.INVALID_MACRO_DIRECTIVE;
                            final Fragment invalidParameter = adjacent ? invalidParameter(rest) : null;
                            diagnostic = report(invalidParameter == null ? range : invalidParameter, Diagnostic.Severity.ERROR,
                                "preprocessing.invalidMacroDirective", List.of(name));
                        } else {
                            final var previous = macros.get(CppIdentifier.key(macroName));
                            outcome = Outcome.MACRO_DEFINED;
                            replacement = replacementSpelling(definition.tokens());
                            definitions.add(definition);
                            headerEffects.write(macroName, stack);
                            if (previous == null || !sameDefinition(previous, definition)) {
                                if (previous != null) {
                                    // A valid conflict replaces the binding; malformed input never reaches here.
                                    diagnostic = report(range, Diagnostic.Severity.WARNING,
                                        "preprocessing.macroRedefinition", List.of(macroName));
                                }
                                macros.put(CppIdentifier.key(macroName), definition);
                            }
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
                final var operands = operandTokens(tokens, index + 2, hash.logicalLine());
                pragmaName = operands.isEmpty() ? "" : operands.getFirst();
                if (pragmaName.equals("once") && operands.size() == 1) {
                    // Record at execution, so self-includes after this line are already protected.
                    once.identities.add(source.identity());
                    outcome = Outcome.APPLIED_PRAGMA_ONCE;
                } else {
                    outcome = Outcome.IGNORED_PRAGMA;
                    if (pragmaName.equals("once")) {
                        diagnostic = report(range, Diagnostic.Severity.WARNING, "preprocessing.invalidPragmaOnce", List.of());
                    }
                }
            } else if (name.equals("include")) {
                final var operand = tokens.get(index + 2);
                final var operands = operandTokens(tokens, index + 2, hash.logicalLine());
                final boolean headerName = operand.kind() == PreprocessingLexer.Kind.HEADER_NAME;
                // The lexer reverts incomplete/empty literal header names to ordinary tokens.
                final boolean literalStart = operand.spelling().startsWith("<") || operand.spelling().startsWith("\"");
                final String spelling;
                if (operands.isEmpty() || (headerName ? operands.size() != 1 : literalStart)) {
                    spelling = null;
                } else if (headerName) {
                    spelling = operand.spelling();
                } else {
                    computed = ComputedHeader.expand(source, input, index + 2, hash.logicalLine(), range, macros);
                    spelling = computed.spelling();
                }
                final boolean malformedWritten = operands.isEmpty() || (headerName ? operands.size() != 1 : literalStart);
                // A written phase-three header-name token is subject to the C++03 undefined-content
                // rule. Computed names instead use the established implementation-defined mapping
                // of expanded ordinary preprocessing tokens; never re-lex them as physical source.
                final String undefinedContent = headerName && spelling != null
                    ? undefinedHeaderContent(spelling) : null;
                if (undefinedContent != null) {
                    outcome = Outcome.INVALID_INCLUDE;
                    includeHeaderSpelling = spelling;
                    includeWrittenSpelling = source.text(operand.fragment());
                    diagnostic = report(range, Diagnostic.Severity.ERROR, "preprocessing.invalidInclude",
                        List.of("undefinedHeaderContent", undefinedContent, spelling));
                } else if (options.maxIncludeDepth() == 0 && !malformedWritten) {
                    // Still expand local macros, but do not construct paths or ask for header content.
                    outcome = Outcome.INCLUDE_SKIPPED_BY_CONFIGURATION;
                    includeHeaderSpelling = spelling;
                    includeWrittenSpelling = source.text(CppParser.span(
                        operand.fragment(), tokens.get(index + 1 + operands.size()).fragment()));
                } else if (spelling == null) {
                    outcome = Outcome.INVALID_INCLUDE;
                    diagnostic = report(range, Diagnostic.Severity.ERROR, "preprocessing.invalidInclude", List.of());
                } else {
                    final String header = spelling.substring(1, spelling.length() - 1);
                    final boolean quoted = spelling.charAt(0) == '"';
                    final var query = new IncludeQuery(quoted ? frame.entryPath : "", header, quoted, computed == null);
                    final boolean atLimit = enterHeaders && stack.size() - 1 == options.maxIncludeDepth();
                    // At the entry limit, reuse only a known identity; never make a new provider read there.
                    final var lookup = atLimit ? once.resolved.get(query)
                        : IncludeResolver.resolve(provider, frame.entryPath, options, header, query.quoted(), query.written());
                    final boolean knownSelf = atLimit && quoted && once.identities.contains(source.identity())
                        && IncludeResolver.isQuotedSelfCandidate(frame.entryPath, options, header);
                    if (knownSelf || lookup != null && lookup.source() != null && once.identities.contains(lookup.source().identity())) {
                        outcome = Outcome.INCLUDE_SKIPPED_PRAGMA_ONCE;
                        resolvedIncludeName = knownSelf ? source.name() : lookup.resolvedName();
                    } else if (atLimit) {
                        outcome = Outcome.INCLUDE_FAILED;
                        diagnostic = report(range, Diagnostic.Severity.ERROR, "preprocessing.includeDepthExceeded",
                            List.of(header, Integer.toString(options.maxIncludeDepth()), includeChain(stack, header)));
                    } else {
                        resolvedIncludeName = lookup.resolvedName();
                        final boolean notFound = "preprocessing.includeNotFound".equals(lookup.issue());
                        final boolean allowedMissing = notFound && !quoted
                            && StandardHeaders.allowsMissing(header, options.allowedMissingHeaders());
                        outcome = lookup.issue() == null ? Outcome.INCLUDE_RESOLVED
                            : allowedMissing ? Outcome.INCLUDE_MISSING_ALLOWED : Outcome.INCLUDE_FAILED;
                        if (notFound) {
                            // Keep the requested name even for required misses or filtered diagnostics.
                            includeHeaderSpelling = spelling;
                            includeWrittenSpelling = source.text(CppParser.span(
                                operand.fragment(), tokens.get(index + 1 + operands.size()).fragment()));
                        }
                        if (allowedMissing) {
                            diagnostic = report(range, Diagnostic.Severity.INFO, "preprocessing.includeMissingAllowed", List.of(header));
                        } else if (lookup.issue() != null) {
                            failureKind = lookup.failureKind();
                            failedCandidate = lookup.candidate();
                            diagnostic = report(range, Diagnostic.Severity.ERROR, lookup.issue(),
                                failedCandidate == null ? List.of(header) : List.of(header, failedCandidate));
                        } else if (enterHeaders) {
                            once.resolved.put(query, lookup);
                            openedHeader = lookup.source();
                            openedPath = lookup.candidate();
                            openedSpelling = computed == null ? spelling : source.text(CppParser.span(
                                operand.fragment(), tokens.get(index + 1 + operands.size()).fragment()));
                        }
                    }
                }
            } else if (name.equals("line")) {
                final var operands = operandTokens(tokens, index + 2, hash.logicalLine());
                var lineForm = parseLineForm(operands);
                // Valid written syntax wins; only the fallback expands macros and can publish provenance.
                if (lineForm == null) {
                    computedLine = DirectiveOperandExpansion.expand(source, input, index + 2, hash.logicalLine(), range, macros);
                    if (computedLine.pieces() != null) {
                        lineForm = parseLineForm(computedLine.pieces().stream()
                            .map(DirectiveOperandExpansion.Piece::spelling).toList());
                    }
                }
                if (lineForm == null) {
                    outcome = Outcome.INVALID_LINE;
                    diagnostic = report(range, Diagnostic.Severity.ERROR, "preprocessing.invalidLineNumber", operands);
                } else {
                    outcome = Outcome.LINE_MAPPED;
                    final int end = range.end().offset();
                    // The retained newline ends the logical directive, including any physical splices.
                    if (end < source.text().length()) {
                        lineStart = range.end().line() + 1;
                        presumedStart = lineForm.number();
                        presumedName = lineForm.filename();
                    }
                }
            } else {
                outcome = Outcome.UNSUPPORTED_DIRECTIVE;
                diagnostic = report(following.fragment(), Diagnostic.Severity.ERROR,
                    "preprocessing.unsupportedDirective", List.of(name));
            }
            final var occurrence = new DirectiveOccurrence(range, name, outcome, pragmaName, macroName, replacement,
                resolvedIncludeName, includeHeaderSpelling, includeWrittenSpelling);
            occurrences.add(occurrence);
            if (lineStart != 0) {
                frame.lineMappings.add(new LineMapping(occurrence, lineStart, presumedStart, presumedName));
            }
            if (computed != null && !computed.expansions().isEmpty()) {
                frame.computedIncludes.add(new ComputedIncludeData(occurrence, computed.expansions()));
            }
            if (computedLine != null && !computedLine.expansions().isEmpty()) {
                frame.computedLines.add(new ComputedLineData(occurrence, computedLine.expansions()));
            }
            if (outcome == Outcome.INCLUDE_SKIPPED_BY_CONFIGURATION || outcome == Outcome.INCLUDE_MISSING_ALLOWED
                || outcome == Outcome.INCLUDE_FAILED && diagnostic != null
                    && !diagnostic.code().equals("preprocessing.invalidInclude")) {
                headerEffects.skipped();
            }
            if (diagnostic != null) {
                reports.add(new Report(occurrence, diagnostic, failureKind, failedCandidate));
            }
            if (openedHeader != null) {
                // The parent keeps its own cursor and conditional state while the child owns the scan.
                frame.index = index + 1;
                frame.gap = gap;
                frame.directiveLine = directiveLine;
                return new Request(range.begin().offset(), openedHeader, occurrence, openedPath, openedSpelling);
            }
        }
        for (final var opener : groups.finish()) {
            // The physical comment already explains why the remainder, including a
            // possible closing directive, never became tokens.
            if (input.unterminatedBlockComment().isEmpty()) {
                reports.add(new Report(opener, report(opener.range(), Diagnostic.Severity.ERROR,
                    "preprocessing.unclosedConditional", List.of(opener.name()))));
            }
        }
        return null;
    }

    private static String includeChain(final ArrayDeque<Frame> stack, final String next) {
        final var names = new ArrayList<String>();
        stack.descendingIterator().forEachRemaining(frame ->
            names.add(frame.entryPath.isEmpty() ? frame.source.name() : frame.entryPath));
        names.add(next);
        return String.join(" → ", names);
    }

    private record LineForm(int number, String filename) {
    }

    private static LineForm parseLineForm(final List<String> tokens) {
        final int number = tokens.isEmpty() ? 0 : decimalLineNumber(tokens.getFirst());
        if (number == 0) {
            return null;
        }
        if (tokens.size() == 1) {
            return new LineForm(number, null);
        }
        if (tokens.size() != 2 || !tokens.getLast().startsWith("\"")) {
            return null;
        }
        try {
            // Validate exactly one narrow token; this directive never reaches phase-six concatenation.
            return new LineForm(number, CppStringDecoder.decodeText(tokens.getLast(), false, '"'));
        } catch (final IllegalArgumentException malformed) {
            return null;
        }
    }

    private static int decimalLineNumber(final String spelling) {
        int value = 0;
        for (int i = 0; i < spelling.length(); i++) {
            final char digit = spelling.charAt(i);
            if (digit < '0' || digit > '9') {
                return 0;
            }
            value = value * 10 + digit - '0';
            // Bound every intermediate, so arbitrarily large operands cannot overflow.
            if (value > 32767) {
                return 0;
            }
        }
        return value;
    }

    private static final class HeaderEffects {
        private boolean missing;
        private final Set<String> fixed = new HashSet<>();

        void skipped() {
            missing = true;
            fixed.clear();
        }

        boolean affects(final String name) {
            return missing && !fixed.contains(CppIdentifier.key(name));
        }

        void invalidate(final String name) {
            fixed.remove(CppIdentifier.key(name));
        }

        void write(final String name, final ArrayDeque<Frame> stack) {
            if (missing && stack.stream().allMatch(frame -> frame.groups.stableSelection())) {
                fixed.add(CppIdentifier.key(name));
            } else {
                fixed.remove(CppIdentifier.key(name));
            }
        }
    }

    private record IncludeQuery(String entryPath, String header, boolean quoted, boolean written) {
    }

    private static final class OnceState {
        private final Set<String> identities = new HashSet<>();
        private final Map<IncludeQuery, IncludeResolver.Lookup> resolved = new LinkedHashMap<>();
    }

    private record Request(int offset, StringSource source, DirectiveOccurrence directive, String entryPath, String spelling) {
    }

    private record Insertion(int offset, Frame frame) {
    }

    private static final class Frame {
        private final StringSource source;
        private final String entryPath;
        private final PreprocessingLexer.Scan input;
        private final ConditionalGroups groups;
        private final List<DirectiveOccurrence> occurrences = new ArrayList<>();
        private final List<Report> reports = new ArrayList<>();
        private final List<Expansion> expansions = new ArrayList<>();
        private final List<MacroDefinition> definitions = new ArrayList<>();
        private final List<MacroArguments.Call> calls = new ArrayList<>();
        private final List<ConditionData> conditions = new ArrayList<>();
        private final List<LineMapping> lineMappings = new ArrayList<>();
        private final List<ComputedLineData> computedLines = new ArrayList<>();
        private final List<ComputedIncludeData> computedIncludes = new ArrayList<>();
        private final List<Insertion> children = new ArrayList<>();
        private IncludeEntry entry;
        private boolean conditionalEntry;
        private int index;
        private int gap;
        private int directiveLine = -1;

        Frame(final Snapshot snapshot, final boolean included, final String entryPath) {
            this.entryPath = entryPath;
            final var original = snapshot.source();
            if (included) {
                // Each include has its own physical coordinate identity, even when the
                // cached source snapshot is the same. Remap ranges, never re-lex phase 3.
                source = new StringSource(original.name(), original.text(), original.identity());
                final var cached = snapshot.input;
                input = new PreprocessingLexer.Scan(cached.tokens().stream().map(token ->
                    new PreprocessingLexer.Token(token.kind(), token.spelling(), token.separated(), token.lineStart(),
                        token.logicalLine(), locate(token.fragment()))).toList(), cached.lineEnds(),
                    cached.forbiddenWhitespace().stream().map(this::locate).toList(),
                    cached.unterminatedBlockComment().map(this::locate));
            } else {
                source = original;
                input = snapshot.input;
            }
            groups = new ConditionalGroups(source);
            input.unterminatedBlockComment().ifPresent(range -> reports.add(new Report(null, new Diagnostic(
                range, Diagnostic.Phase.LEXICAL, Diagnostic.Severity.ERROR, "lexicalError",
                List.of(CppLexer.ErrorKind.UNTERMINATED_BLOCK_COMMENT.name())))));
        }

        private Fragment locate(final Fragment range) {
            return new Fragment(source, range.begin(), range.end());
        }

        Result result() {
            return new Result(occurrences, reports, groups.inactive(), Map.of(), expansions, definitions, calls, conditions);
        }
    }

    private record ScannedUnit(Frame root, List<Frame> frames, Map<String, MacroDefinition> macros) {
        Result aggregate() {
            return new Result(frames.stream().flatMap(frame -> frame.occurrences.stream()).toList(),
                frames.stream().flatMap(frame -> frame.reports.stream()).toList(),
                frames.stream().flatMap(frame -> frame.groups.inactive().stream()).toList(), macros,
                frames.stream().flatMap(frame -> frame.expansions.stream()).toList(),
                frames.stream().flatMap(frame -> frame.definitions.stream()).toList(),
                frames.stream().flatMap(frame -> frame.calls.stream()).toList(),
                frames.stream().flatMap(frame -> frame.conditions.stream()).toList(),
                frames.stream().skip(1).map(frame -> frame.entry).toList(),
                frames.stream().flatMap(frame -> frame.computedIncludes.stream()).toList(),
                frames.stream().flatMap(frame -> frame.conditionalEntry
                    ? java.util.stream.Stream.of(frame.source.fragment(0, frame.source.text().length()))
                    : frame.groups.conditionalPresence().stream()).toList(),
                frames.stream().flatMap(frame -> frame.lineMappings.stream()).toList(),
                frames.stream().flatMap(frame -> frame.computedLines.stream()).toList());
        }

        CppSyntaxInput syntaxInput() {
            final var stack = new ArrayDeque<StreamFrame>();
            final var builder = new CppSyntaxInput.Builder();
            stack.push(new StreamFrame(root));
            while (!stack.isEmpty()) {
                final var frame = stack.peek();
                final var token = frame.input.tokens().get(frame.token);
                if (frame.child < frame.frame.children.size()
                    && frame.frame.children.get(frame.child).offset() <= token.fragment().begin().offset()) {
                    stack.push(new StreamFrame(frame.frame.children.get(frame.child++).frame()));
                } else if (token.kind() == CppToken.Kind.EOF) {
                    stack.pop();
                    if (stack.isEmpty()) {
                        builder.append(token, List.of());
                    }
                } else {
                    builder.append(token, frame.input.recoveredFor(token));
                    frame.token++;
                }
            }
            return builder.build();
        }
    }

    private static final class StreamFrame {
        private final Frame frame;
        private final CppSyntaxInput input;
        private int token;
        private int child;

        StreamFrame(final Frame frame) {
            this.frame = frame;
            final var result = frame.result();
            this.input = CppSyntaxInput.fromLexer(result.lexRemaining(frame.source), result.recoveredArguments());
        }
    }

    private static Fragment invalidParameter(final List<MacroToken> rest) {
        for (int index = 1; index < rest.size() && !rest.get(index).spelling().equals(")"); index++) {
            final var token = rest.get(index);
            if (token.identifier() && token.key() == null) {
                return token.range();
            }
        }
        return null;
    }

    private static MacroDefinition parseDefinition(final String name, final Fragment range, final Fragment nameRange,
                                                   final boolean functionLike, final List<MacroToken> rest) {
        if (!functionLike) {
            return TokenPaste.validPlacement(rest) ? new MacroDefinition(name, range, nameRange, false, List.of(), rest) : null;
        }
        final List<MacroToken> parameters = new ArrayList<>();
        final Set<String> names = new HashSet<>();
        int index = 1; // Immediately adjacent '(' is already consumed by the shape check.
        if (index < rest.size() && !rest.get(index).spelling().equals(")")) {
            while (index < rest.size()) {
                final var parameter = rest.get(index++);
                if (!parameter.identifier() || parameter.key() == null || !names.add(parameter.key())) {
                    return null;
                }
                parameters.add(parameter);
                if (index == rest.size() || !rest.get(index).spelling().equals(",")) {
                    break;
                }
                index++;
                if (index == rest.size() || rest.get(index).spelling().equals(")")) {
                    return null;
                }
            }
        }
        if (index == rest.size() || !rest.get(index).spelling().equals(")")) {
            return null;
        }
        final List<MacroToken> replacement = new ArrayList<>(rest.subList(index + 1, rest.size()));
        if (!replacement.isEmpty()) {
            final var first = replacement.getFirst();
            replacement.set(0, new MacroToken(first.spelling(), false, first.range(), first.identifier()));
        }
        for (int item = 0; item < replacement.size(); item++) {
            if (MacroSubstitution.hash(replacement.get(item).spelling())
                && (item + 1 == replacement.size() || !replacement.get(item + 1).identifier()
                    || !names.contains(replacement.get(item + 1).key()))) {
                return null;
            }
        }
        return TokenPaste.validPlacement(replacement) ? new MacroDefinition(name, range, nameRange, true, parameters, replacement) : null;
    }

    private static String replacementSpelling(final List<MacroToken> tokens) {
        final var text = new StringBuilder();
        for (final var token : tokens) {
            if (token.separated()) {
                text.append(' ');
            }
            text.append(token.spelling());
        }
        return text.toString();
    }

    private static boolean sameDefinition(final MacroDefinition a, final MacroDefinition b) {
        return a.builtIn() == b.builtIn() && a.functionLike() == b.functionLike()
            && a.parameters().stream().map(MacroToken::spelling).toList()
                .equals(b.parameters().stream().map(MacroToken::spelling).toList())
            && sameReplacement(a.tokens(), b.tokens());
    }

    private static void seed(final TranslationUnitOptions options, final Map<String, MacroDefinition> macros,
                             final Frame root) {
        int index = 0;
        for (final var operation : options.macroOperations()) {
            index++;
            final String flag = operation.replacement() == null ? "-U" : "-D";
            final var rejected = MacroTable.rejectMutation(operation.name(), flag, null, index);
            if (rejected != null) {
                // Associate the setting with the owning translation unit, not a made-up source.
                root.reports.add(new Report(null, rejected));
                continue;
            }
            if (operation.replacement() == null) {
                macros.remove(CppIdentifier.key(operation.name()));
                continue;
            }
            // Give configured tokens their own source, not invented offsets in the user's file.
            final var setting = new StringSource("<initial-macro:" + index + ">",
                operation.name() + " " + operation.replacement());
            final var tokens = PreprocessingLexer.lex(setting);
            final var definition = new MacroDefinition(operation.name(), setting.fragment(0, setting.text().length()),
                tokens.getFirst().fragment(), false, List.of(), replacementTokens(tokens, 1, 0));
            root.definitions.add(definition);
            macros.put(CppIdentifier.key(operation.name()), definition);
        }
    }

    static MacroDefinition lookup(final Map<String, MacroDefinition> macros, final String spelling) {
        final String key = CppIdentifier.key(spelling);
        return key == null ? null : macros.get(key);
    }

    // Shared membership operation for directive checks and the future defined operator.
    static boolean isDefined(final Map<String, MacroDefinition> macros, final String name) {
        return lookup(macros, name) != null;
    }

    private static List<MacroToken> replacementTokens(final List<PreprocessingLexer.Token> tokens,
                                                       final int start, final int line) {
        final List<MacroToken> replacement = new ArrayList<>();
        for (int index = start; index < tokens.size(); index++) {
            final var token = tokens.get(index);
            if (token.kind() == PreprocessingLexer.Kind.EOF || token.logicalLine() != line) {
                break;
            }
            replacement.add(new MacroToken(token.spelling(), index != start && token.separated(), token.fragment(),
                token.kind() == PreprocessingLexer.Kind.IDENTIFIER));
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
            if (!a.spelling().equals(b.spelling()) || a.separated() != b.separated() || a.identifier() != b.identifier()) {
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

    /** The first C++03 undefined header-name sequence, excluding the enclosing delimiters. */
    private static String undefinedHeaderContent(final String spelling) {
        final boolean angle = spelling.charAt(0) == '<';
        final String content = spelling.substring(1, spelling.length() - 1);
        for (int index = 0; index < content.length(); index++) {
            final char unit = content.charAt(index);
            if (unit == '\'' || unit == '\\' || angle && unit == '"') {
                return String.valueOf(unit);
            }
            if (unit == '/' && index + 1 < content.length()
                && (content.charAt(index + 1) == '*' || content.charAt(index + 1) == '/')) {
                return content.substring(index, index + 2);
            }
        }
        return null;
    }

    private static Diagnostic report(final Fragment range, final Diagnostic.Severity severity,
                                     final String code, final List<String> args) {
        return new Diagnostic(range, Diagnostic.Phase.PREPROCESSING, severity, code, args);
    }

    /** A directive diagnostic, or a physical/setting report for the unit if the occurrence is null. */
    public record Report(DirectiveOccurrence occurrence, Diagnostic diagnostic, String failureKind, String candidate) {
        public Report(final DirectiveOccurrence occurrence, final Diagnostic diagnostic) {
            this(occurrence, diagnostic, null, null);
        }

        /** A phase-three comment error, also represented by a recovery marker when appropriate. */
        public boolean unterminatedComment() {
            return diagnostic.phase() == Diagnostic.Phase.LEXICAL && diagnostic.code().equals("lexicalError")
                && diagnostic.parameters().equals(List.of(CppLexer.ErrorKind.UNTERMINATED_BLOCK_COMMENT.name()));
        }

        /** Matches an exact committed recovery occurrence, not a same-named source's range. */
        public boolean representedBy(final com.kniazkov.cpg.tree.SyntaxError error) {
            if (!unterminatedComment() || !diagnostic.code().equals(error.code())
                || !diagnostic.parameters().equals(error.parameters()) || error.fragment().isEmpty()) {
                return false;
            }
            final var written = diagnostic.fragment().orElseThrow();
            final var range = error.fragment().orElseThrow();
            final var source = range.source() instanceof CppSyntaxInput.Occurrence occurrence
                ? occurrence.physical() : range.source();
            return source == written.source() && range.begin().equals(written.begin()) && range.end().equals(written.end());
        }
    }

    static Expansion expand(final PreprocessingLexer.Token root, final Map<String, MacroDefinition> macros) {
        return expand(root, macros, null);
    }

    static Expansion expand(final PreprocessingLexer.Token root, final Map<String, MacroDefinition> macros,
                                    final GeneratedOperatorRescan.PhysicalTail tail) {
        final var definition = CppPreprocessor.lookup(macros, root.spelling());
        final List<Trace> traces = new ArrayList<>();
        final var trigger = new Emission(-1, new MacroToken(root.spelling(), root.separated(), root.fragment(), true),
            -1, false, null);
        final var emissions = GeneratedOperatorRescan.expand(List.of(trigger), root.fragment(), macros, traces, tail);
        return emissions == null ? new Expansion(root.fragment(),
            List.of(new CppToken(CppToken.Kind.MACRO_PENDING, definition.name(), root.fragment())), List.of(), List.of())
            : materialize(tail == null ? root.fragment() : tail.range(root.fragment()), traces, emissions);
    }

    private static final class MacroTable extends LinkedHashMap<String, MacroDefinition> {
        private static final List<String> PREDEFINED =
            List.of("__LINE__", "__FILE__", "__cplusplus", "__STDC__", "__DATE__", "__TIME__");

        private Frame frame;

        static boolean protectedName(final String name) {
            return name.equals("defined") || PREDEFINED.contains(name);
        }

        static Diagnostic rejectMutation(final String name, final String operation, final Fragment range,
                                         final int setting) {
            if (!protectedName(name)) {
                return null;
            }
            // One policy at both write entry points; the condition operator is not installed as a macro.
            final var parameters = setting == 0 ? List.of(operation, name)
                : List.of(operation, name, Integer.toString(setting));
            return report(range, Diagnostic.Severity.ERROR, "preprocessing.protectedMacro", parameters);
        }

        private final String date;
        private final String time;

        MacroTable(final Instant instant) {
            final var utc = instant.atOffset(ZoneOffset.UTC);
            date = String.format(Locale.ROOT, "\"%s %2d %04d\"", utc.getMonth().getDisplayName(TextStyle.SHORT,
                Locale.ENGLISH), utc.getDayOfMonth(), utc.getYear());
            time = String.format(Locale.ROOT, "\"%02d:%02d:%02d\"", utc.getHour(), utc.getMinute(), utc.getSecond());
            for (final var name : PREDEFINED) {
                put(name, new MacroDefinition(name, null, null, false, List.of(), List.of()));
            }
        }

        String predefined(final String name, final Fragment use) {
            // Unlike the location macros, the cpp03 profile values do not depend on a source occurrence.
            if (name.equals("__cplusplus")) {
                return "199711L";
            }
            if (name.equals("__STDC__")) {
                return "1";
            }
            if (name.equals("__DATE__")) {
                return date;
            }
            if (name.equals("__TIME__")) {
                return time;
            }
            final int physical = use.begin().line();
            int line = physical;
            String sourceName = frame.source.name();
            // A numeric checkpoint does not reset the filename. Only mappings before the use apply.
            boolean foundLine = false;
            for (int i = frame.lineMappings.size() - 1; i >= 0; i--) {
                final var mapping = frame.lineMappings.get(i);
                if (mapping.physicalLine() > physical) {
                    continue;
                }
                if (!foundLine) {
                    line = mapping.presumedLine() + physical - mapping.physicalLine();
                    foundLine = true;
                }
                if (mapping.presumedName() != null) {
                    sourceName = mapping.presumedName();
                    break;
                }
            }
            if (name.equals("__LINE__")) {
                return Integer.toString(line);
            }
            final var quoted = new StringBuilder("\"");
            for (int i = 0; i < sourceName.length(); i++) {
                final char ch = sourceName.charAt(i);
                if (ch == '\\' || ch == '"') {
                    quoted.append('\\').append(ch);
                } else if (ch < 32 || ch == 127) {
                    // Fixed-width octal also keeps a following digit separate.
                    quoted.append('\\').append((char) ('0' + (ch >> 6)))
                        .append((char) ('0' + ((ch >> 3) & 7))).append((char) ('0' + (ch & 7)));
                } else {
                    quoted.append(ch);
                }
            }
            return quoted.append('"').toString();
        }
    }

    static List<Emission> objectReplacement(final MacroDefinition definition, final Emission trigger,
                                            final Fragment use, final Map<String, MacroDefinition> macros,
                                            final List<Trace> traces) {
        final int trace = traces.size();
        traces.add(new Trace(definition.builtIn() ? use : trigger.written().range(), definition, trigger.trace(), null, trigger.spelling()));
        if (definition.builtIn()) {
            return List.of(predefined(definition, trigger, use, macros, trace));
        }
        return TokenPaste.object(definition, trace).stream().map(piece ->
            new Emission(trace, piece.written(), trigger.argument(), true, trigger.call(), piece.unavailable(),
                piece.generated(), piece.separated(), piece.inputs(), piece.generatedIdentifier()).carryInputs(trigger.inputs()))
            .toList();
    }

    private static Emission predefined(final MacroDefinition definition, final Emission trigger, final Fragment use,
                                       final Map<String, MacroDefinition> macros, final int trace) {
        // The spelling is new, but its origin remains the actual written or generated identifier.
        return new Emission(trace, trigger.written(), trigger.argument(), trigger.definitionToken(), trigger.call(),
            false, ((MacroTable) macros).predefined(definition.name(), use), trigger.separated(), List.of(trigger), false);
    }

    static Expansion materialize(final Fragment invocation, final List<Trace> traces, final List<Emission> emissions) {
        final var start = invocation.begin();
        final var tokens = emissions.stream().map(emission -> {
            // Distinguish occurrences without inventing physical columns: parser spans retain the starting Position.
            final var projected = new Fragment(invocation.source(),
                new Position(start.line(), start.column(), start.offset()), invocation.end());
            return CppLexer.replacementToken(emission.spelling(), emission.identifier(), projected);
        }).toList();
        return new Expansion(invocation, tokens, traces, emissions);
    }

    /** A nested rescan records the written replacement token that triggered it. */
    public record Trace(Fragment invocation, MacroDefinition definition, int parent, MacroArguments.Call call,
                        String operatorSpelling) {
        public Trace(final Fragment invocation, final MacroDefinition definition, final int parent,
                     final MacroArguments.Call call) {
            this(invocation, definition, parent, call, call == null ? definition.name() : call.operatorSpelling());
        }

        Trace(final Fragment invocation, final MacroDefinition definition, final int parent) {
            this(invocation, definition, parent, null);
        }
    }

    /** An emitted token points back to the exact written token and expansion that emitted it. */
    public record Emission(int trace, MacroToken written, int argument, boolean definitionToken,
                           MacroArguments.Call call, boolean unavailable, String generated, boolean separated,
                           List<Emission> inputs, boolean generatedIdentifier) {
        Emission(final int trace, final MacroToken written, final int argument, final boolean definitionToken,
                 final MacroArguments.Call call, final boolean unavailable, final String generated, final boolean separated) {
            this(trace, written, argument, definitionToken, call, unavailable, generated, separated, List.of(), false);
        }

        boolean identifier() {
            return generated == null || inputs.isEmpty() ? written.identifier() : generatedIdentifier;
        }

        Emission carryInputs(final List<Emission> origins) {
            if (origins.isEmpty() || !inputs.isEmpty()) {
                return this;
            }
            return new Emission(trace, written, argument, definitionToken, call, unavailable, generated,
                separated, origins, identifier());
        }

        Emission pasted(final String value, final boolean identifier, final List<Emission> origins) {
            return new Emission(trace, written, argument, definitionToken, call, false, value, separated, origins, identifier);
        }
        Emission(final int trace, final MacroToken written, final int argument, final boolean definitionToken,
                 final MacroArguments.Call call, final boolean unavailable, final String generated) {
            this(trace, written, argument, definitionToken, call, unavailable, generated, written.separated());
        }

        Emission withSeparation(final boolean value) {
            return new Emission(trace, written, argument, definitionToken, call, unavailable, generated, value, inputs, generatedIdentifier);
        }
        Emission(final int trace, final MacroToken written, final int argument, final boolean definitionToken,
                 final MacroArguments.Call call, final boolean unavailable) {
            this(trace, written, argument, definitionToken, call, unavailable, null);
        }

        String spelling() {
            return generated == null ? written.spelling() : generated;
        }
        Emission(final int trace, final MacroToken written, final int argument, final boolean definitionToken,
                 final MacroArguments.Call call) {
            this(trace, written, argument, definitionToken, call, false);
        }

        Emission suppress(final String name) {
            return !unavailable && identifier() && name.equals(CppIdentifier.key(spelling()))
                ? new Emission(trace, written, argument, definitionToken, call, true, generated, separated, inputs, generatedIdentifier) : this;
        }
    }

    /** One physical invocation, with its final ordinary tokens (possibly none). */
    public record Expansion(Fragment invocation, List<CppToken> tokens, List<Trace> traces, List<Emission> emissions) {
        public Expansion {
            tokens = List.copyOf(tokens);
            traces = List.copyOf(traces);
            emissions = List.copyOf(emissions);
        }
    }

    /** A replacement token retains original coordinates and whether an internal gap preceded it. */
    public record MacroToken(String spelling, boolean separated, Fragment range, boolean identifier) {
        String key() {
            return identifier ? CppIdentifier.key(spelling) : null;
        }
    }

    /** A macro's defining range, ordered parameters and replacement tokens. */
    public record MacroDefinition(String name, Fragment range, Fragment nameRange, boolean functionLike,
                                  List<MacroToken> parameters, List<MacroToken> tokens) {
        boolean builtIn() {
            return range == null;
        }

        String key() {
            return CppIdentifier.key(name);
        }

        public MacroDefinition {
            parameters = List.copyOf(parameters);
            tokens = List.copyOf(tokens);
        }
    }

    /** Scan product, with an immutable snapshot of definitions just before translation-unit EOF. */
    /** Decoded operands for one checked directive, in preprocessed token order. */
    public record ConditionData(DirectiveOccurrence directive, List<ConditionOperand> operands, List<Expansion> expansions,
                                boolean branchMayChange) {
        public ConditionData(final DirectiveOccurrence directive, final List<ConditionOperand> operands,
                             final List<Expansion> expansions) {
            this(directive, operands, expansions, false);
        }

        public ConditionData {
            operands = List.copyOf(operands);
            expansions = List.copyOf(expansions);
        }
    }

    /** Include-operand expansions belong to the directive, not to the syntax token stream. */
    public record ComputedIncludeData(DirectiveOccurrence directive, List<Expansion> expansions) {
        public ComputedIncludeData {
            expansions = List.copyOf(expansions);
        }
    }

    /** An entered include, identified by its directive and distinct physical source occurrence. */
    public record IncludeEntry(DirectiveOccurrence directive, StringSource source, int ordinal, String entryPath, String spelling) {
    }

    /** A numeric directive changes the mapping starting at the next physical line. */
    public record LineMapping(DirectiveOccurrence directive, int physicalLine, int presumedLine, String presumedName) {
        public LineMapping(final DirectiveOccurrence directive, final int physicalLine, final int presumedLine) {
            this(directive, physicalLine, presumedLine, null);
        }
    }

    /** Expanded tokens of a #line operand stay attached to the directive, not the syntax stream. */
    public record ComputedLineData(DirectiveOccurrence directive, List<Expansion> expansions) {
        public ComputedLineData {
            expansions = List.copyOf(expansions);
        }
    }

    public record Result(List<DirectiveOccurrence> occurrences, List<Report> reports, List<InactiveCode> inactive,
                         Map<String, MacroDefinition> macros, List<Expansion> expansions,
                         List<MacroDefinition> definitions, List<MacroArguments.Call> calls, List<ConditionData> conditions,
                         List<IncludeEntry> includes, List<ComputedIncludeData> computedIncludes, List<Fragment> conditionalPresence,
                         List<LineMapping> lineMappings, List<ComputedLineData> computedLines) {
        public Result(final List<DirectiveOccurrence> occurrences, final List<Report> reports,
                      final List<InactiveCode> inactive, final Map<String, MacroDefinition> macros,
                      final List<Expansion> expansions, final List<MacroDefinition> definitions,
                      final List<MacroArguments.Call> calls, final List<ConditionData> conditions,
                      final List<IncludeEntry> includes, final List<ComputedIncludeData> computedIncludes,
                      final List<Fragment> conditionalPresence, final List<LineMapping> lineMappings) {
            this(occurrences, reports, inactive, macros, expansions, definitions, calls, conditions,
                includes, computedIncludes, conditionalPresence, lineMappings, List.of());
        }

        public Result(final List<DirectiveOccurrence> occurrences, final List<Report> reports,
                      final List<InactiveCode> inactive, final Map<String, MacroDefinition> macros,
                      final List<Expansion> expansions, final List<MacroDefinition> definitions,
                      final List<MacroArguments.Call> calls, final List<ConditionData> conditions,
                      final List<IncludeEntry> includes, final List<ComputedIncludeData> computedIncludes,
                      final List<Fragment> conditionalPresence) {
            this(occurrences, reports, inactive, macros, expansions, definitions, calls, conditions,
                includes, computedIncludes, conditionalPresence, List.of());
        }

        public Result(final List<DirectiveOccurrence> occurrences, final List<Report> reports,
                      final List<InactiveCode> inactive, final Map<String, MacroDefinition> macros,
                      final List<Expansion> expansions, final List<MacroDefinition> definitions,
                      final List<MacroArguments.Call> calls, final List<ConditionData> conditions,
                      final List<IncludeEntry> includes, final List<ComputedIncludeData> computedIncludes) {
            this(occurrences, reports, inactive, macros, expansions, definitions, calls, conditions,
                includes, computedIncludes, List.of());
        }

        public Result(final List<DirectiveOccurrence> occurrences, final List<Report> reports,
                      final List<InactiveCode> inactive, final Map<String, MacroDefinition> macros,
                      final List<Expansion> expansions, final List<MacroDefinition> definitions,
                      final List<MacroArguments.Call> calls, final List<ConditionData> conditions) {
            this(occurrences, reports, inactive, macros, expansions, definitions, calls, conditions, List.of(), List.of());
        }

        public Result {
            occurrences = List.copyOf(occurrences);
            reports = List.copyOf(reports);
            inactive = List.copyOf(inactive);
            macros = Map.copyOf(macros);
            expansions = List.copyOf(expansions);
            definitions = List.copyOf(definitions);
            calls = List.copyOf(calls);
            conditions = List.copyOf(conditions);
            includes = List.copyOf(includes);
            computedIncludes = List.copyOf(computedIncludes);
            conditionalPresence = List.copyOf(conditionalPresence);
            lineMappings = List.copyOf(lineMappings);
            computedLines = List.copyOf(computedLines);
        }

        public boolean hasInvocations() {
            return !calls.isEmpty();
        }

        /** Fully bounded failed invocations have raw recovery ranges independent of the lexer token schema. */
        public Map<Fragment, List<Fragment>> recoveredArguments() {
            final Map<Fragment, List<Fragment>> recovered = new LinkedHashMap<>();
            for (final var call : calls) {
                if (call.issue() != null && call.closing() != null) {
                    recovered.put(call.range(), call.arguments());
                }
            }
            return Map.copyOf(recovered);
        }

        /** Lexes untouched source around the recorded ranges. */
        public CppLexer.Result lexRemaining(final StringSource source) {
            final List<Fragment> skipped = new ArrayList<>();
            occurrences.forEach(item -> skipped.add(item.range()));
            inactive.forEach(item -> skipped.add(item.range()));
            final List<Expansion> edits = new ArrayList<>(expansions);
            final var substituted = new LinkedHashMap<Integer, Integer>();
            expansions.forEach(expansion -> substituted.put(expansion.invocation().begin().offset(),
                expansion.invocation().end().offset()));
            for (final var call : calls) {
                if (substituted.getOrDefault(call.range().begin().offset(), -1) >= call.range().end().offset()) {
                    continue;
                }
                final var token = call.issue() == null
                    ? new CppToken(CppToken.Kind.MACRO_PENDING, call.definition().name(), call.range())
                    : new CppToken(CppToken.Kind.MACRO_ERROR, call.issue(), call.range());
                edits.add(new Expansion(call.range(), List.of(token), List.of(), List.of()));
            }
            edits.sort(Comparator.comparingInt(item -> item.invocation().begin().offset()));
            edits.forEach(item -> skipped.add(item.invocation()));
            skipped.sort(Comparator.comparingInt(item -> item.begin().offset()));
            final var ordinary = CppLexer.lex(source, skipped);
            final var diagnostics = new ArrayList<>(ordinary.diagnostics());
            // A directive or inactive region can be skipped by the second lexer; keep
            // the phase-three physical failure as one recovery marker before that source's EOF.
            reports.stream().filter(Report::unterminatedComment).map(Report::diagnostic)
                .flatMap(item -> item.fragment().stream()).filter(range -> range.source() == source)
                .map(range -> new CppLexer.Diagnostic(CppLexer.ErrorKind.UNTERMINATED_BLOCK_COMMENT, range))
                .filter(item -> !diagnostics.contains(item)).forEach(diagnostics::add);
            if (edits.isEmpty()) {
                return new CppLexer.Result(ordinary.tokens(), diagnostics);
            }
            final List<CppToken> combined = new ArrayList<>();
            int next = 0;
            for (final CppToken token : ordinary.tokens()) {
                while (next < edits.size() && edits.get(next).invocation().begin().offset()
                    < token.fragment().begin().offset()) {
                    final var emitted = edits.get(next++).tokens();
                    combined.addAll(emitted);
                    emitted.forEach(item -> CppLexer.appendConversionDiagnostic(item, diagnostics));
                }
                combined.add(token);
            }
            diagnostics.sort(Comparator.comparingInt(item -> item.fragment().begin().offset()));
            return new CppLexer.Result(combined, diagnostics);
        }
    }
}
