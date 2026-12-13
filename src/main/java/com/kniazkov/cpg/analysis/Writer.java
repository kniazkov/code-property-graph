/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Property;

/**
 * Adds analysis results, without access to the root or to snapshot creation.
 */
public interface Writer {

    /**
     * Adds a semantic relation from source to target.
     *
     * @param source the relation source
     * @param target the relation target
     * @param relation the relation kind
     */
    void addEdge(Node source, Node target, Relation relation);

    /**
     * Attaches a diagnostic without altering the reported node or its child roles.
     *
     * @param source the node the diagnostic concerns
     * @param diagnostic the detached diagnostic
     */
    default void addDiagnostic(final Node source, final Diagnostic diagnostic) {
        addEdge(source, diagnostic, Relation.HAS_DIAGNOSTIC);
    }

    /**
     * Adds a graph property, using the same conflict rules as {@link Graph.Builder}.
     *
     * @param node the property owner
     * @param key the property key
     * @param value the property value
     * @param <T> the property value type
     */
    <T> void addProperty(Node node, Property<T> key, T value);
}
