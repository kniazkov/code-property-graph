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
import com.kniazkov.cpg.tree.CvQualifiers;
import com.kniazkov.cpg.tree.FunctionTypeParameter;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.math.BigInteger;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/** Semantic identities shared only between workers of one analysis run. */
final class TypePool {

    private final ConcurrentMap<Key, ComputedType> types = new ConcurrentHashMap<>();
    private final ConcurrentMap<ComputedType, Key> keys = new ConcurrentHashMap<>();
    private final ConcurrentMap<ComputedType, ComputedType> arrayBases = new ConcurrentHashMap<>();
    private final ConcurrentMap<FunctionKey, FunctionShape> functions = new ConcurrentHashMap<>();
    private final ConcurrentMap<ComputedType, ComputedType> functionResults = new ConcurrentHashMap<>();

    static CppTargetDataModel model(final Graph graph, final Node anchor) {
        // Standalone low-level graphs without a translation unit retain the historical default.
        return CppTargetModels.forNode(graph, anchor).orElse(CppTargetDataModel.DEFAULT);
    }

    ComputedType builtin(final Kind kind, final CppTargetDataModel model) {
        return intern(builtinKey(kind, model));
    }

    /** Canonical fixed signature by already-proved component identities, not names or written spellings. */
    FunctionShape function(final ComputedType result, final List<ComputedType> parameters) {
        final var key = new FunctionKey(new Identity(result), parameters.stream().map(Identity::new).toList());
        // The slot list is interned with the function itself: parallel units
        // may publish the same semantic edges, but never duplicate positions.
        final var shape = functions.computeIfAbsent(key, value -> new FunctionShape(
            ComputedType.function(value.parameters().size()),
            java.util.stream.IntStream.range(0, value.parameters().size())
                .mapToObj(FunctionTypeParameter::new).toList()));
        // A later alias-backed callable needs the result even before the
        // current declaration pass's TYPE_RESULT edges have been published.
        functionResults.putIfAbsent(shape.type(), result);
        return shape;
    }

    ComputedType functionResult(final ComputedType function) {
        return functionResults.get(function);
    }

    record FunctionShape(ComputedType type, List<FunctionTypeParameter> slots) { }

    private record FunctionKey(Identity result, List<Identity> parameters) { }

    ComputedType pointer(final ComputedType target, final CppTargetDataModel model) {
        // Equal pointees do not identify pointers in different address-size models.
        return intern(pointerKey(target, model));
    }

    private static Key pointerKey(final ComputedType target, final CppTargetDataModel model) {
        return new Key(Kind.POINTER, new Identity(target), model.charBits(), model.pointerBits(), null, null, null);
    }

    /** Reuse unambiguous, source-anchored pointer identities in a standalone expression pass. */
    void seedPointers(final Graph graph) {
        final Map<Key, ComputedType> candidates = new HashMap<>();
        final Map<ComputedType, Key> owners = new IdentityHashMap<>();
        final Set<Key> ambiguous = new HashSet<>();
        for (final Node anchor : graph.treeNodes()) {
            for (final var edge : graph.edges(anchor)) {
                if (edge.relation() != Relation.HAS_TYPE || !(edge.node() instanceof ComputedType root)
                    || root.kind() != Kind.POINTER && root.kind() != Kind.REFERENCE && root.kind() != Kind.ARRAY) {
                    continue;
                }
                final var model = model(graph, anchor);
                final Set<ComputedType> seen = Collections.newSetFromMap(new IdentityHashMap<>());
                final Map<ComputedType, Key> chain = new IdentityHashMap<>();
                ComputedType current = root;
                while (current != null && (current.kind() == Kind.POINTER || current.kind() == Kind.REFERENCE || current.kind() == Kind.ARRAY) && seen.add(current)) {
                    final ComputedType element = AddressCompatibility.related(graph, current, Relation.TYPE_ELEMENT);
                    if (current.kind() == Kind.REFERENCE || current.kind() == Kind.ARRAY) {
                        if (current.qualifiers() != CvQualifiers.NONE || element == null || element.kind() == Kind.REFERENCE
                            || element.kind() == Kind.VOID || current.kind() == Kind.ARRAY && element.kind() == Kind.ARRAY && element.arrayBound().isEmpty()) {
                            current = null;
                            break;
                        }
                        current = element;
                        continue;
                    }
                    final ComputedType base = AddressCompatibility.unqualified(graph, current);
                    if (element == null || element.kind() == Kind.REFERENCE || base == null || AddressCompatibility.related(graph, base, Relation.TYPE_ELEMENT) != element) {
                        current = null;
                        break;
                    }
                    chain.put(base, pointerKey(element, model));
                    current = element;
                }
                // Incomplete, cyclic or ambiguous predecessor data is not type identity evidence.
                if (current == null || current.kind() == Kind.POINTER || current.kind() == Kind.REFERENCE || current.kind() == Kind.ARRAY) {
                    continue;
                }
                chain.forEach((type, key) -> {
                    final Key oldKey = owners.putIfAbsent(type, key);
                    if (oldKey != null && !oldKey.equals(key)) {
                        ambiguous.add(oldKey);
                        ambiguous.add(key);
                    }
                    final ComputedType previous = candidates.putIfAbsent(key, type);
                    if (previous != null && previous != type) {
                        ambiguous.add(key);
                    }
                });
            }
        }
        candidates.forEach((key, type) -> {
            if (!ambiguous.contains(key)) {
                final ComputedType previous = types.putIfAbsent(key, type);
                keys.putIfAbsent(previous == null ? type : previous, key);
            }
        });
    }

    ComputedType array(final ComputedType element, final BigInteger bound) {
        return arrayShape(element, bound).type();
    }

    /** Array qualification belongs to its element, recursively across only array layers. */
    ArrayShape arrayShape(final ComputedType element, final BigInteger bound) {
        if (element.kind() == Kind.VOID || element.kind() == Kind.REFERENCE
            || element.kind() == Kind.ARRAY && element.arrayBound().isEmpty()) {
            throw new IllegalArgumentException("Invalid array element type");
        }
        // A previously constructed inner array already has its unqualified shape.
        // This makes multidimensional construction linear rather than rebuilding the
        // whole element chain for each successive dimension.
        final ComputedType unqualifiedElement = element.kind() == Kind.ARRAY
            ? arrayBases.get(element) : element.qualifiers() == CvQualifiers.NONE
                ? element : qualify(element, CvQualifiers.NONE).unqualified();
        if (unqualifiedElement == null) {
            throw new IllegalArgumentException("Array element was not constructed in this analysis");
        }
        final ComputedType type = intern(arrayKey(element, bound));
        final ComputedType unqualified = unqualifiedElement == element ? type : intern(arrayKey(unqualifiedElement, bound));
        arrayBases.putIfAbsent(unqualified, unqualified);
        arrayBases.putIfAbsent(type, unqualified);
        return new ArrayShape(type, element, unqualified, unqualifiedElement);
    }

    private static Key arrayKey(final ComputedType element, final BigInteger bound) {
        return new Key(Kind.ARRAY, new Identity(element), 0, 0, null, null, null, CvQualifiers.NONE, bound);
    }

    /** Internal identity of an already-interned compound element, even before graph publication. */
    ComputedType element(final ComputedType type) {
        final Key key = keys.get(type);
        return key != null && key.identity() != null && key.identity().node() instanceof ComputedType element
            ? element : null;
    }

    record ArrayShape(ComputedType type, ComputedType element, ComputedType unqualified, ComputedType unqualifiedElement) { }

    ComputedType reference(final ComputedType target) {
        // A reference denotes its canonical referent. No size, alignment or pointer-like representation is inferred.
        if (target.kind() == Kind.REFERENCE || target.kind() == Kind.VOID) {
            throw new IllegalArgumentException("Invalid reference referent");
        }
        return intern(new Key(Kind.REFERENCE, new Identity(target), 0, 0, null, null, null));
    }

    ComputedType clazz(final CppClass declaration, final CppTargetDataModel model) {
        // Class layout may depend on the entire model; equal spelling is never declaration identity.
        return intern(new Key(Kind.CLASS, new Identity(declaration), 0, 0, model, null, null));
    }

    /** The exact class anchor already interned in this run, including qualified variants. */
    CppClass classAnchor(final ComputedType type) {
        final Key key = keys.get(type);
        return key != null && key.kind() == Kind.CLASS && key.identity().node() instanceof CppClass clazz ? clazz : null;
    }

    /** Returns the canonical merged cv version and its exact unqualified representation. */
    Qualification qualify(final ComputedType type, final CvQualifiers addition) {
        final Key key = keys.get(type);
        if (key == null) {
            throw new IllegalArgumentException("Cannot qualify a type not interned in this analysis");
        }
        final CvQualifiers merged = key.qualifiers().union(addition);
        return new Qualification(intern(key.withQualifiers(merged)), intern(key.withQualifiers(CvQualifiers.NONE)),
            key.identity() == null ? null : key.identity().node());
    }

    record Qualification(ComputedType type, ComputedType unqualified, Node related) {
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
                final ComputedType previous = types.putIfAbsent(key, type);
                keys.putIfAbsent(previous == null ? type : previous, key);
            }
        });
    }

    /**
     * The only preexisting INT may be the element of a pointer declaration.
     * Follow one unambiguous element chain; malformed or cyclic facts are not evidence.
     */
    private static ComputedType builtinElement(final Graph graph, final ComputedType root) {
        ComputedType current = root;
        if (current.kind() == Kind.POINTER || current.kind() == Kind.REFERENCE || current.kind() == Kind.ARRAY) {
            final Set<ComputedType> seen = Collections.newSetFromMap(new IdentityHashMap<>());
            while (current.kind() == Kind.POINTER || current.kind() == Kind.REFERENCE || current.kind() == Kind.ARRAY) {
                if (!seen.add(current)) {
                    return null;
                }
                final var elements = graph.edges(current).stream()
                    .filter(edge -> edge.relation() == Relation.TYPE_ELEMENT).toList();
                if (elements.size() != 1 || !(elements.getFirst().node() instanceof ComputedType element)) {
                    return null;
                }
                if (element.kind() == Kind.REFERENCE || (current.kind() == Kind.REFERENCE || current.kind() == Kind.ARRAY)
                    && element.kind() == Kind.VOID || current.kind() == Kind.ARRAY && element.kind() == Kind.ARRAY
                    && element.arrayBound().isEmpty()) {
                    return null;
                }
                current = element;
            }
        }
        if (current.kind() == Kind.CLASS || current.kind() == Kind.FUNCTION) {
            return null;
        }
        if (current.qualifiers() != CvQualifiers.NONE) {
            // A qualified leaf must never be seeded as an unqualified builtin.
            final var bases = graph.edges(current).stream()
                .filter(edge -> edge.relation() == Relation.TYPE_UNQUALIFIED).toList();
            if (bases.size() != 1 || !(bases.getFirst().node() instanceof ComputedType base)
                || base.kind() != current.kind() || base.qualifiers() != CvQualifiers.NONE) {
                return null;
            }
            current = base;
        }
        return current;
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
            case POINTER, CLASS, REFERENCE, ARRAY, FUNCTION -> throw new IllegalArgumentException("A related type or declaration is required");
        };
    }

    private ComputedType intern(final Key key) {
        final ComputedType type = types.computeIfAbsent(key, value -> new ComputedType(value.kind(), value.qualifiers(), value.arrayBound()));
        keys.putIfAbsent(type, key);
        return type;
    }

    private record Key(Kind kind, Identity identity, int charBits, int width, CppTargetDataModel classModel,
                       CharacterIdentity characterIdentity, CppFloatingFormat floatingFormat, CvQualifiers qualifiers, BigInteger arrayBound) {
        Key(final Kind kind, final Identity identity, final int charBits, final int width,
            final CppTargetDataModel classModel, final CharacterIdentity characterIdentity,
            final CppFloatingFormat floatingFormat) {
            this(kind, identity, charBits, width, classModel, characterIdentity, floatingFormat, CvQualifiers.NONE, null);
        }

        Key withQualifiers(final CvQualifiers value) {
            // No target representation field or related type identity changes.
            return new Key(kind, identity, charBits, width, classModel, characterIdentity, floatingFormat, value, arrayBound);
        }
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
