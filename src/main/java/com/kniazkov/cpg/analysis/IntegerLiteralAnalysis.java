/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.parser.cpp.CppIntegerLiteralForm;
import com.kniazkov.cpg.parser.cpp.CppTargetDataModel;
import com.kniazkov.cpg.tree.ComputedType.Kind;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Properties;
import java.util.List;
import java.util.Optional;

/** Selects the first representable candidate in the original C++03 integer-literal table. */
final class IntegerLiteralAnalysis {
    private static final List<CppIntegralType> DECIMAL = List.of(CppIntegralType.INT, CppIntegralType.LONG);
    private static final List<CppIntegralType> NON_DECIMAL = List.of(CppIntegralType.INT, CppIntegralType.UNSIGNED_INT,
        CppIntegralType.LONG, CppIntegralType.UNSIGNED_LONG);
    private static final List<CppIntegralType> UNSIGNED = List.of(CppIntegralType.UNSIGNED_INT, CppIntegralType.UNSIGNED_LONG);
    private static final List<CppIntegralType> LONG = List.of(CppIntegralType.LONG, CppIntegralType.UNSIGNED_LONG);
    private static final List<CppIntegralType> UNSIGNED_LONG = List.of(CppIntegralType.UNSIGNED_LONG);

    private IntegerLiteralAnalysis() {
    }

    /** Distinguishes exhausted known candidates from a literal whose written form is unproved. */
    record Selection(CppTargetDataModel model, CppIntegralType selected, List<CppIntegralType> candidates) {
        boolean unrepresentable() {
            return selected == null && !candidates.isEmpty();
        }

        Optional<Kind> kind() {
            return Optional.ofNullable(selected).map(type -> switch (type) {
                case INT -> Kind.INT;
                case UNSIGNED_INT -> Kind.UNSIGNED_INT;
                case LONG -> Kind.LONG;
                case UNSIGNED_LONG -> Kind.UNSIGNED_LONG;
                default -> throw new IllegalArgumentException("Not an integer-literal candidate: " + type);
            });
        }
    }

    static Selection inspect(final Graph graph, final IntegerLiteral literal) {
        final CppTargetDataModel model = TypePool.model(graph, literal);
        final Selection unknown = new Selection(model, null, List.of());
        if (literal.property(IntegerLiteral.SPELLING).isEmpty()) {
            // An old detached wide node contains a magnitude but no evidence of base or suffix.
            // Preserve the legacy unknown type instead of inventing a source spelling for it.
            if (literal.property(Properties.VALUE).isEmpty()) {
                return unknown;
            }
            if (literal.exactValue().signum() < 0) {
                // Historical signed synthetic int nodes do not represent written negative literals.
                return literal.exactValue().bitLength() < model.intBits()
                    ? new Selection(model, CppIntegralType.INT, List.of()) : unknown;
            }
        }
        final CppIntegerLiteralForm form;
        try {
            form = CppIntegerLiteralForm.parse(literal.spelling());
        } catch (final CppIntegerLiteralForm.Invalid invalid) {
            return unknown;
        }
        if (!form.magnitude().equals(literal.exactValue())) {
            return unknown;
        }
        final List<CppIntegralType> candidates = switch (form.suffix()) {
            case NONE -> form.base() == CppIntegerLiteralForm.Base.DECIMAL ? DECIMAL : NON_DECIMAL;
            case UNSIGNED -> UNSIGNED;
            case LONG -> LONG;
            case UNSIGNED_LONG -> UNSIGNED_LONG;
        };
        for (final CppIntegralType candidate : candidates) {
            final var layout = candidate.layout(model).orElseThrow();
            final int magnitudeBits = layout.bits() - (layout.signedness() == CppIntegralType.Signedness.SIGNED ? 1 : 0);
            // A nonnegative value fits precisely when its significant bits fit the value bits.
            // Do not allocate a huge BigInteger boundary merely to inspect a configured width.
            if (form.magnitude().bitLength() <= magnitudeBits) {
                return new Selection(model, candidate, candidates);
            }
        }
        // A verified source form has exhausted its actual candidate types, not a guessed host range.
        return new Selection(model, null, candidates);
    }

    static boolean definiteInt(final Graph graph, final IntegerLiteral literal) {
        // Existing CONSTANT_VALUE is an Integer. Do not narrow a valid wider target int,
        // nor evaluate unsigned/long arithmetic as signed int before its own analysis exists.
        return literal.property(Properties.VALUE).isPresent() && inspect(graph, literal).selected() == CppIntegralType.INT;
    }
}
