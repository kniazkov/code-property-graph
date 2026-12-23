/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.Set;

/** The common abstract type for syntax occurrences admitted as declarations at unit scope. */
public final class DeclarationOccurrenceType implements AbstractType {
    public static final DeclarationOccurrenceType INSTANCE = new DeclarationOccurrenceType();
    private static final Set<AbstractType> PARENTS = Set.of(NodeType.INSTANCE);

    private DeclarationOccurrenceType() { }

    @Override public String name() { return Identifiers.DECLARATION_OCCURRENCE; }
    @Override public Set<AbstractType> parents() { return PARENTS; }
}
