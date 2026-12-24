/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.Set;

/** The abstract syntax slot of a written init-declarator or an error in that slot. */
public final class InitDeclaratorOccurrenceType implements AbstractType {
    public static final InitDeclaratorOccurrenceType INSTANCE = new InitDeclaratorOccurrenceType();
    private static final Set<AbstractType> PARENTS = Set.of(NodeType.INSTANCE);

    private InitDeclaratorOccurrenceType() { }

    @Override public String name() { return Identifiers.INIT_DECLARATOR_OCCURRENCE; }
    @Override public Set<AbstractType> parents() { return PARENTS; }
}
