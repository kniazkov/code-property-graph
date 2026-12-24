/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

/** Explicit C++03 storage-class syntax; not a computed storage duration or linkage. */
public enum StorageClass {

    AUTO, REGISTER, STATIC, EXTERN, MUTABLE;

    /** Looks up a stable serialized name without accepting an invented class. */
    public static StorageClass fromProperty(final String text) {
        for (final StorageClass value : values()) {
            if (value.name().equals(text)) {
                return value;
            }
        }
        return null;
    }
}
