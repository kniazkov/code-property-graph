/*
 * Copyright 2027 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.cpp.CppLexer;
import com.kniazkov.cpg.parser.cpp.CppToken;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.MetadataSource;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Scope;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** A member elaborated typedef may introduce its class name outside the class body.
 *  Until the independent introduction proof exists, retain only a position-sensitive barrier. */
public final class PendingMemberTypedefNames {
    private record Site(Node outer, CppClass clazz, Declaration group, Node token, boolean alias) { }

    private final Graph graph;
    private final Map<Node,Map<String,List<Site>>> pending=new IdentityHashMap<>();

    public PendingMemberTypedefNames(final Graph graph, final List<Declaration> groups) {
        this.graph=graph;
        for (final Declaration group:groups) {
            if (!(graph.parent(group).orElse(null) instanceof CppClass clazz) || !clazz.isDefinition()
                || !clazz.members().contains(group)) continue;
            final Node outer=graph.parent(clazz).orElse(null);
            if (outer==null || !members(outer).contains(clazz)) continue;
            final var token=group.typeIdentifier().orElseThrow();
            final var alias=group.declarators().getFirst();
            // The written base can introduce a nonlocal class name. The alias
            // itself is only a real class member, not an outer declaration.
            add(outer,token.name(),new Site(outer,clazz,group,token,false));
            add(clazz,alias.name(),new Site(outer,clazz,group,alias,true));
        }
    }

    private void add(final Node owner, final String name, final Site site) {
        pending.computeIfAbsent(owner,unused->new HashMap<>()).computeIfAbsent(name,unused->new ArrayList<>()).add(site);
    }

    private static List<? extends Node> members(final Node owner) {
        return switch(owner) {
            case TranslationUnit unit -> unit.declarations();
            case Block block -> block.statements();
            default -> List.of();
        };
    }

    public boolean blocks(final Scope scope, final String name, final Node use) {
        return !pending.isEmpty() && scope!=null && blocksOwner(ClassNameIndex.scopeSyntax(graph,scope),name,use);
    }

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
        return pending.getOrDefault(owner,Map.of()).getOrDefault(name,List.of()).stream().anyMatch(site->{
            try { return !earlier(site,use); }
            catch (final IllegalStateException malformed) { return true; }
        });
    }

    private boolean earlier(final Site site, final Node use) {
        final Node outer=site.outer(), clazz=site.clazz(), group=site.group();
        if (outer instanceof TranslationUnit unit && !unit.declarationSequenceKnown()) return false;
        final var token=site.group().typeIdentifier().orElseThrow();
        final var alias=site.group().declarators().getFirst();
        final Node outerScope=ClassNameIndex.single(graph,outer,Relation.HAS_SCOPE);
        final Node bodyScope=ClassNameIndex.single(graph,clazz,Relation.HAS_SCOPE);
        if (!(outerScope instanceof Scope outside) || !(bodyScope instanceof Scope inside)
            || ClassNameIndex.scopeSyntax(graph,outside)!=outer || ClassNameIndex.scopeSyntax(graph,inside)!=clazz
            || ClassNameIndex.single(graph,inside,Relation.PARENT_SCOPE)!=outside
            || graph.scope(group).orElse(null)!=inside || graph.parent(group).orElse(null)!=clazz
            || graph.parent(clazz).orElse(null)!=outer || graph.parent(token).orElse(null)!=group
            || graph.parent(alias).orElse(null)!=group || !members(outer).contains(clazz)
            || !site.clazz().members().contains(group) || !ClassNameIndex.exactLocalPath(graph,use,site.alias()?inside:outside)
            || !modern(clazz,true) || !modern(token,false) || !modern(alias,true) || !modern(use,false)
            || order(clazz)>=order(token) || order(token)>=order(alias) || !written(site)) return false;
        final int useOrdinal=order(use), tokenOrdinal=order(site.token());
        if (useOrdinal>=tokenOrdinal || macro(use)) return false;
        // The enclosing class's own written class-id precedes its body.
        if (use==clazz && !site.alias()) return true;
        final Node direct=ClassNameIndex.directChild(graph,use,outer);
        final int useIndex=members(outer).indexOf(direct), classIndex=members(outer).indexOf(clazz);
        if (useIndex<0 || classIndex<0 || useIndex>classIndex || site.alias() && direct!=clazz) return false;
        if (direct==clazz) {
            final Node member=ClassNameIndex.directChild(graph,use,clazz);
            final int index=site.clazz().members().indexOf(member), boundary=site.clazz().members().indexOf(group);
            if (index<0 || boundary<0 || index>boundary || index==boundary && !site.alias()) return false;
        }
        final Fragment a=use.fragment().orElse(null), b=site.token().fragment().orElse(null);
        return a!=null && b!=null && a.source()==b.source() && a.end().offset()<=b.begin().offset();
    }

    private static int order(final Node node) { return node.property(Properties.TOKEN_ORDINAL).orElse(-1); }

    private boolean modern(final Node node,final boolean boundary) {
        return order(node)>=0 && graph.property(node,Properties.TOKEN_ORDINAL).equals(node.property(Properties.TOKEN_ORDINAL))
            && (!boundary || node.property(Properties.DECLARATION_ORDER).orElse(-1)==order(node)+1
                && graph.property(node,Properties.DECLARATION_ORDER).equals(node.property(Properties.DECLARATION_ORDER)));
    }

    private boolean macro(final Node node) {
        return graph.edges(node).stream().anyMatch(edge->edge.relation()==Relation.HAS_MACRO_EXPANSION);
    }

    /** Actual role, geometry and written class-key/alias; metadata-only imports cannot authenticate absent source bytes. */
    private boolean written(final Site site) {
        final var group=site.group();final var base=group.typeIdentifier().orElseThrow();final var alias=group.declarators().getFirst();
        final Fragment owner=site.clazz().fragment().orElse(null), whole=group.fragment().orElse(null),
            name=base.fragment().orElse(null), aliasRange=alias.fragment().orElse(null);
        if (owner==null || whole==null || name==null || aliasRange==null || owner.source()!=whole.source()
            || whole.source()!=name.source() || whole.source()!=aliasRange.source()
            || owner.begin().offset()>=whole.begin().offset() || whole.end().offset()>=owner.end().offset()
            || whole.begin().offset()>=name.begin().offset() || name.end().offset()>=aliasRange.begin().offset()
            || aliasRange.end().offset()>=whole.end().offset() || macro(group) || macro(base) || macro(alias)) return false;
        try {
            // Validate the stored written specifier sequence even on metadata-only
            // readback. A malformed marker cannot permit an earlier fallback.
            final var lexSpec=CppLexer.lex(new StringSource(group.declSpecifierSpelling()));
            final var lexType=CppLexer.lex(new StringSource(group.typeSpelling()));
            if (!lexSpec.diagnostics().isEmpty() || !lexType.diagnostics().isEmpty()) return false;
            final var spec=lexSpec.tokens().stream().filter(t->t.kind()!=CppToken.Kind.EOF).toList();
            final var type=lexType.tokens().stream().filter(t->t.kind()!=CppToken.Kind.EOF).toList();
            if (spec.stream().filter(t->t.kind()==CppToken.Kind.TYPEDEF).count()!=1
                || !spec.stream().filter(t->t.kind()!=CppToken.Kind.TYPEDEF).map(CppToken::kind).toList()
                    .equals(type.stream().map(CppToken::kind).toList())) return false;
            final String keyName=group.memberElaboratedTypedefKey().orElseThrow();
            final int keyIndex=java.util.stream.IntStream.range(0,spec.size())
                .filter(i->spec.get(i).kind().name().equalsIgnoreCase(keyName)).findFirst().orElse(-1);
            if (keyIndex<0 || keyIndex+1>=spec.size()) return false;
            final CppToken stored=spec.get(keyIndex+1);
            if (stored.kind()!=CppToken.Kind.IDENTIFIER || !stored.nameSpelling().equals(base.name())
                || !type.stream().filter(t->t.kind()==CppToken.Kind.IDENTIFIER).map(CppToken::nameSpelling).toList().equals(List.of(base.name()))
                || name.begin().offset()-whole.begin().offset()!=stored.fragment().begin().offset()
                || name.end().offset()-whole.begin().offset()!=stored.fragment().end().offset()
                || order(alias)-order(base)!=spec.size()-(keyIndex+1)
                || spec.stream().filter(t->t.kind()==CppToken.Kind.CONST).count()!=(group.isConst()?1:0)
                || spec.stream().filter(t->t.kind()==CppToken.Kind.VOLATILE).count()!=(group.isVolatile()?1:0)) return false;
            if (whole.source() instanceof MetadataSource) return true;
            final var lex=CppLexer.lex(new StringSource(whole.source().text(whole)));
            if (!lex.diagnostics().isEmpty()) return false;
            final List<CppToken> tokens=lex.tokens();
            final List<CppToken> written=tokens.stream().filter(t->t.kind()!=CppToken.Kind.EOF).toList();
            if (written.size()<5 || written.getLast().kind()!=CppToken.Kind.SEMICOLON) return false;
            final int start=whole.begin().offset();
            final CppToken key=written.stream().filter(t->t.kind().name().equalsIgnoreCase(group.memberElaboratedTypedefKey().orElseThrow())).findFirst().orElse(null);
            final int index=written.indexOf(key);if(index<0 || index+1>=written.size()) return false;
            final CppToken actual=written.get(index+1), last=written.get(written.size()-2);
            return written.stream().filter(t->t.kind()==CppToken.Kind.TYPEDEF).count()==1
                && actual.kind()==CppToken.Kind.IDENTIFIER && actual.nameSpelling().equals(base.name())
                && last.kind()==CppToken.Kind.IDENTIFIER && last.nameSpelling().equals(alias.name())
                && name.begin().offset()-start==actual.fragment().begin().offset() && name.end().offset()-start==actual.fragment().end().offset()
                && aliasRange.begin().offset()-start==last.fragment().begin().offset() && aliasRange.end().offset()-start==last.fragment().end().offset()
                && order(alias)-order(base)==written.size()-2-(index+1);
        } catch (final IllegalArgumentException malformed) { return false; }
    }
}
