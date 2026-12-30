/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.tree.Call;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.ComputedType.Kind;
import com.kniazkov.cpg.tree.CvQualifiers;
import com.kniazkov.cpg.tree.Expression;
import com.kniazkov.cpg.tree.Node;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/** Proves a fixed indirect call's type, never the value of its callable operand. */
final class IndirectCallSignature {

    record Proof(ComputedType result, Node location, String error, List<String> parameters) {
        private static final Proof UNKNOWN = new Proof(null, null, null, List.of());

        static Proof success(final ComputedType result) {
            return new Proof(result, null, null, List.of());
        }

        static Proof failure(final Node location, final String code, final String... arguments) {
            return new Proof(null, location, code, List.of(arguments));
        }
    }

    private final Graph graph;
    private final Function<ComputedType, ComputedType> element;
    private final Map<ComputedType, Boolean> completeTypes = new IdentityHashMap<>();

    IndirectCallSignature(final Graph graph, final Function<ComputedType, ComputedType> element) {
        this.graph = graph;
        this.element = element;
    }

    Proof inspect(final Call call, final Node callee, final ComputedType type,
                  final Function<Expression, ComputedType> typed) {
        if (!complete(type)) return Proof.UNKNOWN;
        final ComputedType function = type.kind() == Kind.POINTER ? element.apply(type) : type;
        if (function.kind() != Kind.FUNCTION) {
            // Class calls, reference binding and unsupported callable forms
            // are deliberately not known errors in this analysis subset.
            return Proof.failure(callee, DiagnosticCodes.NON_CALLABLE_EXPRESSION, type.kind().name());
        }
        final var signature = graph.functionSignature(function).orElse(null);
        if (signature == null) return Proof.UNKNOWN;
        final var actual = call.arguments();
        final var expected = signature.parameters();
        if (actual.size() != expected.size()) {
            return Proof.failure(call, DiagnosticCodes.INVALID_CALL_ARITY,
                Integer.toString(expected.size()), Integer.toString(actual.size()));
        }
        boolean exact = true;
        for (int index = 0; index < expected.size(); index++) {
            final var value = typed.apply(actual.get(index));
            final var parameter = expected.get(index);
            if (!complete(value) || value.qualifiers() != CvQualifiers.NONE
                || parameter.qualifiers() != CvQualifiers.NONE) {
                exact = false;
                continue;
            }
            if (value != parameter) {
                // Nonidentity is not generally incompatibility. In particular
                // integral-to-pointer may be a null pointer constant, and
                // scalar and pointer qualification conversions are separate.
                if (impossible(parameter.kind(), value.kind())) {
                    return Proof.failure(actual.get(index), DiagnosticCodes.INCOMPATIBLE_CALL_ARGUMENT,
                        Integer.toString(index + 1), parameter.kind().name(), value.kind().name());
                }
                exact = false;
            }
        }
        final var result = signature.result();
        return exact && result.qualifiers() == CvQualifiers.NONE ? Proof.success(result) : Proof.UNKNOWN;
    }

    /** Validate the reachable type shape, including nested imported signature slots. */
    private boolean complete(final ComputedType type) {
        return complete(type, Collections.newSetFromMap(new IdentityHashMap<>()), 0);
    }

    private boolean complete(final ComputedType type, final Set<ComputedType> active, final int depth) {
        if (type == null || depth >= 128 || !active.add(type)) return false;
        final Boolean cached = completeTypes.get(type);
        if (cached != null) {
            active.remove(type);
            return cached;
        }
        // Cyclic imported types cannot become fixed signatures. Class and
        // reference value semantics are outside the proved subset, even if
        // their structural type identity is available elsewhere in the graph.
        final boolean known = switch (type.kind()) {
            case CLASS, REFERENCE -> false;
            case POINTER -> {
                final var target = element.apply(type);
                yield target != null && target.kind() != Kind.REFERENCE && complete(target, active, depth + 1);
            }
            case ARRAY -> {
                final var target = element.apply(type);
                yield target != null && target.kind() != Kind.VOID && target.kind() != Kind.FUNCTION
                    && complete(target, active, depth + 1);
            }
            case FUNCTION -> graph.functionSignature(type).filter(signature ->
                complete(signature.result(), active, depth + 1) && signature.parameters().stream()
                    .allMatch(value -> complete(value, active, depth + 1))).isPresent();
            default -> true;
        };
        active.remove(type);
        completeTypes.put(type, known);
        return known;
    }

    private static boolean impossible(final Kind expected, final Kind actual) {
        return actual == Kind.VOID || expected == Kind.POINTER && switch (actual) {
            case FLOAT, DOUBLE, LONG_DOUBLE -> true;
            default -> false;
        } || actual == Kind.POINTER && switch (expected) {
            case CHAR, SIGNED_CHAR, UNSIGNED_CHAR, WCHAR_T, SHORT, UNSIGNED_SHORT, INT, UNSIGNED_INT,
                 LONG, UNSIGNED_LONG, FLOAT, DOUBLE, LONG_DOUBLE -> true;
            default -> false;
        };
    }
}
