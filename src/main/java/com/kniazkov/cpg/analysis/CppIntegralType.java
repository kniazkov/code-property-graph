/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.CppTargetModels;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.cpp.CppTargetDataModel;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Node;
import java.math.BigInteger;
import java.util.Objects;
import java.util.Optional;

/**
 * C++03 integral type categories and the explicit signed/unsigned integer pairs.
 * This is a semantic profile, not a syntactic type descriptor or an interning key.
 */
public enum CppIntegralType {

    SIGNED_CHAR(Rank.CHAR, Signedness.SIGNED),
    UNSIGNED_CHAR(Rank.CHAR, Signedness.UNSIGNED),
    SHORT(Rank.SHORT, Signedness.SIGNED),
    UNSIGNED_SHORT(Rank.SHORT, Signedness.UNSIGNED),
    INT(Rank.INT, Signedness.SIGNED),
    UNSIGNED_INT(Rank.INT, Signedness.UNSIGNED),
    LONG(Rank.LONG, Signedness.SIGNED),
    UNSIGNED_LONG(Rank.LONG, Signedness.UNSIGNED),
    BOOL(null, null),
    CHAR(null, null),
    WCHAR_T(null, null),
    ENUMERATION(null, null);

    /** The four explicit integer ranks, independently of their target widths. */
    public enum Rank {
        CHAR(1), SHORT(2), INT(3), LONG(4);

        private final int order;

        Rank(final int order) {
            this.order = order;
        }

        /** The stable relative rank of the explicit integer types. */
        public int order() {
            return order;
        }

        private int bits(final CppTargetDataModel model) {
            return switch (this) {
                case CHAR -> model.charBits();
                case SHORT -> model.shortBits();
                case INT -> model.intBits();
                case LONG -> model.longBits();
            };
        }
    }

    /** Signedness of the explicit integer types, independent of plain char. */
    public enum Signedness {
        SIGNED, UNSIGNED
    }

    private final Rank rank;
    private final Signedness signedness;

    CppIntegralType(final Rank rank, final Signedness signedness) {
        this.rank = rank;
        this.signedness = signedness;
    }

    /** Integral and integer are synonyms in C++03; enumeration is a separate category. */
    public boolean isIntegral() {
        return this != ENUMERATION;
    }

    /** Rank of an explicitly signed or unsigned type; other categories are not profiled here. */
    public Optional<Rank> rank() {
        return Optional.ofNullable(rank);
    }

    /** Signedness of an explicitly signed or unsigned type. */
    public Optional<Signedness> signedness() {
        return Optional.ofNullable(signedness);
    }

    /** Returns the distinct opposite-sign type of the same rank, when defined. */
    public Optional<CppIntegralType> counterpart() {
        return Optional.ofNullable(switch (this) {
            case SIGNED_CHAR -> UNSIGNED_CHAR;
            case UNSIGNED_CHAR -> SIGNED_CHAR;
            case SHORT -> UNSIGNED_SHORT;
            case UNSIGNED_SHORT -> SHORT;
            case INT -> UNSIGNED_INT;
            case UNSIGNED_INT -> INT;
            case LONG -> UNSIGNED_LONG;
            case UNSIGNED_LONG -> LONG;
            default -> null;
        });
    }

    /** Returns an explicit integer or character layout under a target profile. */
    public Optional<Layout> layout(final CppTargetDataModel model) {
        Objects.requireNonNull(model, "model");
        if (this == CHAR) {
            return Optional.of(new Layout(this, model.charBits(),
                model.plainCharSigned() ? Signedness.SIGNED : Signedness.UNSIGNED));
        }
        if (this == WCHAR_T) {
            final var underlying = model.characterProfile().wideUnderlying().layout(model).orElseThrow();
            // Equal underlying representation does not make wchar_t the same type.
            return Optional.of(new Layout(this, underlying.bits(), underlying.signedness()));
        }
        return rank().map(value -> new Layout(this, value.bits(model)));
    }

    /**
     * Reads the actual computed integral kind of a syntax occurrence.
     * Unresolved expressions, detached types, and conflicting type edges are not guessed.
     */
    public static Optional<CppIntegralType> forNode(final Graph graph, final Node node) {
        if (CppTargetModels.forNode(graph, node).isEmpty()) {
            return Optional.empty();
        }
        final var edges = graph.edges(node).stream()
            .filter(edge -> edge.relation() == Relation.HAS_TYPE).toList();
        if (edges.size() != 1 || !(edges.getFirst().node() instanceof ComputedType type)) {
            return Optional.empty();
        }
        // Map only actual computed kinds; do not infer a type from a written declaration or suffix.
        return switch (type.kind()) {
            case INT -> Optional.of(INT);
            case UNSIGNED_INT -> Optional.of(UNSIGNED_INT);
            case LONG -> Optional.of(LONG);
            case UNSIGNED_LONG -> Optional.of(UNSIGNED_LONG);
            case BOOL -> Optional.of(BOOL);
            case CHAR -> Optional.of(CHAR);
            case SIGNED_CHAR -> Optional.of(SIGNED_CHAR);
            case UNSIGNED_CHAR -> Optional.of(UNSIGNED_CHAR);
            case SHORT -> Optional.of(SHORT);
            case UNSIGNED_SHORT -> Optional.of(UNSIGNED_SHORT);
            case WCHAR_T -> Optional.of(WCHAR_T);
            default -> Optional.empty();
        };
    }

    /** Reconstructs a numeric layout from an occurrence's type edge and its owning unit's model. */
    public static Optional<Layout> layoutForNode(final Graph graph, final Node node) {
        return forNode(graph, node).flatMap(type -> CppTargetModels.forNode(graph, node)
            .flatMap(type::layout));
    }

    /**
     * Layout of an explicit integer or character type. The project profiles choose binary values and
     * two's-complement signed ranges; this is not a claim about every C++03 implementation.
     * Bounds are computed on demand so merely inspecting a width does not allocate big integers.
     */
    public record Layout(CppIntegralType type, int bits, Signedness signedness) {

        /** Retains the constructor for the explicitly signed and unsigned integer types. */
        public Layout(final CppIntegralType type, final int bits) {
            this(type, bits, type.signedness().orElseThrow(() ->
                new IllegalArgumentException("Explicit integer signedness is required")));
        }

        public Layout {
            Objects.requireNonNull(type, "type");
            Objects.requireNonNull(signedness, "signedness");
            if (bits <= 0 || type.rank().isEmpty() && type != CHAR && type != WCHAR_T
                || type.signedness().isPresent() && type.signedness().orElseThrow() != signedness) {
                throw new IllegalArgumentException("Invalid explicit integer layout");
            }
        }

        /** Minimum representable value, inclusive. */
        public BigInteger minimum() {
            return signedness == Signedness.SIGNED
                ? BigInteger.ONE.shiftLeft(bits - 1).negate() : BigInteger.ZERO;
        }

        /** Maximum representable value, inclusive. */
        public BigInteger maximum() {
            final int valueBits = signedness == Signedness.SIGNED ? bits - 1 : bits;
            return BigInteger.ONE.shiftLeft(valueBits).subtract(BigInteger.ONE);
        }

        /** Checks membership in the representable range without machine-sized truncation. */
        public boolean contains(final BigInteger value) {
            Objects.requireNonNull(value, "value");
            return value.compareTo(minimum()) >= 0 && value.compareTo(maximum()) <= 0;
        }
    }
}
