/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser;

import com.kniazkov.cpg.tree.Diagnostic.Severity;
import java.util.Objects;

/** Controls diagnostic reporting, independently of which analysis results are requested. */
public enum DiagnosticLevel {
    /** Suppress optional diagnostic publication or presentation. */
    OFF,
    /** Report errors only. */
    ERROR,
    /** Report warnings and errors. */
    WARNING,
    /** Report informational messages, warnings, and errors. */
    INFO;

    /** Whether a report with this severity passes the threshold. */
    public boolean accepts(final Severity severity) {
        Objects.requireNonNull(severity, "severity");
        return switch (this) {
            case OFF -> false;
            case ERROR -> severity == Severity.ERROR;
            case WARNING -> severity == Severity.ERROR || severity == Severity.WARNING;
            case INFO -> true;
        };
    }
}
