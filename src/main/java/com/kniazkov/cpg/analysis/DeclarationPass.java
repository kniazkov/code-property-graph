/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.cpp.CppLexer;
import com.kniazkov.cpg.parser.cpp.CppToken;
import com.kniazkov.cpg.parser.cpp.CppToken.Kind;
import com.kniazkov.cpg.tree.AlternativeNode;
import com.kniazkov.cpg.tree.Constructor;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Parameter;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Registers declarations in already-computed lexical scopes, without resolving any name uses. */
public final class DeclarationPass implements Pass {

    @Override
    public void run(final Graph input, final Writer writer) {
        final Map<StringSource, List<CppToken>> tokens = new IdentityHashMap<>();
        final var pending = new ArrayDeque<Node>();
        pending.push(input.root());
        while (!pending.isEmpty()) {
            final Node node = pending.pop();
            // A recovered slot is not a declared entity. Only valid declarators
            // inherit the explicit specifiers from their single structural group.
            if (node instanceof Declarator) {
                input.parent(node).filter(Declaration.class::isInstance).map(Declaration.class::cast).ifPresent(group -> {
                    group.storageClass().ifPresent(storage -> writer.addProperty(node, Properties.STORAGE_CLASS, storage.name()));
                    // These describe the shared base, not the outermost pointer
                    // itself. Qualified computed types remain a separate pass.
                    if (group.isConst()) {
                        writer.addProperty(node, Properties.BASE_CONST, true);
                    }
                    if (group.isVolatile()) {
                        writer.addProperty(node, Properties.BASE_VOLATILE, true);
                    }
                    if (group.isTypedef()) {
                        writer.addProperty(node, Properties.TYPEDEF, true);
                    }
                });
            }
            final Optional<String> name = name(node);
            if (name.isPresent()) {
                // A function and class declare their names in the enclosing scope, not their own.
                input.parent(node).flatMap(input::scope).ifPresent(owner -> {
                    writer.addEdge(owner, node, Relation.DECLARES);
                    point(node, name.orElseThrow(), tokens).ifPresent(offset ->
                        writer.addProperty(node, Properties.DECLARATION_OFFSET, offset));
                });
            }
            final List<? extends Node> alternatives = node instanceof AlternativeNode choice
                ? choice.alternatives() : List.of();
            final var roles = new ArrayList<>(node.type().children());
            for (final var role : roles.reversed()) {
                for (final Node child : node.children(role.tag()).reversed()) {
                    if (alternatives.stream().noneMatch(candidate -> candidate == child)) {
                        pending.push(child);
                    }
                }
            }
        }
    }

    private static Optional<String> name(final Node node) {
        return switch (node) {
            case Declarator declarator -> Optional.of(declarator.name());
            case CppClass clazz -> Optional.of(clazz.name());
            case Function function -> Optional.of(function.name());
            case Constructor ctor -> Optional.of(ctor.name());
            case Parameter parameter -> parameter.name();
            default -> Optional.empty();
        };
    }

    private static Optional<Integer> point(final Node node, final String name,
                                           final Map<StringSource, List<CppToken>> cache) {
        final Fragment range = node.fragment().orElse(null);
        if (range == null || !(range.source() instanceof StringSource source)) {
            return Optional.empty();
        }
        // Reuse the same physical token coordinates even when a name spans a line splice.
        final List<CppToken> tokens = cache.computeIfAbsent(source, input -> CppLexer.lex(input).tokens());
        final int start = firstToken(tokens, range.begin().offset());
        final int end = firstToken(tokens, range.end().offset());
        for (int index = start; index < end; index++) {
            final CppToken token = tokens.get(index);
            if (token.kind() != Kind.IDENTIFIER || !token.nameSpelling().equals(name)) {
                continue;
            }
            if (node instanceof Function || node instanceof Constructor) {
                // The result type can have the same spelling; only the name opens the parameter list.
                if (index + 1 < end && tokens.get(index + 1).kind() == Kind.LEFT_PAREN) {
                    return callablePoint(tokens, index + 1, end);
                }
            } else if (!(node instanceof Parameter) || index + 1 == end) {
                // In this grammar variable declarators end at their names, before initialization.
                return Optional.of(token.fragment().end().offset());
            }
        }
        return Optional.empty();
    }

    private static Optional<Integer> callablePoint(final List<CppToken> tokens, final int start, final int end) {
        int depth = 0;
        for (int index = start; index < end; index++) {
            final CppToken token = tokens.get(index);
            if (token.kind() == Kind.LEFT_PAREN) {
                depth++;
            } else if (token.kind() == Kind.RIGHT_PAREN && --depth == 0) {
                final CppToken last = index + 1 < end && tokens.get(index + 1).kind() == Kind.CONST
                    ? tokens.get(index + 1) : token;
                return Optional.of(last.fragment().end().offset());
            }
        }
        return Optional.empty();
    }

    private static int firstToken(final List<CppToken> tokens, final int offset) {
        int low = 0;
        int high = tokens.size();
        while (low < high) {
            final int middle = (low + high) >>> 1;
            if (tokens.get(middle).fragment().begin().offset() < offset) {
                low = middle + 1;
            } else {
                high = middle;
            }
        }
        return low;
    }
}
