/*
 * Copyright 2027 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.tree;

/** Narrow structural syntax contract for optional class-key metadata. */
public final class ElaboratedHeader {
    private ElaboratedHeader() { }

    public static boolean validKey(final String key) {
        return "class".equals(key) || "struct".equals(key) || "union".equals(key);
    }

    // Metadata has a written token, not an offset inferred from the header spelling.
    // This is only a wire shape check; the semantic scope and prefix are separate.
    static boolean actualToken(final Identifier token, final NameOrder name, final boolean named) {
        if (token == null || token.fragment().isEmpty()) return false;
        final Integer ordinal = NameOrder.from(token).ordinal();
        return ordinal != null && (!named || name.ordinal() != null && ordinal < name.ordinal());
    }

    public static boolean directFunction(final ParameterDeclarator shape, final boolean methodConst) {
        return shape != null && !methodConst && shape.group().isEmpty() && shape.suffixes().size() == 1
            && shape.suffixes().getFirst() instanceof FunctionSuffix suffix && shape.modifiers().getLast() == suffix;
    }

    public static boolean directParameter(final ParameterDeclarator shape) {
        return shape == null || shape.group().isEmpty() && shape.suffixes().isEmpty();
    }
}
