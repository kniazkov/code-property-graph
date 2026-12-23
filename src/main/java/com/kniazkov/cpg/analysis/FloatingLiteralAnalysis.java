/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.parser.cpp.CppFloatingFormat;
import com.kniazkov.cpg.tree.ComputedType.Kind;
import com.kniazkov.cpg.tree.FloatingLiteral;
import java.math.BigInteger;

/** Exact decimal-to-binary conversion for the chosen finite round-to-nearest, ties-to-even profile. */
final class FloatingLiteralAnalysis {
    private static final BigInteger TEN = BigInteger.TEN;

    private FloatingLiteralAnalysis() { }

    /** The rounded value is coefficient * 2^exponent. Zero always uses exponent zero. */
    record Value(BigInteger coefficient, int exponent) { }

    record Selection(Kind kind, CppFloatingFormat format, Value value, String reason) {
        boolean outOfRange() { return reason != null; }
    }

    static Selection inspect(final Graph graph, final FloatingLiteral literal) {
        final var format = TypePool.model(graph, literal).floatingProfile().format(literal.precision());
        final Kind kind = switch (literal.precision()) {
            case FLOAT -> Kind.FLOAT;
            case DOUBLE -> Kind.DOUBLE;
            case LONG_DOUBLE -> Kind.LONG_DOUBLE;
        };
        if (!format.known()) {
            return new Selection(kind, format, null, null);
        }
        final String digits = literal.mantissa().replace(".", "");
        int first = 0;
        while (first < digits.length() && digits.charAt(first) == '0') {
            first++;
        }
        if (first == digits.length()) {
            return new Selection(kind, format, new Value(BigInteger.ZERO, 0), null);
        }
        final BigInteger scale = literal.decimalExponent();
        final BigInteger decimalOrder = scale.add(BigInteger.valueOf(digits.length() - first - 1L));
        // Conservative logarithm-free bounds: for positive decimal orders, 10^n >= 2^n,
        // and for negative orders the inequality reverses. This disposes of enormous exponent
        // spellings before converting the scale to an int or constructing a power of ten.
        if (decimalOrder.compareTo(BigInteger.valueOf(format.maximumExponent() + 1L)) >= 0) {
            return new Selection(kind, format, null, "aboveMaximum");
        }
        if (decimalOrder.compareTo(BigInteger.valueOf(format.minimumScale() - 1L)) < 0) {
            return new Selection(kind, format, null, "belowMinimum");
        }
        // Remaining scale is bounded by the input's mantissa length plus the finite target order.
        final int decimalScale = scale.intValueExact();
        final BigInteger significand = new BigInteger(digits.substring(first));
        final BigInteger numerator = decimalScale >= 0 ? significand.multiply(TEN.pow(decimalScale)) : significand;
        final BigInteger denominator = decimalScale < 0 ? TEN.pow(-decimalScale) : BigInteger.ONE;
        final BigInteger maxCoefficient = BigInteger.ONE.shiftLeft(format.precision()).subtract(BigInteger.ONE);
        if (compare(numerator, denominator, maxCoefficient, format.maximumScale()) > 0) {
            return new Selection(kind, format, null, "aboveMaximum");
        }
        if (compare(numerator, denominator, BigInteger.ONE, format.minimumScale()) < 0) {
            return new Selection(kind, format, null, "belowMinimum");
        }

        int binaryOrder = numerator.bitLength() - denominator.bitLength();
        if (compare(numerator, denominator, BigInteger.ONE, binaryOrder) < 0) {
            binaryOrder--;
        }
        int exponent = Math.max(binaryOrder - format.precision() + 1, format.minimumScale());
        final BigInteger scaledNumerator = exponent < 0 ? numerator.shiftLeft(-exponent) : numerator;
        final BigInteger scaledDenominator = exponent > 0 ? denominator.shiftLeft(exponent) : denominator;
        final BigInteger[] quotient = scaledNumerator.divideAndRemainder(scaledDenominator);
        BigInteger coefficient = quotient[0];
        final int half = quotient[1].shiftLeft(1).compareTo(scaledDenominator);
        // Exactly halfway: an odd retained coefficient rounds upward; an even one stays.
        if (half > 0 || half == 0 && coefficient.testBit(0)) {
            coefficient = coefficient.add(BigInteger.ONE);
        }
        // Rounding a full-width coefficient may carry into the next exponent.
        if (coefficient.bitLength() > format.precision()) {
            coefficient = coefficient.shiftRight(1);
            exponent++;
        }
        return new Selection(kind, format, new Value(coefficient, exponent), null);
    }

    /** Compares a positive rational to coefficient * 2^exponent without floating point. */
    private static int compare(final BigInteger numerator, final BigInteger denominator,
                               final BigInteger coefficient, final int exponent) {
        final BigInteger right = denominator.multiply(coefficient);
        return exponent >= 0 ? numerator.compareTo(right.shiftLeft(exponent))
            : numerator.shiftLeft(-exponent).compareTo(right);
    }
}
