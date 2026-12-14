/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.List;

/** A syntax occurrence with competing parses, none selected by the parser. */
public interface AlternativeNode extends Node {

    /** Returns the candidate subtree roots; they are not committed syntax. */
    List<? extends Node> alternatives();
}
