/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Parameter;
import java.util.List;

/** Conservative arity checks shared by the existing exact call and constructor proofs. */
public final class CallableClauseProof {
    private CallableClauseProof() { }

    /**
     * The syntax of a sole unnamed named type may denote the special void
     * clause. Normalizing that alias into the signature is a later analysis.
     * Known non-void types and explicitly written derived types do not have
     * this particular ambiguity.
     */
    public static boolean possibleVoidAlias(final Graph graph, final List<Parameter> parameters) {
        if (parameters.size() != 1) return false;
        final var parameter = parameters.getFirst();
        if (parameter.name().isPresent() || parameter.typeIdentifier().isEmpty()
            || parameter.declarator().isPresent() || !parameter.normalizedType().equals(parameter.typeName())) {
            return false;
        }
        final var type = ExactCallResolver.singleTarget(graph, parameter, Relation.HAS_TYPE);
        return !(type instanceof ComputedType computed) || computed.kind() == ComputedType.Kind.VOID;
    }
}
