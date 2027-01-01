/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Scope;

/** Verified occurrence of a class name; the syntax node itself remains its identity. */
record ClassOccurrence(Node syntax, Scope owner, String key, String name, int boundary) { }
