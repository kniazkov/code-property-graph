/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.For;
import com.kniazkov.cpg.tree.If;
import com.kniazkov.cpg.tree.While;
import com.kniazkov.cpg.tree.Node;
import java.util.stream.Stream;

/** Structural pairing of a statement header and its outermost controlled declarations. */
final class ControlledScopeRules {

    private ControlledScopeRules() { }

    /** An unbraced declaration in a controlled statement has its own implicit scope. */
    static boolean controlledDeclaration(final Graph graph, final Node node) {
        return node instanceof Declaration && controlledBy(graph.parent(node).orElse(null), node);
    }

    private static boolean controlledBy(final Node control, final Node statement) {
        return switch (control) {
            case If branch -> branch.thenBranch() == statement || branch.elseBranch().orElse(null) == statement;
            case For loop -> loop.body() == statement;
            case While loop -> loop.body() == statement;
            case null, default -> false;
        };
    }

    static boolean redeclaresHeader(final Graph graph, final Declarator declarator) {
        final Node group = graph.parent(declarator).orElse(null);
        if (!(group instanceof Declaration)) return false;
        final Node statement = graph.parent(group).orElse(null);
        if (statement instanceof Block block) {
            final Node control = graph.parent(block).orElse(null);
            return controlledBy(control, block) && declares(control, declarator.name());
        }
        return controlledBy(statement, group) && declares(statement, declarator.name());
    }

    static boolean redeclaresInitializer(final Graph graph, final Declarator declarator) {
        final Node group = graph.parent(declarator).orElse(null);
        if (!(group instanceof Declaration) || !(graph.parent(group).orElse(null) instanceof For loop)
            || loop.conditionDeclaration().orElse(null) != group) return false;
        return initializer(loop).anyMatch(other -> other.name().equals(declarator.name()));
    }

    private static boolean declares(final Node control, final String name) {
        final Stream<Declarator> declarations = switch (control) {
            case If branch -> branch.conditionDeclaration().stream().flatMap(group -> group.declarators().stream());
            case While loop -> loop.conditionDeclaration().stream().flatMap(group -> group.declarators().stream());
            case For loop -> Stream.concat(initializer(loop),
                loop.conditionDeclaration().stream().flatMap(group -> group.declarators().stream()));
            case null, default -> Stream.empty();
        };
        return declarations.anyMatch(declarator -> declarator.name().equals(name));
    }

    private static Stream<Declarator> initializer(final For loop) {
        return loop.initializer().stream().filter(Declaration.class::isInstance)
            .map(Declaration.class::cast).flatMap(group -> group.declarators().stream());
    }
}
