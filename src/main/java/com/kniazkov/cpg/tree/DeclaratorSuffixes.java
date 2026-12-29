/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.tree;

import java.util.ArrayList;
import java.util.List;

/** Ordered local suffixes with the historical array-only child role. */
public final class DeclaratorSuffixes {
    private final List<DeclaratorSuffix> suffixes;
    private final List<ArraySpecifier> arrays;
    private final List<Node> arrayNodes;
    private final List<Node> suffixNodes;

    public DeclaratorSuffixes(final List<? extends DeclaratorSuffix> suffixes) {
        this.suffixes = List.copyOf(suffixes);
        arrays = this.suffixes.stream().filter(ArraySpecifier.class::isInstance).map(ArraySpecifier.class::cast).toList();
        // Never publish a suffix twice under competing roles. Pure array levels
        // retain the old JSON representation; mixed levels retain the written order.
        final boolean legacy = arrays.size() == this.suffixes.size();
        arrayNodes = legacy ? List.copyOf(arrays) : List.of();
        suffixNodes = legacy ? List.of() : List.copyOf(this.suffixes);
    }

    public List<DeclaratorSuffix> suffixes() { return suffixes; }
    public List<ArraySpecifier> arrays() { return arrays; }

    public List<Node> children(final String tag) {
        return switch (tag) {
            case Identifiers.ARRAY_SPECIFIER -> arrayNodes;
            case Identifiers.DECLARATOR_SUFFIX -> suffixNodes;
            case null, default -> List.of();
        };
    }

    /** Deserialization and immutable replacement must reject competing nonempty roles. */
    public static final class Builder {
        private List<DeclaratorSuffix> arrays = List.of();
        private List<DeclaratorSuffix> suffixes = List.of();

        public boolean setChildren(final String tag, final List<Node> nodes) {
            if (!Identifiers.ARRAY_SPECIFIER.equals(tag) && !Identifiers.DECLARATOR_SUFFIX.equals(tag)) {
                return false;
            }
            final boolean legacy = Identifiers.ARRAY_SPECIFIER.equals(tag);
            if (!nodes.isEmpty() && !(legacy ? suffixes : arrays).isEmpty()) {
                return false;
            }
            final var parsed = new ArrayList<DeclaratorSuffix>(nodes.size());
            for (final Node node : nodes) {
                if (!(node instanceof DeclaratorSuffix suffix) || legacy && !(suffix instanceof ArraySpecifier)) {
                    return false;
                }
                parsed.add(suffix);
            }
            if (legacy) {
                arrays = List.copyOf(parsed);
            } else {
                suffixes = List.copyOf(parsed);
            }
            return true;
        }

        public List<DeclaratorSuffix> create() { return suffixes.isEmpty() ? arrays : suffixes; }
    }
}
