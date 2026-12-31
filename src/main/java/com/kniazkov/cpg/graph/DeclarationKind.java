/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.graph;

/** Classification of one declaration occurrence, independent of linkage and entity identity. */
public enum DeclarationKind {

    DECLARATION_ONLY(false, false),
    DEFINITION(true, false),
    TYPE_ALIAS(false, true),
    TYPE_DECLARATION(false, true),
    TYPE_DEFINITION(true, true);

    private final boolean definition;
    private final boolean typeName;

    DeclarationKind(final boolean definition, final boolean typeName) {
        this.definition = definition;
        this.typeName = typeName;
    }

    /** Whether this occurrence itself is a definition. */
    public boolean isDefinition() {
        return definition;
    }

    /** Whether it introduces a type name rather than an object or callable name. */
    public boolean introducesTypeName() {
        return typeName;
    }
}
