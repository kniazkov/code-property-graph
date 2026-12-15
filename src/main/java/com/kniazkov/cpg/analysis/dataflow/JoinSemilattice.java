/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis.dataflow;

/**
 * A language-independent abstract domain with a least element and pairwise least upper bounds.
 * Operations must not mutate their operands. States equal in the order must compare equal by
 * {@link Object#equals(Object)}, so a solver can detect stabilization.
 *
 * @param <S> the immutable state type
 */
public interface JoinSemilattice<S> {

    /** Returns the least abstract state. */
    S bottom();

    /** Returns whether the first state is below or equal to the second. */
    boolean lessOrEqual(S left, S right);

    /** Returns the least state that is above or equal to both inputs. */
    S join(S left, S right);
}
