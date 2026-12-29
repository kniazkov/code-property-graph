/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Constructor;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.FunctionSuffix;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Parameter;
import java.util.List;

/** Shared structural rule for the parameter scope and the outermost function body. */
final class ParameterScopeRules {

    private ParameterScopeRules() { }

    static Node callableOwner(final Graph graph, final Node parameter) {
        final Node owner = graph.parent(parameter).orElse(null);
        return owner instanceof FunctionSuffix suffix ? suffixOwner(graph, suffix) : owner;
    }

    /** Only the name-adjacent suffix shares the callable scope; others are prototypes. */
    static Node suffixOwner(final Graph graph, final FunctionSuffix suffix) {
        for (Node current = graph.parent(suffix).orElse(null); current != null;
             current = graph.parent(current).orElse(null)) {
            if (current instanceof Function function) {
                return function.suffix().orElse(null) == suffix ? function : suffix;
            }
            if (current instanceof Constructor constructor) {
                return constructor.suffix().orElse(null) == suffix ? constructor : suffix;
            }
            if (current instanceof Parameter || current instanceof FunctionSuffix || current instanceof Declarator) {
                break;
            }
        }
        return suffix;
    }

    static boolean recursive(final Graph graph, final FunctionSuffix suffix) {
        return suffixOwner(graph, suffix) == suffix;
    }

    static List<Parameter> parameters(final Node owner) {
        return switch (owner) {
            case Function function -> function.parameters();
            case Constructor constructor -> constructor.parameters();
            case FunctionSuffix suffix -> suffix.parameters();
            case null, default -> List.of();
        };
    }

    static Block body(final Node owner) {
        return switch (owner) {
            case Function function -> function.bodyOptional().orElse(null);
            case Constructor constructor -> constructor.body();
            case null, default -> null;
        };
    }

    static boolean redeclaresParameter(final Graph graph, final Function function) {
        if (function.bodyOptional().isPresent() || !(graph.parent(function).orElse(null) instanceof Block block)) {
            return false;
        }
        final Node enclosing = graph.parent(block).orElse(null);
        return body(enclosing) == block && parameters(enclosing).stream()
            .anyMatch(parameter -> parameter.name().filter(function.name()::equals).isPresent());
    }

    static boolean redeclaresParameter(final Graph graph, final Declarator declarator) {
        final var group = graph.parent(declarator).orElse(null);
        if (!(group instanceof Declaration) || !(graph.parent(group).orElse(null) instanceof Block block)) {
            return false;
        }
        final var owner = graph.parent(block).orElse(null);
        // A nested block may legally shadow a parameter. Only the definition's
        // own outermost block is paired with the parameter scope by C++03.
        return body(owner) == block && parameters(owner).stream()
            .anyMatch(parameter -> parameter.name().filter(declarator.name()::equals).isPresent());
    }
}
