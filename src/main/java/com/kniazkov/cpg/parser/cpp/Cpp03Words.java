/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.parser.cpp.CppToken.Kind;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Frozen lexical word inventory for C++03, not the host compiler or later editions. */
public final class Cpp03Words {
    // The original 63 keywords (WG21 October 1997 working draft, table 3).
    private static final Map<String, Kind> KEYWORDS = table(List.of(
        Kind.ASM, Kind.AUTO, Kind.BOOL, Kind.BREAK, Kind.CASE, Kind.CATCH,
        Kind.CHAR, Kind.CLASS, Kind.CONST, Kind.CONST_CAST, Kind.CONTINUE, Kind.DEFAULT,
        Kind.DELETE, Kind.DO, Kind.DOUBLE, Kind.DYNAMIC_CAST, Kind.ELSE, Kind.ENUM,
        Kind.EXPLICIT, Kind.EXPORT, Kind.EXTERN, Kind.FALSE, Kind.FLOAT, Kind.FOR,
        Kind.FRIEND, Kind.GOTO, Kind.IF, Kind.INLINE, Kind.INT, Kind.LONG,
        Kind.MUTABLE, Kind.NAMESPACE, Kind.NEW, Kind.OPERATOR, Kind.PRIVATE, Kind.PROTECTED,
        Kind.PUBLIC, Kind.REGISTER, Kind.REINTERPRET_CAST, Kind.RETURN, Kind.SHORT, Kind.SIGNED,
        Kind.SIZEOF, Kind.STATIC, Kind.STATIC_CAST, Kind.STRUCT, Kind.SWITCH, Kind.TEMPLATE,
        Kind.THIS, Kind.THROW, Kind.TRUE, Kind.TRY, Kind.TYPEDEF, Kind.TYPEID,
        Kind.TYPENAME, Kind.UNION, Kind.UNSIGNED, Kind.USING, Kind.VIRTUAL, Kind.VOID,
        Kind.VOLATILE, Kind.WCHAR_T, Kind.WHILE));
    private static final Map<String, Kind> ALTERNATIVES = table(List.of(
        Kind.ALT_AND, Kind.ALT_AND_EQ, Kind.ALT_BITAND, Kind.ALT_BITOR, Kind.ALT_COMPL, Kind.ALT_NOT,
        Kind.ALT_NOT_EQ, Kind.ALT_OR, Kind.ALT_OR_EQ, Kind.ALT_XOR, Kind.ALT_XOR_EQ));

    private Cpp03Words() {
    }

    static Kind classify(final String spelling) {
        final Kind keyword = KEYWORDS.get(spelling);
        return keyword == null ? ALTERNATIVES.getOrDefault(spelling, Kind.IDENTIFIER) : keyword;
    }

    /** Alphabetic alternative representations are preprocessing operators, not macro identifiers. */
    public static boolean isAlternativeOperator(final String spelling) {
        return ALTERNATIVES.containsKey(spelling);
    }

    static boolean reserved(final CppToken token) {
        return KEYWORDS.get(token.spelling()) == token.kind() || ALTERNATIVES.get(token.spelling()) == token.kind();
    }

    private static Map<String, Kind> table(final List<Kind> kinds) {
        final var entries = new HashMap<String, Kind>();
        for (final var kind : kinds) {
            entries.put(kind.fixedSpelling(), kind);
        }
        return Map.copyOf(entries);
    }
}
