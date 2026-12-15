/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis.dataflow;

import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Node;
import java.util.Objects;

/** A storage location identified by syntax occurrences, not by their names or types. */
public sealed interface StorageLocation permits StorageLocation.Local, StorageLocation.Field {

    /** A directly bound local variable or parameter. */
    record Local(Node declaration) implements StorageLocation {

        /** Creates a local slot key. */
        public Local {
            Objects.requireNonNull(declaration, "declaration");
        }
    }

    /** A field declaration on one local object identified by its declaration occurrence. */
    record Field(Declarator receiver, Declarator declaration) implements StorageLocation {

        /** Creates a key for a particular receiver and field pair. */
        public Field {
            Objects.requireNonNull(receiver, "receiver");
            Objects.requireNonNull(declaration, "declaration");
        }
    }
}
