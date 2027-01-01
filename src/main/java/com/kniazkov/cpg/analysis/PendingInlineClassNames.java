/*
 * Copyright 2027 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Scope;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** Actual written inline names are barriers only until their independent identity proof exists. */
public final class PendingInlineClassNames {
    private record Site(Declaration group, CppClass clazz, Node token, Node owner) { }

    private final Graph graph;
    private final Map<Node,Map<String,List<Site>>> pending=new IdentityHashMap<>();

    public PendingInlineClassNames(final Graph graph, final List<Declaration> groups) {
        this.graph=graph;
        for (final Declaration group:groups) {
            final CppClass clazz=group.namedClassSpecifier().orElseThrow();
            final Node owner=graph.parent(group).orElse(null);
            if (owner==null || !actualMember(owner,group)) continue;
            add(owner,clazz.name(),new Site(group,clazz,clazz,owner));
            // The actual inline body may contain its own name. It is not a
            // verified injected name, and must not reveal an outer binding.
            add(clazz,clazz.name(),new Site(group,clazz,clazz,clazz));
            if (group.isTypedef()) for (final var alias:group.declarators()) {
                add(owner,alias.name(),new Site(group,clazz,alias,owner));
            }
        }
    }

    private void add(final Node owner, final String name, final Site site) {
        pending.computeIfAbsent(owner,unused->new HashMap<>()).computeIfAbsent(name,unused->new ArrayList<>()).add(site);
    }

    static boolean isInline(final Graph graph, final CppClass clazz) {
        return graph.parent(clazz).filter(Declaration.class::isInstance).map(Declaration.class::cast)
            .filter(group->group.namedClassSpecifier().orElse(null)==clazz).isPresent();
    }

    private static List<? extends Node> members(final Node owner) {
        return switch (owner) {
            case TranslationUnit unit when unit.declarationSequenceKnown() -> unit.declarations();
            case Block block -> block.statements();
            case CppClass clazz when clazz.isDefinition() -> clazz.members();
            default -> List.of();
        };
    }

    private static boolean actualMember(final Node owner, final Declaration group) {
        return members(owner).contains(group);
    }

    /** Only a proved earlier use may pass the pending name in this exact lexical scope. */
    public boolean blocks(final Scope scope, final String name, final Node use) {
        if (pending.isEmpty() || scope==null) return false;
        return blocksOwner(ClassNameIndex.scopeSyntax(graph,scope),name,use);
    }

    /** Imported FOUND lookup must not skip a relevant pending owner, even if its scope was omitted. */
    public boolean blocksThrough(final Node use, final Scope chosen, final String name) {
        if (pending.isEmpty()) return false;
        final Node stop=ClassNameIndex.scopeSyntax(graph,chosen);
        for (Node owner=use;owner!=null;owner=graph.parent(owner).orElse(null)) {
            if (blocksOwner(owner,name,use)) return true;
            if (owner==stop || owner instanceof TranslationUnit) break;
        }
        return false;
    }

    private boolean blocksOwner(final Node owner, final String name, final Node use) {
        return pending.getOrDefault(owner,Map.of()).getOrDefault(name,List.of()).stream()
            .anyMatch(site->{
                // A committed actual definition discharges its class name; an
                // alias additionally needs its own exact ordinary declaration.
                // Canonical type computation is separate, not recursive replay here.
                try {
                    final var actual=InlineClassWitness.committed(graph,site.clazz());
                    if (actual!=null && (site.token()==site.clazz()
                        || site.token() instanceof com.kniazkov.cpg.tree.Declarator alias
                            && InlineClassWitness.declared(graph,actual,alias))) return false;
                    return !later(site,use);
                }
                catch(final IllegalStateException malformed) { return true; }
            });
    }

    private boolean later(final Site site, final Node use) {
        // A use inside the actual class body is already after its class-id.
        if (site.owner()==site.clazz()) return false;
        final Node scopeNode=ClassNameIndex.single(graph,site.owner(),Relation.HAS_SCOPE);
        if (!(scopeNode instanceof Scope scope) || ClassNameIndex.scopeSyntax(graph,scope)!=site.owner()
            || graph.scope(site.group()).orElse(null)!=scope || graph.parent(site.group()).orElse(null)!=site.owner()
            || graph.parent(site.clazz()).orElse(null)!=site.group() || !isInline(graph,site.clazz())) return false;
        if (site.token()!=site.clazz() && graph.parent(site.token()).orElse(null)!=site.group()) return false;
        final var ordered=members(site.owner());
        final Node active=ClassNameIndex.directChild(graph,use,site.owner());
        final int before=ordered.indexOf(active), after=ordered.indexOf(site.group());
        if (before<0 || after<0 || before>after || before==after && site.token()==site.clazz()) return false;
        final int ordinal=site.token().property(Properties.TOKEN_ORDINAL).orElse(-1);
        final int boundary=site.token().property(Properties.DECLARATION_ORDER).orElse(-1);
        final int useOrdinal=use.property(Properties.TOKEN_ORDINAL).orElse(-1);
        if (ordinal<0 || boundary<=ordinal || useOrdinal<0 || useOrdinal>=ordinal
            || !graph.property(site.token(),Properties.TOKEN_ORDINAL).equals(site.token().property(Properties.TOKEN_ORDINAL))
            || !graph.property(site.token(),Properties.DECLARATION_ORDER).equals(site.token().property(Properties.DECLARATION_ORDER))
            || !graph.property(use,Properties.TOKEN_ORDINAL).equals(use.property(Properties.TOKEN_ORDINAL))
            || site.token()==site.clazz() && boundary!=ordinal+1) return false;
        final Fragment target=site.token().fragment().orElse(null);
        final Fragment earlier=use.fragment().orElse(null);
        final Fragment group=site.group().fragment().orElse(null);
        // Structural order and the actual physical ranges must agree with
        // modern token order. Missing or macro-hidden evidence stays pending.
        return target!=null && earlier!=null && group!=null && target.source()==group.source()
            && earlier.source()==target.source() && target.begin().offset()>=group.begin().offset()
            && target.end().offset()<=group.end().offset() && earlier.end().offset()<=target.begin().offset()
            && !macro(site.token()) && !macro(site.group()) && !macro(use);
    }

    private boolean macro(final Node node) {
        return graph.edges(node).stream().anyMatch(edge->edge.relation()==Relation.HAS_MACRO_EXPANSION);
    }
}
