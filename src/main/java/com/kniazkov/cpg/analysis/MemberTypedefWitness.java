/*
 * Copyright 2027 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.DeclarationKind;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.cpp.CppLexer;
import com.kniazkov.cpg.parser.cpp.CppToken;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.Identifier;
import com.kniazkov.cpg.tree.MetadataSource;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Position;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Scope;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.util.List;
import java.util.Set;

/** Independent written member typedef site, not a lookup or declaration-introduction verdict. */
final class MemberTypedefWitness {
    private MemberTypedefWitness() { }

    record Site(Node outer, Scope outside, CppClass clazz, Scope inside, Declaration group,
                Identifier token, Declarator alias, String key, int memberIndex, int outerIndex,
                int nameEnd, int boundary) { }

    static Site actual(final Graph graph, final Identifier token) {
        try {
            return inspect(graph,token);
        } catch (final IllegalArgumentException | IllegalStateException | IndexOutOfBoundsException malformed) {
            return null; // Metadata or physical geometry that cannot be checked is not a witness.
        }
    }

    private static Site inspect(final Graph graph, final Identifier token) {
        if (!(graph.parent(token).orElse(null) instanceof Declaration group)
            || group.typeIdentifier().orElse(null)!=token || !group.isTypedef()
            || group.elaboratedClassKey().isPresent() || group.inlineClassSpecifier().isPresent()
            || group.storageClass().isPresent() || group.declarators().size()!=1 || group.initDeclarators().size()!=1
            || group.namedType().filter(token.name()::equals).isEmpty()) return null;
        final String key=group.memberElaboratedTypedefKey().orElse(null);
        if (!"class".equals(key) && !"struct".equals(key) && !"union".equals(key)) return null;
        final Declarator alias=group.declarators().getFirst();
        if (graph.parent(alias).orElse(null)!=group || alias.group().isPresent()
            || !alias.modifiers().isEmpty() || !alias.suffixes().isEmpty() || alias.initializer().isPresent()) return null;
        if (!(graph.parent(group).orElse(null) instanceof CppClass clazz) || !clazz.isDefinition()
            || !ClassNameIndex.valid(graph,clazz)) return null;
        final Node outer=graph.parent(clazz).orElse(null);
        final List<? extends Node> items=ClassNameIndex.sequence(outer);
        if (!(outer instanceof TranslationUnit || outer instanceof Block) || items==null) return null;
        final int outerIndex=unique(items,clazz), memberIndex=unique(clazz.members(),group);
        if (outerIndex<0 || memberIndex<0) return null;
        // Derive both scopes from their actual owning syntax. The token's
        // persisted declaration edge never chooses the outside scope.
        final Node outerNode=ClassNameIndex.single(graph,outer,Relation.HAS_SCOPE);
        final Node insideNode=ClassNameIndex.single(graph,clazz,Relation.HAS_SCOPE);
        if (!(outerNode instanceof Scope outside) || !(insideNode instanceof Scope inside) || outside==inside
            || ClassNameIndex.scopeSyntax(graph,outside)!=outer || ClassNameIndex.scopeSyntax(graph,inside)!=clazz
            || ClassNameIndex.single(graph,inside,Relation.PARENT_SCOPE)!=outside
            || ClassNameIndex.owner(graph,clazz)!=outside || !graph.incoming(clazz,Relation.DECLARES).equals(Set.of(outside))
            || graph.scope(group).orElse(null)!=inside || graph.scope(token).orElse(null)!=inside || graph.scope(alias).orElse(null)!=inside
            || !ClassNameIndex.exactLocalPath(graph,token,outside) || !ClassNameIndex.exactLocalPath(graph,alias,outside)
            || !ClassNameIndex.exactLocalPath(graph,clazz,outside)
            || !graph.incoming(alias,Relation.DECLARES).equals(Set.of(inside))
            || graph.declarationKind(alias).orElse(null)!=DeclarationKind.TYPE_ALIAS) return null;
        if (!properties(graph,group,clazz,token,alias) || !modern(graph,clazz,true)
            || !modern(graph,token,false) || !modern(graph,alias,true)) return null;
        if (order(clazz)>=order(token) || order(token)>=order(alias) || order(token)==Integer.MAX_VALUE) return null;
        final var whole=group.fragment().orElse(null);
        final var name=token.fragment().orElse(null);
        final var aliasName=alias.fragment().orElse(null);
        final var body=clazz.fragment().orElse(null);
        if (!inside(body,whole) || !inside(whole,name) || !inside(whole,aliasName)
            || body.begin().offset()>=whole.begin().offset() || whole.end().offset()>=body.end().offset()
            || name.begin().offset()<=whole.begin().offset() || name.end().offset()>=aliasName.begin().offset()
            || aliasName.end().offset()>=whole.end().offset()
            || aliasName.end().offset()-aliasName.begin().offset()!=alias.name().length()
            || name.end().offset()-name.begin().offset()!=token.name().length()
            || graph.property(alias,Properties.DECLARATION_OFFSET).orElse(-1)!=aliasName.end().offset()
            || graph.property(clazz,Properties.DECLARATION_OFFSET).filter(end->end>body.begin().offset()
                && end<=whole.begin().offset()).isEmpty()) return null;
        if (!siblings(graph,outer,items,outerIndex,clazz,order(token),order(alias))
            || !siblings(graph,clazz,clazz.members(),memberIndex,group,order(token),order(alias))) return null;
        if (List.of(clazz,group,token,alias).stream().anyMatch(node->graph.edges(node).stream()
            .anyMatch(edge->edge.relation()==Relation.HAS_MACRO_EXPANSION))) return null;
        final int boundary=order(token)+1;
        // A fully present claim can be checked for structural consistency,
        // but even that is not evidence that a name was absent or introduced.
        final Set<Node> claims=graph.incoming(token,Relation.DECLARES);
        final var kind=graph.property(token,Properties.DECLARATION_KIND);
        final var point=graph.property(token,Properties.DECLARATION_ORDER);
        final boolean reference=graph.edges(token).stream().anyMatch(e->e.relation()==Relation.REFERS_TO);
        if (graph.edges(token).stream().anyMatch(e->e.relation()==Relation.REFERS_TO && e.node()==token)) return null;
        if ((!claims.isEmpty() || kind.isPresent() || point.isPresent())
            && (reference || !claims.equals(Set.of(outside)) || kind.filter(DeclarationKind.TYPE_DECLARATION.name()::equals).isEmpty()
                || point.orElse(-1)!=boundary)) return null;
        if (graph.property(token,Properties.DECLARATION_OFFSET).filter(end->end!=name.end().offset()).isPresent()) return null;
        if (!written(graph,group,clazz,token,alias,key,memberIndex)) return null;
        return new Site(outer,outside,clazz,inside,group,token,alias,key,memberIndex,outerIndex,name.end().offset(),boundary);
    }

    private static int unique(final List<? extends Node> nodes, final Node node) {
        final int first=nodes.indexOf(node);
        return first==nodes.lastIndexOf(node)?first:-1;
    }

    private static boolean properties(final Graph graph, final Declaration group, final CppClass clazz,
                                      final Identifier token, final Declarator alias) {
        return graph.property(group,Properties.MEMBER_ELABORATED_TYPEDEF_KEY).equals(group.property(Properties.MEMBER_ELABORATED_TYPEDEF_KEY))
            && graph.property(group,Properties.TYPEDEF).equals(group.property(Properties.TYPEDEF))
            && graph.property(group,Properties.TYPE_NAME).equals(group.property(Properties.TYPE_NAME))
            && graph.property(group,Properties.TYPE_SPELLING).equals(group.property(Properties.TYPE_SPELLING))
            && graph.property(group,Properties.DECL_SPECIFIER_SPELLING).equals(group.property(Properties.DECL_SPECIFIER_SPELLING))
            && graph.property(group,Properties.CONST).equals(group.property(Properties.CONST))
            && graph.property(group,Properties.VOLATILE).equals(group.property(Properties.VOLATILE))
            && graph.property(group,Properties.STORAGE_CLASS).equals(group.property(Properties.STORAGE_CLASS))
            && graph.property(clazz,Properties.CLASS_KEY).equals(clazz.property(Properties.CLASS_KEY))
            && List.of(clazz,token,alias).stream().allMatch(n->graph.property(n,Properties.NAME).equals(n.property(Properties.NAME)));
    }

    private static int order(final Node node) { return node.property(Properties.TOKEN_ORDINAL).orElse(-1); }

    private static boolean modern(final Graph graph, final Node node, final boolean boundary) {
        final int ordinal=order(node);
        return ordinal>=0 && ordinal<Integer.MAX_VALUE
            && graph.property(node,Properties.TOKEN_ORDINAL).equals(node.property(Properties.TOKEN_ORDINAL))
            && (!boundary || node.property(Properties.DECLARATION_ORDER).orElse(-1)==ordinal+1
                && graph.property(node,Properties.DECLARATION_ORDER).equals(node.property(Properties.DECLARATION_ORDER)));
    }

    private static boolean inside(final Fragment outer, final Fragment inner) {
        return outer!=null && inner!=null && outer.source()==inner.source()
            && coherent(outer) && coherent(inner)
            && outer.begin().offset()<=inner.begin().offset() && inner.end().offset()<=outer.end().offset();
    }

    private static boolean coherent(final Fragment range) {
        if (range.source() instanceof StringSource source) {
            return source.positionAt(range.begin().offset()).equals(range.begin())
                && source.positionAt(range.end().offset()).equals(range.end());
        }
        final Position begin=range.begin(),end=range.end();
        return range.source() instanceof MetadataSource && (end.line()>begin.line()
            || end.line()==begin.line() && end.column()-begin.column()==end.offset()-begin.offset());
    }

    private static boolean siblings(final Graph graph, final Node owner, final List<? extends Node> items,
                                    final int index, final Node actual, final int first, final int last) {
        final Fragment enclosing=owner.fragment().orElse(null);
        if (enclosing==null || items.get(index)!=actual) return false;
        int end=enclosing.begin().offset();
        for (int i=0;i<items.size();i++) {
            final Node item=items.get(i);
            final Fragment range=item.fragment().orElse(null);
            if (graph.parent(item).orElse(null)!=owner || !inside(enclosing,range) || range.begin().offset()<end) return false;
            end=range.end().offset();
            if (i==index) continue;
            // Actual sibling token evidence, if present, must agree with
            // physical and structural order, never just a sorted ordinal.
            final var pending=new java.util.ArrayDeque<Node>();pending.push(item);
            while(!pending.isEmpty()) {
                final Node node=pending.pop();
                if (node.property(Properties.TOKEN_ORDINAL).isPresent()
                    && (!modern(graph,node,false) || (i<index?order(node)>=first:order(node)<=last))) return false;
                for (final var role:node.type().children()) pending.addAll(node.children(role.tag()));
            }
        }
        return true;
    }

    private static boolean qualifier(final CppToken.Kind kind) {
        return kind==CppToken.Kind.CONST || kind==CppToken.Kind.VOLATILE;
    }

    private static List<CppToken> body(final List<CppToken> tokens) {
        return tokens.stream().filter(t->t.kind()!=CppToken.Kind.EOF).toList();
    }

    private static List<List<String>> spellings(final List<CppToken> tokens) {
        return tokens.stream().map(t->List.of(t.kind().name(),t.spelling())).toList();
    }

    private static boolean written(final Graph graph, final Declaration group, final CppClass clazz,
                                   final Identifier token, final Declarator alias, final String key, final int index) {
        final Fragment whole=group.fragment().orElseThrow(),name=token.fragment().orElseThrow(),aliasName=alias.fragment().orElseThrow();
        final var stored=CppLexer.lex(new StringSource(group.declSpecifierSpelling()));
        final var base=CppLexer.lex(new StringSource(group.typeSpelling()));
        if (!stored.diagnostics().isEmpty() || !base.diagnostics().isEmpty()) return false;
        final var spec=body(stored.tokens());final var type=body(base.tokens());
        if (spec.stream().filter(t->t.kind()==CppToken.Kind.TYPEDEF).count()!=1
            || !spellings(spec.stream().filter(t->t.kind()!=CppToken.Kind.TYPEDEF).toList()).equals(spellings(type))) return false;
        int k=0;
        while (k<spec.size() && (spec.get(k).kind()==CppToken.Kind.TYPEDEF || qualifier(spec.get(k).kind()))) k++;
        if (k+1>=spec.size() || !spec.get(k).kind().name().equalsIgnoreCase(key)
            || spec.get(k+1).kind()!=CppToken.Kind.IDENTIFIER || !spec.get(k+1).nameSpelling().equals(token.name())) return false;
        for (int i=k+2;i<spec.size();i++) if (spec.get(i).kind()!=CppToken.Kind.TYPEDEF && !qualifier(spec.get(i).kind())) return false;
        if (spec.stream().filter(t->t.kind()==CppToken.Kind.CONST).count()!=(group.isConst()?1:0)
            || spec.stream().filter(t->t.kind()==CppToken.Kind.VOLATILE).count()!=(group.isVolatile()?1:0)
            || !relative(whole,name,spec.get(k+1))
            || order(alias)-order(token)!=spec.size()-(k+1)) return false;
        if (whole.source() instanceof MetadataSource) {
            // First member's position is independently derivable even without
            // source bytes. Later member order is checked in the actual lists.
            return index!=0 || order(token)==order(clazz)+2+k+1;
        }
        if (!(whole.source() instanceof StringSource source)
            || whole.begin().offset()<0 || whole.end().offset()>source.text().length()) return false;
        final var actual=CppLexer.lex(new StringSource(source.text(whole)));
        if (!actual.diagnostics().isEmpty()) return false;
        final var raw=body(actual.tokens());
        if (raw.size()!=spec.size()+2 || !spellings(raw.subList(0,spec.size())).equals(spellings(spec))
            || raw.getLast().kind()!=CppToken.Kind.SEMICOLON
            || raw.get(spec.size()).kind()!=CppToken.Kind.IDENTIFIER || !raw.get(spec.size()).nameSpelling().equals(alias.name())
            || !relative(whole,name,raw.get(k+1)) || !relative(whole,aliasName,raw.get(spec.size()))
            || raw.getLast().fragment().end().offset()!=whole.end().offset()-whole.begin().offset()) return false;
        // With original bytes, independently count from the actual class-id
        // through the real member token, not from the imported token ordinal.
        final Fragment range=clazz.fragment().orElseThrow();
        if (range.begin().offset()<0 || range.end().offset()>source.text().length()) return false;
        final var container=CppLexer.lex(new StringSource(source.text(range)));
        if (!container.diagnostics().isEmpty()) return false;
        final var all=body(container.tokens());
        if (all.size()<3 || !all.getFirst().kind().name().equals(clazz.key().name())
            || all.get(1).kind()!=CppToken.Kind.IDENTIFIER || !all.get(1).nameSpelling().equals(clazz.name())
            || all.get(2).kind()!=CppToken.Kind.LEFT_BRACE
            || graph.property(clazz,Properties.DECLARATION_OFFSET).orElse(-1)!=range.begin().offset()+all.get(1).fragment().end().offset()) return false;
        int at=-1;
        for (int i=3;i<all.size();i++) if (all.get(i).kind()==CppToken.Kind.IDENTIFIER
            && all.get(i).nameSpelling().equals(token.name()) && relative(range,name,all.get(i))) { at=i;break; }
        return at>0 && order(token)-order(clazz)==at-1;
    }

    private static boolean relative(final Fragment whole, final Fragment actual, final CppToken token) {
        return position(whole.begin(),actual.begin(),token.fragment().begin())
            && position(whole.begin(),actual.end(),token.fragment().end());
    }

    private static boolean position(final Position start, final Position actual, final Position relative) {
        final int column=relative.line()==1?start.column()+relative.column()-1:relative.column();
        return actual.offset()-start.offset()==relative.offset()
            && actual.line()==start.line()+relative.line()-1 && actual.column()==column;
    }
}
