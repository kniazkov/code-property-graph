/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

/** Immutable qualifier set for one type level, ordered by set inclusion rather than enum order. */
public enum CvQualifiers {

    NONE(false, false),
    CONST(true, false),
    VOLATILE(false, true),
    CONST_VOLATILE(true, true);

    private final boolean constQualified;
    private final boolean volatileQualified;

    CvQualifiers(final boolean constQualified, final boolean volatileQualified) {
        this.constQualified = constQualified;
        this.volatileQualified = volatileQualified;
    }

    public static CvQualifiers of(final boolean constQualified, final boolean volatileQualified) {
        return constQualified ? volatileQualified ? CONST_VOLATILE : CONST
            : volatileQualified ? VOLATILE : NONE;
    }

    public boolean isConst() {
        return constQualified;
    }

    public boolean isVolatile() {
        return volatileQualified;
    }

    /** True if this set is at least as qualified as the other set. */
    public boolean includes(final CvQualifiers other) {
        return (!other.constQualified || constQualified) && (!other.volatileQualified || volatileQualified);
    }

    /** Reapplying an already present qualifier does not create a new semantic type. */
    public CvQualifiers union(final CvQualifiers other) {
        return of(constQualified || other.constQualified, volatileQualified || other.volatileQualified);
    }
}
