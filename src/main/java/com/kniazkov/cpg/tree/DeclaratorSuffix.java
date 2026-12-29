/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.tree;

/** One written direct-declarator suffix, in source order at its own recursive level. */
public sealed interface DeclaratorSuffix extends DeclaratorModifier permits ArraySpecifier, FunctionSuffix { }
