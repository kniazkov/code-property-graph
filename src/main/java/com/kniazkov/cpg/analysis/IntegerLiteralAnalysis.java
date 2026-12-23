/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.parser.cpp.CppIntegerLiteralForm;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Properties;

/** The conservative signed-int subset available before target literal type selection. */
final class IntegerLiteralAnalysis {
    private IntegerLiteralAnalysis() {
    }

    static boolean definiteInt(final Graph graph, final IntegerLiteral literal) {
        if (literal.property(Properties.VALUE).isEmpty()
            || literal.exactValue().bitLength() >= TypePool.model(graph, literal).intBits()) {
            return false;
        }
        final var written = literal.property(IntegerLiteral.SPELLING);
        if (written.isEmpty()) {
            // Legacy small decimal/synthetic int nodes have no spelling property.
            return true;
        }
        try {
            final var form = CppIntegerLiteralForm.parse(written.orElseThrow());
            // Every unsuffixed base chooses int first, provided the magnitude fits that target.
            // All other choices (including a small unsigned/long literal) wait for the type-selection pass.
            return form.suffix() == CppIntegerLiteralForm.Suffix.NONE && form.magnitude().equals(literal.exactValue());
        } catch (final CppIntegerLiteralForm.Invalid invalid) {
            // A historical synthetic spelling need not be a valid C++03 literal.
            return false;
        }
    }
}
