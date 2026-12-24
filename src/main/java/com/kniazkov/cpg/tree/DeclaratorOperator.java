/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.tree;

/** One written prefix operator in a recursively grouped object declarator. */
public sealed interface DeclaratorOperator extends DeclaratorModifier permits PointerSpecifier, ReferenceSpecifier { }
