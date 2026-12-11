/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;

/**
 * Declares an independent executable and its required and produced scoped results.
 * The executable is bound to its scope by its caller; it never invokes other passes.
 */
record PassContract(String name, List<ScopedResult> requires, List<ScopedResult> provides, Pass pass) {

    PassContract {
        if (Objects.requireNonNull(name, "name").isBlank()) {
            throw new IllegalArgumentException("Pass name is blank");
        }
        requires = List.copyOf(new LinkedHashSet<>(requires));
        provides = List.copyOf(new LinkedHashSet<>(provides));
        if (provides.isEmpty()) {
            throw new IllegalArgumentException("Pass " + name + " provides no analysis results");
        }
        Objects.requireNonNull(pass, "pass");
    }
}
