/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.List;
import java.util.Map;

/**
 * A node of the code property graph.
 *
 * <p>This interface is immutable: the state of a node cannot change after the
 * node has been created.</p>
 */
public interface Node {

    /**
     * Returns the type of this node.
     *
     * @return the node type
     */
    Type type();

    /**
     * Returns the source fragment covered by this node.
     *
     * @return the source fragment
     */
    Fragment fragment();

    /**
     * Returns the properties of this node as an immutable map.
     *
     * <p>Every property value is represented as a string, even when the
     * underlying value is not a string. The set of properties may be empty.</p>
     *
     * @return an immutable map of property names to values
     */
    Map<String, String> properties();

    /**
     * Returns the child nodes with the given tag.
     *
     * <p>Returns an empty list if there are no children or no child with the
     * given tag.</p>
     *
     * @param tag the child tag
     * @return the matching child nodes, possibly empty
     */
    List<Node> children(String tag);
}
