/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser;

/** Controls diagnostic reporting, independently of which analysis results are requested. */
public enum DiagnosticLevel {
    /** Suppress diagnostics. */
    OFF,
    /** Report errors only. */
    ERROR,
    /** Report warnings and errors. */
    WARNING,
    /** Report informational messages, warnings, and errors. */
    INFO
}
