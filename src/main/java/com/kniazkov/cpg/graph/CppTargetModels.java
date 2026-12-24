/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.graph;

import com.kniazkov.cpg.analysis.CppIntegralType;
import com.kniazkov.cpg.parser.cpp.CppCharacterProfile;
import com.kniazkov.cpg.parser.cpp.CppCharacterFallback;
import com.kniazkov.cpg.parser.cpp.CppExecutionEncoding;
import com.kniazkov.cpg.parser.cpp.CppTargetDataModel;
import com.kniazkov.cpg.parser.cpp.CppNarrowStringEncoding;
import com.kniazkov.cpg.parser.cpp.CppFloatingFormat;
import com.kniazkov.cpg.parser.cpp.CppFloatingProfile;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Property;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** Reads and writes ordinary-language target metadata on translation unit occurrences. */
public final class CppTargetModels {

    private static final List<Property<?>> KEYS = List.of(Properties.CPP_CHAR_BITS, Properties.CPP_SHORT_BITS,
        Properties.CPP_INT_BITS, Properties.CPP_LONG_BITS, Properties.CPP_POINTER_BITS, Properties.CPP_PLAIN_CHAR_SIGNED);

    private static final List<Property<?>> CHARACTER_KEYS = List.of(Properties.CPP_NARROW_ENCODING,
        Properties.CPP_WIDE_ENCODING, Properties.CPP_WCHAR_UNDERLYING);

    private static final List<Property<?>> FLOATING_KEYS = List.of(Properties.CPP_FLOAT_FORMAT,
        Properties.CPP_DOUBLE_FORMAT, Properties.CPP_LONG_DOUBLE_FORMAT);

    private CppTargetModels() { }

    /** Writes a non-default model; absent metadata retains the historical default. */
    public static void attach(final Graph.Builder builder, final TranslationUnit unit, final CppTargetDataModel model) {
        Objects.requireNonNull(builder, "builder");
        Objects.requireNonNull(unit, "unit");
        if (!CppTargetDataModel.DEFAULT.equals(Objects.requireNonNull(model, "model"))) {
            builder.addProperty(unit, Properties.CPP_CHAR_BITS, model.charBits());
            builder.addProperty(unit, Properties.CPP_SHORT_BITS, model.shortBits());
            builder.addProperty(unit, Properties.CPP_INT_BITS, model.intBits());
            builder.addProperty(unit, Properties.CPP_LONG_BITS, model.longBits());
            builder.addProperty(unit, Properties.CPP_POINTER_BITS, model.pointerBits());
            builder.addProperty(unit, Properties.CPP_PLAIN_CHAR_SIGNED, model.plainCharSigned());
        }
        if (model.narrowStringEncoding() != CppNarrowStringEncoding.SINGLE_CODE) {
            builder.addProperty(unit, Properties.CPP_NARROW_STRING_ENCODING, model.narrowStringEncoding().name());
        }
        if (model.hasCustomFloatingProfile()) {
            final var profile = model.floatingProfile();
            builder.addProperty(unit, Properties.CPP_FLOAT_FORMAT, profile.floatFormat().name());
            builder.addProperty(unit, Properties.CPP_DOUBLE_FORMAT, profile.doubleFormat().name());
            builder.addProperty(unit, Properties.CPP_LONG_DOUBLE_FORMAT, profile.longDoubleFormat().name());
        }
        if (model.hasCustomCharacterProfile()) {
            final var profile = model.characterProfile();
            builder.addProperty(unit, Properties.CPP_NARROW_ENCODING, profile.narrow().name());
            builder.addProperty(unit, Properties.CPP_WIDE_ENCODING, profile.wide().name());
            builder.addProperty(unit, Properties.CPP_WCHAR_UNDERLYING, profile.wideUnderlying().name());
            if (profile.fallback().enabled()) {
                builder.addProperty(unit, Properties.CPP_NARROW_FALLBACK, CppCharacterFallback.format(profile.fallback().narrow()));
                builder.addProperty(unit, Properties.CPP_WIDE_FALLBACK, CppCharacterFallback.format(profile.fallback().wide()));
            }
        }
    }

    /** Reads the model of an actual unit in this graph; historical JSON uses the default. */
    public static CppTargetDataModel forUnit(final Graph graph, final TranslationUnit unit) {
        if (!graph.treeNodes().contains(Objects.requireNonNull(unit, "unit"))) {
            throw new IllegalArgumentException("Translation unit does not belong to this graph");
        }
        // Each metadata group is atomic; old units contain neither the character keys nor
        // necessarily the width keys, and retain the deterministic default for their widths.
        var model = KEYS.stream().noneMatch(key -> graph.property(unit, key).isPresent())
            ? CppTargetDataModel.DEFAULT
            : new CppTargetDataModel(required(graph, unit, Properties.CPP_CHAR_BITS),
                required(graph, unit, Properties.CPP_SHORT_BITS), required(graph, unit, Properties.CPP_INT_BITS),
                required(graph, unit, Properties.CPP_LONG_BITS), required(graph, unit, Properties.CPP_POINTER_BITS),
                required(graph, unit, Properties.CPP_PLAIN_CHAR_SIGNED));
        if (FLOATING_KEYS.stream().anyMatch(key -> graph.property(unit, key).isPresent())) {
            model = model.withFloatingProfile(new CppFloatingProfile(
                CppFloatingFormat.valueOf(required(graph, unit, Properties.CPP_FLOAT_FORMAT)),
                CppFloatingFormat.valueOf(required(graph, unit, Properties.CPP_DOUBLE_FORMAT)),
                CppFloatingFormat.valueOf(required(graph, unit, Properties.CPP_LONG_DOUBLE_FORMAT))));
        }
        final var stringEncoding = graph.property(unit, Properties.CPP_NARROW_STRING_ENCODING);
        if (stringEncoding.isPresent()) {
            model = model.withNarrowStringEncoding(CppNarrowStringEncoding.valueOf(stringEncoding.orElseThrow()));
        }
        final boolean fallbackPresent = graph.property(unit, Properties.CPP_NARROW_FALLBACK).isPresent()
            || graph.property(unit, Properties.CPP_WIDE_FALLBACK).isPresent();
        if (!fallbackPresent && CHARACTER_KEYS.stream().noneMatch(key -> graph.property(unit, key).isPresent())) {
            return model;
        }
        final var fallback = fallbackPresent ? new CppCharacterFallback(
            CppCharacterFallback.parse(required(graph, unit, Properties.CPP_NARROW_FALLBACK)),
            CppCharacterFallback.parse(required(graph, unit, Properties.CPP_WIDE_FALLBACK)))
            : CppCharacterFallback.NONE;
        return model.withCharacterProfile(new CppCharacterProfile(
            CppExecutionEncoding.valueOf(required(graph, unit, Properties.CPP_NARROW_ENCODING)),
            CppExecutionEncoding.valueOf(required(graph, unit, Properties.CPP_WIDE_ENCODING)),
            CppIntegralType.valueOf(required(graph, unit, Properties.CPP_WCHAR_UNDERLYING)), fallback));
    }

    /** Resolves a syntax occurrence's unit by structural ownership, not source-file name. */
    public static Optional<CppTargetDataModel> forNode(final Graph graph, final Node node) {
        if (!graph.treeNodes().contains(Objects.requireNonNull(node, "node"))) {
            return Optional.empty();
        }
        for (Node current = node; current != null; current = graph.parent(current).orElse(null)) {
            if (current instanceof TranslationUnit unit) {
                return Optional.of(forUnit(graph, unit));
            }
        }
        return Optional.empty();
    }

    private static <T> T required(final Graph graph, final TranslationUnit unit, final Property<T> key) {
        return graph.property(unit, key).orElseThrow(() ->
            new IllegalArgumentException("Incomplete C++ target metadata: " + key.name()));
    }
}
