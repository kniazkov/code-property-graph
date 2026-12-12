/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

/** Stable names of built-in tree types, child roles, and properties. */
public final class Identifiers {

    // These names are also used by JSON; keep their spellings stable.
    public static final String ADDITION = "addition";
    public static final String BLOCK = "block";
    public static final String BODY = "body";
    public static final String DECLARATION = "declaration";
    public static final String DECLARATOR = "declarator";
    public static final String DEREFERENCE = "dereference";
    public static final String EXPRESSION = "expression";
    public static final String FUNCTION = "function";
    public static final String GROUPING = "grouping";
    public static final String INTEGER = "integer";
    public static final String LEFT = "left";
    public static final String MULTIPLICATION = "multiplication";
    public static final String NAME = "name";
    public static final String NEGATION = "negation";
    public static final String NODE = "node";
    public static final String OPERAND = "operand";
    public static final String PRE_INCREMENT = "preIncrement";
    public static final String PROJECT = "project";
    public static final String RETURN = "return";
    public static final String RETURN_TYPE = "returnType";
    public static final String RIGHT = "right";
    public static final String STATEMENT = "statement";
    public static final String SUBTRACTION = "subtraction";
    public static final String TRANSLATION_UNIT = "translationUnit";
    public static final String TYPE = "type";
    public static final String VALUE = "value";
    public static final String VARIABLE = "variable";

    private Identifiers() {
    }
}
