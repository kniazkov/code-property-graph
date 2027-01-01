/*
 * Copyright 2027 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.tree.cpp;

import com.kniazkov.cpg.tree.AbstractType;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.NodeType;
import java.util.Set;

/** The restricted syntax role of a written C++ class-specifier in a declaration. */
public final class CppClassSpecifierType implements AbstractType {
    public static final CppClassSpecifierType INSTANCE = new CppClassSpecifierType();

    private CppClassSpecifierType() { }

    @Override public String name() { return Identifiers.CPP_CLASS_SPECIFIER; }

    @Override public Set<AbstractType> parents() { return Set.of(NodeType.INSTANCE); }
}
