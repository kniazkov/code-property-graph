/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Position;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.ErrorExpression;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.PendingMacroExpression;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.Source;
import com.kniazkov.cpg.tree.StringLiteral;
import com.kniazkov.cpg.tree.StringLiteralPart;
import com.kniazkov.cpg.tree.cpp.MacroInvocation;
import com.kniazkov.cpg.tree.cpp.MacroOrigin.MacroDefinition;
import com.kniazkov.cpg.tree.cpp.MacroOrigin.MacroExpansion;
import com.kniazkov.cpg.tree.cpp.MacroOrigin.MacroToken;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.HashMap;
import java.util.Map;

/** Publishes preprocessing provenance against the committed syntax, without changing that syntax. */
public final class MacroProvenance {
    private MacroProvenance() {
    }

    /** Adds the recorded definitions, rescan hierarchy and token origins for one translation unit. */
    public static void attach(final Graph.Builder builder, final Node unit, final CppPreprocessor.Result input) {
        final var definitions = new IdentityHashMap<CppPreprocessor.MacroDefinition, MacroDefinition>();
        final var written = new IdentityHashMap<CppPreprocessor.MacroToken, MacroToken>();
        for (final var definition : input.definitions()) {
            final var node = new MacroDefinition(definition.range(), definition.name(),
                definition.functionLike() ? "functionLike" : "objectLike");
            definitions.put(definition, node);
            builder.addEdge(unit, node, Relation.HAS_MACRO_DEFINITION);
            builder.addEdge(node, new MacroToken(definition.nameRange(), definition.name(), 0), Relation.HAS_MACRO_NAME);
            for (int index = 0; index < definition.parameters().size(); index++) {
                final var parameter = definition.parameters().get(index);
                builder.addEdge(node, new MacroToken(parameter.range(), parameter.spelling(), index),
                    Relation.HAS_MACRO_PARAMETER);
            }
            for (int index = 0; index < definition.tokens().size(); index++) {
                final var token = definition.tokens().get(index);
                final var vertex = new MacroToken(token.range(), token.spelling(), index);
                written.put(token, vertex);
                builder.addEdge(node, vertex, Relation.HAS_MACRO_TOKEN);
            }
        }
        final Map<Fragment, MacroInvocation> invocations = new HashMap<>();
        final Map<MacroArguments.Call, MacroInvocation> calls = new IdentityHashMap<>();
        final Map<MacroArguments.Call, List<MacroToken>> arguments = new IdentityHashMap<>();
        final var recorded = Collections.newSetFromMap(new IdentityHashMap<MacroArguments.Call, Boolean>());
        final var collected = new ArrayList<>(input.calls());
        recorded.addAll(collected);
        final var allExpansions = new ArrayList<>(input.expansions());
        final var directiveOwners = new IdentityHashMap<CppPreprocessor.Expansion, Node>();
        input.conditions().forEach(condition -> condition.expansions().forEach(expansion -> {
            allExpansions.add(expansion);
            directiveOwners.put(expansion, condition.directive());
        }));
        input.computedIncludes().forEach(include -> include.expansions().forEach(expansion -> {
            allExpansions.add(expansion);
            directiveOwners.put(expansion, include.directive());
        }));
        input.computedLines().forEach(line -> line.expansions().forEach(expansion -> {
            allExpansions.add(expansion);
            directiveOwners.put(expansion, line.directive());
        }));
        allExpansions.forEach(expansion -> expansion.traces().forEach(trace -> {
            if (trace.call() != null && recorded.add(trace.call())) {
                collected.add(trace.call());
            }
        }));
        final List<Runnable> pendingArgumentOrigins = new ArrayList<>();
        for (final var call : collected) {
            final var invocation = new MacroInvocation(call.range(), call.definition().name(),
                call.definition().parameters().size(), call.arguments().size(),
                call.issue() == null ? "collected" : call.issue(), call.operatorSpelling());
            invocations.put(call.range(), invocation);
            calls.put(call, invocation);
            builder.addEdge(unit, invocation, Relation.HAS_MACRO_INVOCATION);
            builder.addEdge(invocation, definitions.get(call.definition()), Relation.HAS_MACRO_DEFINITION);
            final List<MacroToken> raw = new ArrayList<>();
            arguments.put(call, raw);
            for (int index = 0; index < call.arguments().size(); index++) {
                final var range = call.arguments().get(index);
                final var pieces = call.generated().isEmpty() ? List.<CppPreprocessor.Emission>of()
                    : call.generated().get(index);
                final var argument = new MacroToken(range, call.generated().isEmpty() ? ((StringSource) range.source()).text(range)
                    : GeneratedOperatorRescan.spell(pieces), index);
                for (int occurrence = 0; occurrence < pieces.size(); occurrence++) {
                    final var piece = pieces.get(occurrence);
                    // In a mixed call a raw aggregate may have no physical span. Its individual input
                    // pieces can still carry their exact written ranges (or origin edges for synthesized pieces).
                    final var pieceRange = call.closing() == null ? range
                        : piece.generated() == null ? piece.written().range() : null;
                    final var emitted = new MacroToken(pieceRange, piece.spelling(), occurrence);
                    builder.addEdge(argument, emitted, Relation.HAS_MACRO_TOKEN);
                    pendingArgumentOrigins.add(() -> linkOrigins(builder, emitted, piece, written, arguments));
                }
                raw.add(argument);
                builder.addEdge(invocation, argument, Relation.HAS_MACRO_ARGUMENT);
            }
            if (call.closing() != null) {
                builder.addEdge(invocation, new MacroToken(call.closing(), ")", 0), Relation.HAS_MACRO_CLOSING);
            }
            if (call.issue() != null) {
                final var diagnostic = new Diagnostic(call.range(), Diagnostic.Phase.PREPROCESSING, Diagnostic.Severity.ERROR,
                    "preprocessing." + call.issue(), List.of(invocation.name(), String.valueOf(invocation.expected()),
                        String.valueOf(invocation.actual())));
                builder.addEdge(invocation, diagnostic, Relation.HAS_DIAGNOSTIC);
            }
        }
        // A generated operand can reference an earlier or nested detached call. Resolve after allocating all of them.
        pendingArgumentOrigins.forEach(Runnable::run);
        final var roots = new ArrayList<MacroExpansion>();
        final Map<Source, Map<Position, MacroToken>> emittedStrings = new IdentityHashMap<>();
        final Map<Source, Map<Position, List<MacroToken>>> sourceArguments = new IdentityHashMap<>();
        for (final var expansion : allExpansions) {
            final var rescan = new ArrayList<MacroExpansion>();
            for (final var trace : expansion.traces()) {
                final var node = new MacroExpansion(trace.invocation(), trace.definition().name(), trace.operatorSpelling());
                rescan.add(node);
                if (trace.definition().builtIn() && !definitions.containsKey(trace.definition())) {
                    final var builtIn = new MacroDefinition(null, trace.definition().name(), "builtIn");
                    definitions.put(trace.definition(), builtIn);
                    builder.addEdge(unit, builtIn, Relation.HAS_MACRO_DEFINITION);
                }
                // Resolve against the exact definition captured during scanning, not the table at EOF.
                builder.addEdge(node, definitions.get(trace.definition()), Relation.HAS_MACRO_DEFINITION);
                if (trace.parent() < 0) {
                    final var owner = directiveOwners.get(expansion);
                    // Directive operand expansions are provenance only; they never enter ordinary C++ syntax edits.
                    if (owner == null) {
                        roots.add(node);
                    }
                    builder.addEdge(owner == null ? unit : owner, node, Relation.HAS_MACRO_EXPANSION);
                } else {
                    builder.addEdge(rescan.get(trace.parent()), node, Relation.NESTED_MACRO_EXPANSION);
                }
                if (trace.call() != null) {
                    builder.addEdge(node, calls.get(trace.call()), Relation.HAS_MACRO_INVOCATION);
                }
            }
            for (int index = 0; index < expansion.emissions().size(); index++) {
                final var emission = expansion.emissions().get(index);
                final var token = new MacroToken(expansion.invocation(), emission.spelling(), index);
                builder.addEdge(rescan.getFirst(), token, Relation.HAS_MACRO_TOKEN);
                if (emission.trace() != 0) {
                    builder.addEdge(rescan.get(emission.trace()), token, Relation.HAS_MACRO_TOKEN);
                }
                final var parserToken = expansion.tokens().get(index);
                if (parserToken.kind() == CppToken.Kind.STRING_LITERAL || parserToken.kind() == CppToken.Kind.WIDE_STRING_LITERAL) {
                    emittedStrings.computeIfAbsent(parserToken.fragment().source(), ignored -> new IdentityHashMap<>())
                        .put(parserToken.fragment().begin(), token);
                }
                final var exactArguments = linkOrigins(builder, token, emission, written, arguments);
                if (!exactArguments.isEmpty()) {
                    sourceArguments.computeIfAbsent(parserToken.fragment().source(), ignored -> new IdentityHashMap<>())
                        .put(parserToken.fragment().begin(), exactArguments);
                }
            }
        }
        if (!roots.isEmpty() || !invocations.isEmpty()) {
            linkSyntax(builder, unit, input.expansions(), roots, invocations, sourceArguments, emittedStrings);
        }
    }

    private static List<MacroToken> linkOrigins(final Graph.Builder builder, final MacroToken token,
                                               final CppPreprocessor.Emission emission,
                                               final Map<CppPreprocessor.MacroToken, MacroToken> written,
                                               final Map<MacroArguments.Call, List<MacroToken>> arguments) {
        final var original = emission.definitionToken() ? written.get(emission.written())
            : written.computeIfAbsent(emission.written(), item -> new MacroToken(item.range(), item.spelling(), 0));
        builder.addEdge(token, original, Relation.MACRO_TOKEN_ORIGIN);
        final var ancestry = new ArrayDeque<CppPreprocessor.Emission>();
        ancestry.push(emission);
        final var seenTokens = Collections.newSetFromMap(new IdentityHashMap<CppPreprocessor.Emission, Boolean>());
        final var seenArguments = Collections.newSetFromMap(new IdentityHashMap<MacroToken, Boolean>());
        final List<MacroToken> exactArguments = new ArrayList<>();
        while (!ancestry.isEmpty()) {
            final var contributor = ancestry.pop();
            if (!seenTokens.add(contributor)) {
                continue;
            }
            if (contributor.argument() >= 0) {
                final var argument = arguments.get(contributor.call()).get(contributor.argument());
                if (seenArguments.add(argument)) {
                    exactArguments.add(argument);
                    builder.addEdge(token, argument, Relation.MACRO_ARGUMENT_ORIGIN);
                }
            }
            if (contributor.inputs().isEmpty() && contributor != emission) {
                final var exact = contributor.definitionToken() ? written.get(contributor.written())
                    : written.computeIfAbsent(contributor.written(),
                        item -> new MacroToken(item.range(), item.spelling(), 0));
                builder.addEdge(token, exact, Relation.MACRO_TOKEN_ORIGIN);
            }
            ancestry.addAll(contributor.inputs());
        }
        return exactArguments;
    }

    private static void linkSyntax(final Graph.Builder builder, final Node unit,
                                   final List<CppPreprocessor.Expansion> expansions,
                                   final List<MacroExpansion> roots, final Map<Fragment, MacroInvocation> invocations,
                                   final Map<Source, Map<Position, List<MacroToken>>> sourceArguments,
                                   final Map<Source, Map<Position, MacroToken>> emittedStrings) {
        // Expansion offsets are ordered within an occurrence, not across different files.
        final Map<Source, List<ExpansionRoot>> sections = new IdentityHashMap<>();
        for (int index = 0; index < expansions.size(); index++) {
            final var expansion = expansions.get(index);
            sections.computeIfAbsent(expansion.invocation().source(), ignored -> new ArrayList<>())
                .add(new ExpansionRoot(expansion, roots.get(index)));
        }
        final var pending = new ArrayDeque<Node>();
        final var seen = Collections.newSetFromMap(new IdentityHashMap<Node, Boolean>());
        pending.push(unit);
        while (!pending.isEmpty()) {
            final Node node = pending.pop();
            if (!seen.add(node)) {
                continue;
            }
            if (node != unit) {
                node.fragment().ifPresent(range -> {
                    // Equal physical spans can have distinct token starts. Do not infer argument ownership by containment.
                    sourceArguments.getOrDefault(range.source(), Map.of()).getOrDefault(range.begin(), List.of()).forEach(argument ->
                        builder.addEdge(node, argument, Relation.MACRO_ARGUMENT_ORIGIN));
                    final var emitted = emittedStrings.getOrDefault(range.source(), Map.of()).get(range.begin());
                    if (emitted != null && (node instanceof StringLiteralPart
                        || node instanceof StringLiteral literal && literal.parts().isEmpty())) {
                        builder.addEdge(node, emitted, Relation.STRING_PART_ORIGIN);
                    }
                    if ((node instanceof PendingMacroExpression || node instanceof ErrorExpression)
                        && invocations.containsKey(range)) {
                        builder.addEdge(node, invocations.get(range), Relation.HAS_MACRO_INVOCATION);
                    }
                    // Composite syntax includes operator tokens; containment retains their expansion too.
                    final var section = sections.getOrDefault(range.source(), List.of());
                    for (int index = firstAt(section, range.begin().offset()); index < section.size(); index++) {
                        final var item = section.get(index);
                        final var expansion = item.expansion();
                        if (expansion.invocation().begin().offset() >= range.end().offset()) {
                            break;
                        }
                        if (!expansion.tokens().isEmpty() && expansion.invocation().source() == range.source()
                            && expansion.invocation().end().offset() <= range.end().offset()) {
                            builder.addEdge(node, item.root(), Relation.HAS_MACRO_EXPANSION);
                        }
                    }
                });
            }
            node.type().children().forEach(role -> pending.addAll(node.children(role.tag())));
        }
    }

    private record ExpansionRoot(CppPreprocessor.Expansion expansion, MacroExpansion root) {
    }

    private static int firstAt(final List<ExpansionRoot> expansions, final int offset) {
        int low = 0;
        int high = expansions.size();
        while (low < high) {
            final int mid = low + (high - low) / 2;
            if (expansions.get(mid).expansion().invocation().begin().offset() < offset) {
                low = mid + 1;
            } else {
                high = mid;
            }
        }
        return low;
    }
}
