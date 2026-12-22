/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import java.util.Set;

/** Exact standard header names for the C++03 profile, including deprecated Annex D headers. */
final class StandardHeaders {
    private static final Set<String> NAMES = Set.of(
        "algorithm", "bitset", "complex", "deque", "exception", "fstream", "functional", "iomanip",
        "ios", "iosfwd", "iostream", "istream", "iterator", "limits", "list", "locale", "map",
        "memory", "new", "numeric", "ostream", "queue", "set", "sstream", "stack", "stdexcept",
        "streambuf", "string", "strstream", "typeinfo", "utility", "valarray", "vector",
        "cassert", "cctype", "cerrno", "cfloat", "ciso646", "climits", "clocale", "cmath",
        "csetjmp", "csignal", "cstdarg", "cstddef", "cstdio", "cstdlib", "cstring", "ctime", "cwchar", "cwctype",
        "assert.h", "ctype.h", "errno.h", "float.h", "iso646.h", "limits.h", "locale.h", "math.h",
        "setjmp.h", "signal.h", "stdarg.h", "stddef.h", "stdio.h", "stdlib.h", "string.h", "time.h", "wchar.h", "wctype.h");

    private StandardHeaders() {
    }

    static boolean allowsMissing(final String fullName, final Set<String> additionalNames) {
        return NAMES.contains(fullName) || additionalNames.contains(fullName);
    }
}
