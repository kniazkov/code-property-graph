/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.visualization;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.AbstractType;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Type;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Immutable selection criteria. Depth zero includes the selected roots themselves. */
public record ViewOptions(Template template, Set<Relation> relations, AbstractType rootType,
                          List<Filter> properties, int maxDepth) {
    public enum Template { FULL, OUTLINE, SUBTREES }
    public record Filter(String name, String value) { }

    public ViewOptions {
        Objects.requireNonNull(template);
        relations = Set.copyOf(relations);
        properties = List.copyOf(properties);
        if (maxDepth < 0) {
            throw new IllegalArgumentException("Negative subtree depth");
        }
    }

    public static ViewOptions full(Set<Relation> relations) {
        return new ViewOptions(Template.FULL, relations, null, List.of(), Integer.MAX_VALUE);
    }

    boolean rootMatches(Graph graph, Node node) {
        if (rootType == null && properties.isEmpty()) {
            return node == graph.root();
        }
        if (rootType instanceof Type concrete && node.type() != concrete) {
            return false;
        }
        if (rootType != null && !node.type().isSubtypeOf(rootType)) {
            return false;
        }
        var values = graph.properties(node);
        return properties.stream().allMatch(filter -> values.entrySet().stream()
            .anyMatch(e -> e.getKey().name().equals(filter.name()) && e.getValue().toString().equals(filter.value())));
    }
}
