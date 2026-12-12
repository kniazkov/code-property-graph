/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

/** Canonical typed property keys shared by the built-in tree nodes. */
public final class Properties {

    /** The name written for a declaration, function, or reference. */
    public static final Property<String> NAME = new Property<>(Identifiers.NAME, String.class);
    /** The type name written in a declaration. */
    public static final Property<String> TYPE_NAME = new Property<>(Identifiers.TYPE, String.class);
    /** The return type name as written, not the result of analysis. */
    public static final Property<String> RETURN_TYPE_NAME =
        new Property<>(Identifiers.RETURN_TYPE, String.class);
    /** The value of an integer literal. */
    public static final Property<Integer> VALUE = new Property<>(Identifiers.VALUE, Integer.class);

    /** Whether a written base type or pointer level is const-qualified. */
    public static final Property<Boolean> CONST = new Property<>(Identifiers.CONST, Boolean.class);
    /** The original spelling of the declaration's base type specifiers. */
    public static final Property<String> TYPE_SPELLING =
        new Property<>(Identifiers.TYPE_SPELLING, String.class);

    /** The written operator that selects a member. */
    public static final Property<String> ACCESS = new Property<>(Identifiers.ACCESS, String.class);

    private Properties() {
    }
}
