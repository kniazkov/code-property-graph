/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.Set;

/** The abstract tree type shared by all call expressions. */
public final class CallType implements AbstractType {

    /** The singleton abstract type. */
    public static final CallType INSTANCE = new CallType();

    private static final Set<AbstractType> PARENTS = Set.of(ExpressionType.INSTANCE);

    private CallType() {
    }

    @Override
    public String name() {
        return Identifiers.CALL;
    }

    @Override
    public Set<AbstractType> parents() {
        return PARENTS;
    }
}
