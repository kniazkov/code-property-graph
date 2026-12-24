/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

/** Independent ordinary narrow string encoding policy, not a character-literal policy. */
public enum CppNarrowStringEncoding {
    SINGLE_CODE,
    UTF8
}
