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
import com.kniazkov.cpg.parser.cpp.CppExecutionEncoding;
import com.kniazkov.cpg.parser.cpp.CppFloatingFormat;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.ComputedType.Kind;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/** Semantic identities shared only between workers of one analysis run. */
final class TypePool {

    private final ConcurrentMap<Key, ComputedType> types = new ConcurrentHashMap<>();

    static CppTargetDataModel model(final Graph graph, final Node anchor) {
        // Standalone low-level graphs without a translation unit retain the historical default.
        return CppTargetModels.forNode(graph, anchor).orElse(CppTargetDataModel.DEFAULT);
    }

    ComputedType builtin(final Kind kind, final CppTargetDataModel model) {
        return intern(builtinKey(kind, model));
    }

    ComputedType pointer(final ComputedType target, final CppTargetDataModel model) {
        // Equal pointees do not identify pointers in different address-size models.
        return intern(new Key(Kind.POINTER, new Identity(target), model.charBits(), model.pointerBits(), null, null, null));
    }

    ComputedType clazz(final CppClass declaration, final CppTargetDataModel model) {
        // Class layout may depend on the entire model; equal spelling is never declaration identity.
        return intern(new Key(Kind.CLASS, new Identity(declaration), 0, 0, model, null, null));
    }

    /**
     * Reuse compatible builtin facts when a standalone expression pass starts with existing
     * declarations (including a deserialized graph). A detached type alone has no target context.
     */
    void seedBuiltins(final Graph graph) {
        final Map<Key, ComputedType> candidates = new HashMap<>();
        final Map<ComputedType, Key> owners = new IdentityHashMap<>();
        final Set<Key> ambiguous = new HashSet<>();
        for (final Node anchor : graph.treeNodes()) {
            for (final var edge : graph.edges(anchor)) {
                if (edge.relation() != Relation.HAS_TYPE || !(edge.node() instanceof ComputedType root)) {
                    continue;
                }
                final ComputedType type = builtinElement(graph, root);
                if (type == null) {
                    continue;
                }
                final Key key = builtinKey(type.kind(), model(graph, anchor));
                final Key previousKey = owners.putIfAbsent(type, key);
                if (previousKey != null && !previousKey.equals(key)) {
                    // Inconsistent preexisting data must not leak one type into an incompatible profile.
                    ambiguous.add(previousKey);
                    ambiguous.add(key);
                }
                final ComputedType previousType = candidates.putIfAbsent(key, type);
                if (previousType != null && previousType != type) {
                    ambiguous.add(key);
                }
            }
        }
        candidates.forEach((key, type) -> {
            if (!ambiguous.contains(key)) {
                types.putIfAbsent(key, type);
            }
        });
    }

    /**
     * The only preexisting INT may be the element of a pointer declaration.
     * Follow one unambiguous element chain; malformed or cyclic facts are not evidence.
     */
    private static ComputedType builtinElement(final Graph graph, final ComputedType root) {
        ComputedType current = root;
        if (current.kind() == Kind.POINTER) {
            final Set<ComputedType> seen = Collections.newSetFromMap(new IdentityHashMap<>());
            while (current.kind() == Kind.POINTER) {
                if (!seen.add(current)) {
                    return null;
                }
                final var elements = graph.edges(current).stream()
                    .filter(edge -> edge.relation() == Relation.TYPE_ELEMENT).toList();
                if (elements.size() != 1 || !(elements.getFirst().node() instanceof ComputedType element)) {
                    return null;
                }
                current = element;
            }
        }
        return current.kind() == Kind.CLASS ? null : current;
    }

    private static Key builtinKey(final Kind kind, final CppTargetDataModel model) {
        return switch (kind) {
            case INT, UNSIGNED_INT -> new Key(kind, null, model.charBits(), model.intBits(), null, null, null);
            // Equal widths in ILP32 do not collapse the long and int ranks or their signedness.
            case LONG, UNSIGNED_LONG -> new Key(kind, null, model.charBits(), model.longBits(), null, null, null);
            case SHORT, UNSIGNED_SHORT -> new Key(kind, null, model.charBits(), model.shortBits(), null, null, null);
            case SIGNED_CHAR, UNSIGNED_CHAR -> new Key(kind, null, model.charBits(), model.charBits(), null, null, null);
            case CHAR -> new Key(kind, null, model.charBits(), model.charBits(), null,
                new CharacterIdentity(model.characterProfile().narrow(), model.plainCharSigned(), CppIntegralType.CHAR), null);
            case WCHAR_T -> {
                final var layout = CppIntegralType.WCHAR_T.layout(model).orElseThrow();
                yield new Key(kind, null, model.charBits(), layout.bits(), null,
                    new CharacterIdentity(model.characterProfile().wide(),
                        layout.signedness() == CppIntegralType.Signedness.SIGNED, model.characterProfile().wideUnderlying()), null);
            }
            // Floating type identity follows the numerical representation, not the pointer width.
            case FLOAT -> new Key(kind, null, model.charBits(), 0, null, null, model.floatingProfile().floatFormat());
            case DOUBLE -> new Key(kind, null, model.charBits(), 0, null, null, model.floatingProfile().doubleFormat());
            case LONG_DOUBLE -> new Key(kind, null, model.charBits(), 0, null, null, model.floatingProfile().longDoubleFormat());
            // No bool size or encoding is defined by this model. Do not infer one.
            case BOOL -> new Key(kind, null, model.charBits(), 0, null, null, null);
            case VOID -> new Key(kind, null, 0, 0, null, null, null);
            case POINTER, CLASS -> throw new IllegalArgumentException("A related type or declaration is required");
        };
    }

    private ComputedType intern(final Key key) {
        return types.computeIfAbsent(key, value -> new ComputedType(value.kind()));
    }

    private record Key(Kind kind, Identity identity, int charBits, int width, CppTargetDataModel classModel,
                       CharacterIdentity characterIdentity, CppFloatingFormat floatingFormat) {
    }

    /** Only the relevant character representation participates in type identity. */
    private record CharacterIdentity(CppExecutionEncoding encoding, boolean signed, CppIntegralType underlying) {
    }

    /** The defining graph occurrence or already interned element, never structural equality. */
    private record Identity(Node node) {
        @Override
        public boolean equals(final Object other) {
            return other instanceof Identity that && node == that.node;
        }

        @Override
        public int hashCode() {
            return System.identityHashCode(node);
        }
    }
}
