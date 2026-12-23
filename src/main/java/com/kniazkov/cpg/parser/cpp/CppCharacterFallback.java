/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import java.math.BigInteger;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/** Explicit fallback execution codes for otherwise unrepresentable ordinary character literals. */
public record CppCharacterFallback(Map<Integer, BigInteger> narrow, Map<Integer, BigInteger> wide) {
    public static final CppCharacterFallback NONE = new CppCharacterFallback(Map.of(), Map.of());

    public CppCharacterFallback {
        narrow = validated(narrow);
        wide = validated(wide);
    }

    private static Map<Integer, BigInteger> validated(final Map<Integer, BigInteger> entries) {
        final var snapshot = Map.copyOf(Objects.requireNonNull(entries, "fallback entries"));
        snapshot.forEach((point, code) -> {
            // Fallback keys are extended source characters that may be named by a valid C++03 UCN.
            final String spelling = String.format(Locale.ROOT, "\\U%08X", point);
            UniversalCharacterName.decode(spelling, 0, spelling.length());
            if (code.signum() < 0) {
                throw new IllegalArgumentException("Fallback execution code must be nonnegative");
            }
        });
        return snapshot;
    }

    public boolean enabled() {
        return !narrow.isEmpty() || !wide.isEmpty();
    }

    /** Deterministic wire form shared by target metadata and the command line. */
    public static String format(final Map<Integer, BigInteger> entries) {
        final var pairs = new java.util.ArrayList<String>();
        new TreeMap<>(entries).forEach((point, code) ->
            pairs.add(String.format(Locale.ROOT, "U+%04X=%s", point, code)));
        return String.join(",", pairs);
    }

    /** Parses the exact map grammar; duplicate keys and ambiguous or malformed forms are errors. */
    public static Map<Integer, BigInteger> parse(final String text) {
        final var result = new LinkedHashMap<Integer, BigInteger>();
        if (text.isEmpty()) {
            return Map.of();
        }
        for (final String item : text.split(",", -1)) {
            if (!item.matches("U\\+[0-9A-Fa-f]{4,6}=[0-9]+")) {
                throw new IllegalArgumentException("Invalid character fallback entry: " + item);
            }
            final int equal = item.indexOf('=');
            final int point = Integer.parseInt(item.substring(2, equal), 16);
            final var code = new BigInteger(item.substring(equal + 1));
            if (result.putIfAbsent(point, code) != null) {
                throw new IllegalArgumentException("Duplicate character fallback key: " + item);
            }
        }
        return validated(result);
    }
}
