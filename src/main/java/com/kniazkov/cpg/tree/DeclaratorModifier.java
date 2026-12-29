/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.tree;

/** A written prefix or direct suffix interpreted in recursive base-to-name order. */
public sealed interface DeclaratorModifier extends Node permits DeclaratorOperator, DeclaratorSuffix { }
