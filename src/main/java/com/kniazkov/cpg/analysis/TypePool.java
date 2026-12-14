/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.ComputedType.Kind;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/** Canonical types shared between workers of one analysis run. */
final class TypePool {

    private final ConcurrentMap<Key, ComputedType> types = new ConcurrentHashMap<>();

    ComputedType builtin(final Kind kind) {
        return intern(kind, null);
    }

    ComputedType pointer(final ComputedType target) {
        return intern(Kind.POINTER, target);
    }

    ComputedType clazz(final CppClass declaration) {
        return intern(Kind.CLASS, declaration);
    }

    private ComputedType intern(final Kind kind, final Node identity) {
        // Equal spelling is not enough: each named class has its own declaration identity.
        return types.computeIfAbsent(new Key(kind, identity), key -> new ComputedType(key.kind()));
    }

    private record Key(Kind kind, Node identity) {
    }
}
