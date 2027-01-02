/*
 * Copyright 2027 Ivan Kniazkov
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.DeclarationKind;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.cpp.CppLexer;
import com.kniazkov.cpg.parser.cpp.CppToken;
import com.kniazkov.cpg.tree.*;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Set;

/** Independent actual inline definition/owner witness; never creates a claim or a type. */
final class InlineClassWitness {
    private InlineClassWitness() { }

    record Site(Declaration group, CppClass clazz, Node owner, Scope scope, int nameEnd, int closeOrdinal) { }

    static Node syntaxOwner(final Graph graph, final CppClass clazz) {
        return graph.parent(clazz).filter(Declaration.class::isInstance).map(Declaration.class::cast)
            .filter(group->group.namedClassSpecifier().orElse(null)==clazz).flatMap(graph::parent).orElse(null);
    }

    /** Only actual direct class-specifier groups, not a member sequence for the introduction producer. */
    static List<? extends Node> explicitItems(final Node owner) {
        return switch(owner) {
            case TranslationUnit unit when unit.declarationSequenceKnown() -> unit.declarations();
            case Block block -> block.statements();
            case CppClass clazz when clazz.isDefinition() -> clazz.members();
            case null, default -> List.of();
        };
    }

    static Node item(final Graph graph, final CppClass clazz) {
        return PendingInlineClassNames.isInline(graph,clazz)?graph.parent(clazz).orElse(null):clazz;
    }

    static Site committed(final Graph graph, final CppClass clazz) {
        if (graph.incoming(clazz,Relation.DECLARES).isEmpty()) return null;
        final Site site=actual(graph,clazz);
        if (site==null || !graph.incoming(clazz,Relation.DECLARES).equals(Set.of(site.scope()))
            || graph.declarationKind(clazz).orElse(null)!=DeclarationKind.TYPE_DEFINITION
            || graph.property(clazz,Properties.DECLARATION_OFFSET).orElse(-1)!=site.nameEnd()) return null;
        return site;
    }

    static Site actual(final Graph graph, final CppClass clazz) {
        try {
            if (!(graph.parent(clazz).orElse(null) instanceof Declaration group)
                || group.namedClassSpecifier().orElse(null)!=clazz || !clazz.isDefinition()
                || group.declarators().isEmpty() || group.declarators().size()!=group.initDeclarators().size()) return null;
            final Node owner=graph.parent(group).orElse(null);
            final boolean sameName=group.declarators().stream().anyMatch(d->d.name().equals(clazz.name()));
            // Only the direct, unqualified, single same-name alias has the
            // exact identity of this body. Other mixed declarations remain pending.
            if (sameName && !SameNameInlineAlias.syntax(graph,group,clazz,owner)) return null;
            if (!explicitItems(owner).contains(group)) return null;
            if (owner instanceof CppClass enclosing) {
                final Node parent=graph.parent(enclosing).orElse(null);
                if (!(parent instanceof TranslationUnit || parent instanceof Block) || !explicitItems(parent).contains(enclosing)) return null;
            } else if (!(owner instanceof TranslationUnit || owner instanceof Block)) return null;
            final Node scopeNode=ClassNameIndex.single(graph,owner,Relation.HAS_SCOPE);
            final Node bodyNode=ClassNameIndex.single(graph,clazz,Relation.HAS_SCOPE);
            if (!(scopeNode instanceof Scope scope) || !(bodyNode instanceof Scope body)
                || ClassNameIndex.scopeSyntax(graph,scope)!=owner || ClassNameIndex.scopeSyntax(graph,body)!=clazz
                || ClassNameIndex.single(graph,body,Relation.PARENT_SCOPE)!=scope || graph.scope(group).orElse(null)!=scope
                || !ClassNameIndex.exactLocalPath(graph,clazz,scope) || !modern(graph,clazz,true) || damaged(graph,group)) return null;
            final Fragment whole=group.fragment().orElse(null), range=clazz.fragment().orElse(null);
            if (!inside(whole,range) || range.end().offset()>=whole.end().offset()) return null;
            final var stored=CppLexer.lex(new StringSource(group.declSpecifierSpelling()));
            if (!stored.diagnostics().isEmpty()) return null;
            final var tokens=stored.tokens();int key=0;
            while(key<tokens.size() && specifier(tokens.get(key).kind())) key++;
            if (key+2>=tokens.size() || !tokens.get(key).kind().name().equals(clazz.key().name())
                || tokens.get(key+1).kind()!=CppToken.Kind.IDENTIFIER || !tokens.get(key+1).nameSpelling().equals(clazz.name())
                || tokens.get(key+2).kind()!=CppToken.Kind.LEFT_BRACE) return null;
            int depth=0,close=-1;
            for(int i=key+2;i<tokens.size();i++) {
                final var kind=tokens.get(i).kind();if(kind==CppToken.Kind.LEFT_BRACE) depth++;
                else if(kind==CppToken.Kind.RIGHT_BRACE && --depth==0) {close=i;break;}
            }
            if (close<0) return null;
            for (int i=close+1;i<tokens.size()-1;i++) if (!specifier(tokens.get(i).kind())) return null;
            // The separate serialized base spelling must agree with the actual
            // specifier sequence. Only outer storage/typedef tokens are excluded;
            // every class-body token and every cv qualifier is retained.
            final var type=CppLexer.lex(new StringSource(group.typeSpelling()));
            if (!type.diagnostics().isEmpty()) return null;
            final var baseTokens=new java.util.ArrayList<WrittenToken>();
            for(int i=0;i<tokens.size()-1;i++) {
                final CppToken token=tokens.get(i);
                if ((i<key || i>close) && token.kind()!=CppToken.Kind.CONST && token.kind()!=CppToken.Kind.VOLATILE) continue;
                baseTokens.add(new WrittenToken(token.kind(),token.spelling()));
            }
            if(!baseTokens.equals(type.tokens().stream().filter(t->t.kind()!=CppToken.Kind.EOF)
                .map(t->new WrittenToken(t.kind(),t.spelling())).toList())) return null;
            final int start=whole.begin().offset(), nameEnd=start+tokens.get(key+1).fragment().end().offset();
            if (range.begin().offset()!=start+tokens.get(key).fragment().begin().offset()
                || range.end().offset()!=start+tokens.get(close).fragment().end().offset()) return null;
            final int ordinal=clazz.property(Properties.TOKEN_ORDINAL).orElseThrow(), closeOrdinal=ordinal+close-(key+1);
            final var modifiers=new java.util.ArrayList<CppToken.Kind>();
            for(int i=0;i<key;i++) modifiers.add(tokens.get(i).kind());
            for(int i=close+1;i<tokens.size()-1;i++) modifiers.add(tokens.get(i).kind());
            if(modifiers.stream().filter(k->k==CppToken.Kind.TYPEDEF).count()!=(group.isTypedef()?1:0)
                || modifiers.stream().filter(k->k==CppToken.Kind.CONST).count()!=(group.isConst()?1:0)
                || modifiers.stream().filter(k->k==CppToken.Kind.VOLATILE).count()!=(group.isVolatile()?1:0)
                || !modifiers.stream().filter(k->k!=CppToken.Kind.TYPEDEF && k!=CppToken.Kind.CONST && k!=CppToken.Kind.VOLATILE)
                    .map(Enum::name).toList().equals(group.storageClass().map(storage->List.of(storage.name())).orElse(List.of()))) return null;
            // The separate actual body members must be inside the written braces,
            // in their real physical and logical order, in the actual body scope.
            int memberEnd=start+tokens.get(key+2).fragment().end().offset();
            for(final Node member:clazz.members()) {
                final Fragment m=member.fragment().orElse(null);
                if (graph.parent(member).orElse(null)!=clazz || !inside(range,m) || m.begin().offset()<memberEnd
                    || m.end().offset()>start+tokens.get(close).fragment().begin().offset()
                    || graph.scope(member).orElse(null)!=body) return null;
                memberEnd=m.end().offset();
                if(member instanceof Declaration fieldGroup) {
                    final var base=fieldGroup.typeIdentifier().orElse(null);
                    if(base!=null && (!modern(graph,base,false) || !storedName(tokens,key+1,ordinal,start,base,base.fragment().orElse(null)))) return null;
                    int previous=base==null?ordinal:base.property(Properties.TOKEN_ORDINAL).orElseThrow();
                    for(final var field:fieldGroup.declarators()) {
                        if(!modern(graph,field,false) || !storedName(tokens,key+1,ordinal,start,field,field.fragment().orElse(null))
                            || field.property(Properties.TOKEN_ORDINAL).orElseThrow()<=previous
                            || field.property(Properties.TOKEN_ORDINAL).orElseThrow()>=closeOrdinal
                            || !graph.incoming(field,Relation.DECLARES).equals(Set.of(body)) || graph.declarationKind(field).isEmpty()) return null;
                        previous=field.property(Properties.TOKEN_ORDINAL).orElseThrow();
                    }
                }
            }
            int previousEnd=range.end().offset(), previousOrdinal=closeOrdinal;
            for(final var declarator:group.declarators()) {
                final Fragment piece=declarator.fragment().orElse(null);
                if(graph.parent(declarator).orElse(null)!=group || !inside(whole,piece) || piece.begin().offset()<previousEnd
                    || piece.end().offset()>=whole.end().offset() || !modern(graph,declarator,false)
                    || declarator.property(Properties.TOKEN_ORDINAL).orElseThrow()<=previousOrdinal
                    || declarator.property(Properties.DECLARATION_ORDER).orElse(-1)<=declarator.property(Properties.TOKEN_ORDINAL).orElseThrow()
                    || !graph.property(declarator,Properties.DECLARATION_ORDER).equals(declarator.property(Properties.DECLARATION_ORDER))) return null;
                if(declarator==group.declarators().getFirst() && declarator.group().isEmpty() && declarator.modifiers().isEmpty()
                    && declarator.property(Properties.TOKEN_ORDINAL).orElseThrow()!=ordinal+tokens.size()-1-(key+1)) return null;
                previousEnd=piece.end().offset();previousOrdinal=declarator.property(Properties.DECLARATION_ORDER).orElseThrow()-1;
            }
            if (!(whole.source() instanceof MetadataSource)) {
                final var physical=CppLexer.lex(new StringSource(whole.source().text(whole)));
                final var raw=physical.tokens();
                if (!physical.diagnostics().isEmpty() || raw.size()<=close+2
                    || raw.get(raw.size()-2).kind()!=CppToken.Kind.SEMICOLON
                    || start+raw.get(raw.size()-2).fragment().end().offset()!=whole.end().offset()) return null;
                for(int i=0;i<=close;i++) if(raw.get(i).kind()!=tokens.get(i).kind()
                    || !raw.get(i).fragment().begin().equals(tokens.get(i).fragment().begin())
                    || !raw.get(i).fragment().end().equals(tokens.get(i).fragment().end())) return null;
                if (!raw.get(key+1).nameSpelling().equals(clazz.name())) return null;
                for(final var declarator:group.declarators()) {
                    final int i=key+1+declarator.property(Properties.TOKEN_ORDINAL).orElseThrow()-ordinal;
                    final Fragment piece=declarator.fragment().orElseThrow();
                    if(i<=close || i>=raw.size()-2 || raw.get(i).kind()!=CppToken.Kind.IDENTIFIER
                        || !raw.get(i).nameSpelling().equals(declarator.name())
                        || start+raw.get(i).fragment().begin().offset()<piece.begin().offset()
                        || start+raw.get(i).fragment().end().offset()>piece.end().offset()) return null;
                }
            }
            final Site site=new Site(group,clazz,owner,scope,nameEnd,closeOrdinal);
            return !sameName || SameNameInlineAlias.declared(graph,site) ? site : null;
        } catch(final IllegalStateException | IllegalArgumentException malformed) {return null;}
    }

    /** A class claim alone cannot authorize an omitted or forged containing declarator. */
    static boolean declared(final Graph graph, final Site site, final Declarator declarator) {
        if (site==null || !site.group().declarators().contains(declarator)) return false;
        final Declaration group=site.group();
        final DeclarationKind kind=group.isTypedef()?DeclarationKind.TYPE_ALIAS
            : group.storageClass().orElse(null)==StorageClass.STATIC && site.owner() instanceof CppClass
                || group.storageClass().orElse(null)==StorageClass.EXTERN && declarator.initializer().isEmpty()
                ? DeclarationKind.DECLARATION_ONLY : DeclarationKind.DEFINITION;
        return AnonymousClassIdentity.actualDeclarator(graph,group,declarator,site.scope(),site.closeOrdinal()+1,
            site.clazz().fragment().orElseThrow().end().offset(),kind);
    }

    static boolean completedAt(final Graph graph, final CppClass clazz, final Node use) {
        final Site site=committed(graph,clazz);
        if(site==null || !modern(graph,use,false) || !ClassNameIndex.exactLocalPath(graph,use,site.scope())
            || use.property(Properties.TOKEN_ORDINAL).orElseThrow()<=site.closeOrdinal()) return false;
        final Fragment body=clazz.fragment().orElse(null), written=use.fragment().orElse(null);
        if (body==null || written==null || body.source()!=written.source() || written.begin().offset()<body.end().offset()) return false;
        final var items=explicitItems(site.owner());final Node active=ClassNameIndex.directChild(graph,use,site.owner());
        final int a=items.indexOf(active), b=items.indexOf(site.group());
        return a>b || a==b && graph.parent(use).orElse(null)==site.group() && site.group().declarators().contains(use);
    }

    private record WrittenToken(CppToken.Kind kind,String spelling) { }

    private static boolean storedName(final List<CppToken> tokens,final int className,final int ordinal,
                                      final int start,final Node node,final Fragment piece) {
        if(piece==null) return false;
        final int i=className+node.property(Properties.TOKEN_ORDINAL).orElse(-1)-ordinal;
        return i>className && i<tokens.size()-1 && tokens.get(i).kind()==CppToken.Kind.IDENTIFIER
            && node.property(Properties.NAME).filter(tokens.get(i).nameSpelling()::equals).isPresent()
            && start+tokens.get(i).fragment().begin().offset()>=piece.begin().offset()
            && start+tokens.get(i).fragment().end().offset()<=piece.end().offset();
    }

    private static boolean specifier(final CppToken.Kind k) {
        return switch(k) {case TYPEDEF,CONST,VOLATILE,STATIC,EXTERN,AUTO,REGISTER,MUTABLE -> true;default -> false;};
    }

    private static boolean inside(final Fragment outer,final Fragment part) {
        return outer!=null && part!=null && outer.source()==part.source() && outer.begin().offset()<=part.begin().offset()
            && part.begin().offset()<part.end().offset() && part.end().offset()<=outer.end().offset();
    }

    private static boolean modern(final Graph graph, final Node node, final boolean nameBoundary) {
        return node.property(Properties.TOKEN_ORDINAL).isPresent()
            && graph.property(node,Properties.TOKEN_ORDINAL).equals(node.property(Properties.TOKEN_ORDINAL))
            && (!nameBoundary || node.property(Properties.DECLARATION_ORDER).orElse(-1)==node.property(Properties.TOKEN_ORDINAL).orElseThrow()+1
                && graph.property(node,Properties.DECLARATION_ORDER).equals(node.property(Properties.DECLARATION_ORDER)));
    }

    private static boolean damaged(final Graph graph,final Node root) {
        final var pending=new ArrayDeque<Node>();pending.push(root);
        while(!pending.isEmpty()) {
            final Node node=pending.pop();
            if(node instanceof SyntaxError || node instanceof AlternativeNode
                || graph.edges(node).stream().anyMatch(e->e.relation()==Relation.HAS_MACRO_EXPANSION)) return true;
            for(final var role:node.type().children()) pending.addAll(node.children(role.tag()));
        }
        return false;
    }
}
