/*
 * Copyright 2027 Ivan Kniazkov
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.Identifier;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.AmbiguousStatement;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Only the type category of an actual earlier direct local inline definition or distinct alias. */
final class LocalInlineAlternativeClassifier {
    private static final ElaboratedAlternativeClassifier.Category UNKNOWN=ElaboratedAlternativeClassifier.Category.UNKNOWN;
    private static final ElaboratedAlternativeClassifier.Category TYPE=ElaboratedAlternativeClassifier.Category.TYPE;

    private LocalInlineAlternativeClassifier() { }

    static ElaboratedAlternativeClassifier.Category category(final Graph graph, final AmbiguousStatement choice,
                                                             final ClassOccurrenceReplay replay, final UnresolvedNameShadows shadows,
                                                             final List<Fragment> invocations) {
        final Identifier token=ElaboratedAlternativeClassifier.witness(graph,choice);
        if(token==null || macro(choice,invocations) || !(graph.parent(choice).orElse(null) instanceof Block block) || !block.statements().contains(choice)) return UNKNOWN;
        final var path=ElaboratedLookup.actualPath(graph,block,choice);
        // Do not expand member, constructor, or controlled-scope lookup.
        if(path.isEmpty() || path.stream().anyMatch(frame -> !(frame.owner() instanceof Block
            || frame.owner() instanceof TranslationUnit || frame.owner() instanceof Function fn
                && fn.bodyOptional().orElse(null)==frame.child() && graph.parent(fn).orElse(null) instanceof TranslationUnit))) return UNKNOWN;
        final Set<Integer> ordinals=new HashSet<>();
        ordinals.add(token.property(Properties.TOKEN_ORDINAL).orElseThrow());
        for(final var frame:path) {
            if(shadows.blocks(frame.scope(),token.name(),token)) return UNKNOWN;
            final var candidates=ElaboratedLookup.categoryCandidates(graph,frame,token,ordinals,replay,choice);
            if(candidates==null) return UNKNOWN;
            if(candidates.isEmpty()) continue;
            if(!(frame.owner() instanceof Block owner) || parameterCollision(graph,owner,token.name())) return UNKNOWN;
            if(candidates.stream().allMatch(node->node instanceof CppClass || replay.accepted(node))) {
                final var actual=candidates.stream().filter(CppClass.class::isInstance).map(CppClass.class::cast)
                    .map(clazz->InlineClassWitness.committed(graph,clazz)).filter(site->earlier(site,owner,frame.child())).toList();
                if(actual.size()!=1 || candidates.stream().anyMatch(node->macroSite(graph,node,invocations))
                    || !ClassNameIndex.categoryClassPrefix(graph,frame.scope(),candidates,replay)) return UNKNOWN;
                return TYPE;
            }
            // A same-scope value, competing alias, or class/alias collision is
            // not a new category proof. Closer proved values use the old path.
            if(candidates.size()!=1 || !(candidates.getFirst() instanceof Declarator alias)
                || !(graph.parent(alias).orElse(null) instanceof Declaration group) || !group.isTypedef()
                || group.namedClassSpecifier().isEmpty()) return UNKNOWN;
            final CppClass clazz=group.namedClassSpecifier().orElseThrow();
            final var site=InlineClassWitness.committed(graph,clazz);
            if(!earlier(site,owner,frame.child()) || !InlineClassWitness.declared(graph,site,alias)
                || macro(group,invocations) || parameterCollision(graph,owner,clazz.name()) || shadows.blocks(frame.scope(),clazz.name(),alias)) return UNKNOWN;
            // Validate the class prefix at the actual alias declaration, not
            // at a speculative use token of another name. The private replay
            // may include an independently proved earlier elaborated anchor.
            final var aliasOrdinals=new HashSet<Integer>();
            aliasOrdinals.add(alias.property(Properties.TOKEN_ORDINAL).orElseThrow());
            final List<Node> prefix=ElaboratedLookup.ordinaryCandidates(graph,new ElaboratedLookup.Frame(owner,group,frame.scope()),
                alias,clazz.name(),aliasOrdinals,replay);
            if(prefix==null || !prefix.contains(clazz) || prefix.stream().anyMatch(node->macroSite(graph,node,invocations))
                || !ClassNameIndex.categoryClassPrefix(graph,frame.scope(),prefix,replay)) return UNKNOWN;
            return TYPE;
        }
        return UNKNOWN;
    }

    private static boolean macroSite(final Graph graph, final Node node, final List<Fragment> invocations) {
        final Node written=graph.parent(node).filter(Declaration.class::isInstance).orElse(node);
        return macro(written,invocations);
    }

    private static boolean macro(final Node node, final List<Fragment> invocations) {
        final Fragment range=node.fragment().orElse(null);
        return range==null || invocations.stream().anyMatch(actual -> actual.source()==range.source()
            && actual.begin().offset()<range.end().offset() && actual.end().offset()>range.begin().offset());
    }

    private static boolean earlier(final InlineClassWitness.Site site, final Block owner, final Node child) {
        if(site==null || site.owner()!=owner) return false;
        final int at=owner.statements().indexOf(site.group()), use=owner.statements().indexOf(child);
        return at>=0 && at<use;
    }

    private static boolean parameterCollision(final Graph graph, final Block owner, final String name) {
        return graph.parent(owner).orElse(null) instanceof Function function && function.bodyOptional().orElse(null)==owner
            && function.parameters().stream().anyMatch(parameter->parameter.name().filter(name::equals).isPresent());
    }
}
