/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

/** Canonical typed property keys shared by the built-in tree nodes. */
public final class Properties {

    /** The name written for a declaration, function, or reference. */
    public static final Property<String> NAME_PROPERTY = new Property<>(Identifiers.NAME, String.class);
    /** The type name written in a declaration. */
    public static final Property<String> TYPE_NAME_PROPERTY = new Property<>(Identifiers.TYPE, String.class);
    /** The return type name as written, not the result of analysis. */
    public static final Property<String> RETURN_TYPE_NAME_PROPERTY =
        new Property<>(Identifiers.RETURN_TYPE, String.class);
    /** The value of an integer literal. */
    public static final Property<Integer> VALUE_PROPERTY = new Property<>(Identifiers.VALUE, Integer.class);

    private Properties() {
    }
}
