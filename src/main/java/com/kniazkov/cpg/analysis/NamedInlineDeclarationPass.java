/*
 * Copyright 2027 Ivan Kniazkov
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.DeclarationKind;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.cpp.CppClass;

/** Publishes actual named inline definitions after their ordinary fields have been indexed. */
final class NamedInlineDeclarationPass implements Pass {
    private final boolean localOnly;

    NamedInlineDeclarationPass() { this(false); }

    NamedInlineDeclarationPass(final boolean localOnly) { this.localOnly=localOnly; }

    static boolean hasLocalPotential(final Graph graph) {
        return graph.treeNodes().stream().anyMatch(node -> node instanceof Declaration group
            && group.namedClassSpecifier().filter(clazz -> group.declarators().stream()
                .noneMatch(d -> d.name().equals(clazz.name()))).isPresent()
            && graph.parent(group).orElse(null) instanceof Block block && block.statements().contains(group));
    }

    static boolean hasPotential(final Graph graph) {
        return graph.treeNodes().stream().anyMatch(node -> node instanceof Declaration group
            && group.namedClassSpecifier().isPresent());
    }

    @Override
    public void run(final Graph graph, final Writer writer) {
        // Do not repair a previously claimed imported declaration sequence.
        if (graph.treeNodes().stream().anyMatch(node -> node instanceof CppClass clazz
            && PendingInlineClassNames.isInline(graph,clazz)
            && (!graph.incoming(clazz,Relation.DECLARES).isEmpty()
                || graph.declarationKind(clazz).isPresent()
                || graph.property(clazz,Properties.DECLARATION_OFFSET).isPresent()))) return;
        for (final var node:graph.treeNodes()) {
            if (!(node instanceof CppClass clazz) || !PendingInlineClassNames.isInline(graph,clazz)) continue;
            final var site=InlineClassWitness.actual(graph,clazz);
            if (site==null || localOnly && !(site.owner() instanceof Block)) continue;
            writer.addEdge(site.scope(),clazz,Relation.DECLARES);
            writer.addProperty(clazz,Properties.DECLARATION_KIND,DeclarationKind.TYPE_DEFINITION.name());
            writer.addProperty(clazz,Properties.DECLARATION_OFFSET,site.nameEnd());
        }
    }
}
