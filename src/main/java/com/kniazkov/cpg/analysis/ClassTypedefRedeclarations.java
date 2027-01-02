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
import com.kniazkov.cpg.parser.cpp.CppToken.Kind;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Constructor;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Scope;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.AccessLabel;
import com.kniazkov.cpg.tree.cpp.CppClass;
import com.kniazkov.cpg.tree.cpp.ParenthesizedDeclarator;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** A repeated ordinary typedef in class scope is invalid even if the computed types are equal. */
final class ClassTypedefRedeclarations {

    private ClassTypedefRedeclarations() { }

    private record Site(Declarator alias, Fragment name) { }

    static void diagnose(final Graph graph, final Writer writer, final CppClass clazz,
                         final Set<Node> damaged, final Map<StringSource,List<CppToken>> tokens) {
        // Most class bodies do not contain a repeated alias. Avoid any
        // prefix traversal or physical lexing for those bodies.
        final var names=new HashSet<String>();
        boolean potential=false;
        for (final Node member : clazz.members()) {
            if (member instanceof Declaration group && group.isTypedef()) {
                for (final Declarator alias : group.declarators()) {
                    if (!names.add(alias.name())) potential=true;
                }
            }
        }
        if (!potential || damaged.contains(clazz) || !clazz.isDefinition() || !modern(graph,clazz)) return;
        final Node parent=graph.parent(clazz).orElse(null);
        if (!(parent instanceof TranslationUnit unit && unit.declarationSequenceKnown() && unit.declarations().contains(clazz)
            || parent instanceof Block block && block.statements().contains(clazz))) return;
        final Scope scope=graph.scope(clazz).orElse(null);
        final Scope outer=graph.scope(parent).orElse(null);
        if (scope==null || outer==null || ClassNameIndex.scopeSyntax(graph,scope)!=clazz
            || !ClassNameIndex.exactLocalPath(graph,clazz,scope)
            || !claimCompatible(graph,clazz,outer,DeclarationKind.TYPE_DEFINITION)) return;

        // The real sibling order, not the order in a graph edge set,
        // establishes the exclusive declaration boundaries. A damaged or
        // contradictory inventory is not a proof of redefinition.
        int boundary=clazz.property(Properties.DECLARATION_ORDER).orElseThrow();
        final List<Site> sites=new ArrayList<>();
        final Set<Node> actualDeclarations=java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (final Node member:clazz.members()) {
            if (graph.parent(member).orElse(null)!=clazz) return;
            if (member instanceof AccessLabel) continue;
            if (member instanceof Declaration group) {
                if (graph.scope(group).orElse(null)!=scope
                    || !graph.property(group,Properties.TYPEDEF).equals(group.property(Properties.TYPEDEF))
                    || group.initDeclarators().size()!=group.declarators().size()) return;
                for (final Declarator alias:group.declarators()) {
                    if (graph.parent(alias).orElse(null)!=group || graph.scope(alias).orElse(null)!=scope
                        || !ordered(graph,alias,boundary)
                        || !claimCompatible(graph,alias,scope,group.isTypedef()?DeclarationKind.TYPE_ALIAS:null)) return;
                    boundary=alias.property(Properties.DECLARATION_ORDER).orElseThrow();
                    actualDeclarations.add(alias);
                    if (group.isTypedef()) sites.add(new Site(alias,group.memberElaboratedTypedefKey().isPresent()
                        ? null : writtenName(graph,clazz,group,alias,tokens)));
                }
            } else if (member instanceof Function || member instanceof Constructor) {
                if (!ordered(graph,member,boundary)
                    || !ClassNameIndex.exactLocalPath(graph,member,scope)
                    || !claimCompatible(graph,member,scope,null)) return;
                boundary=member.property(Properties.DECLARATION_ORDER).orElseThrow();
                actualDeclarations.add(member);
            } else return;
        }

        if(graph.edges(scope).stream().anyMatch(edge->edge.relation()==Relation.DECLARES
            && !actualDeclarations.contains(edge.node()))) return;
        final Map<String,Site> earlier=new HashMap<>();
        final Set<String> unknown=new HashSet<>();
        for (final Site site : sites) {
            final String name=site.alias().name();
            if (site.name()==null) {
                // Do not diagnose a macro-generated or otherwise unproved
                // name, or use it to establish a later repeated occurrence.
                unknown.add(name);
                continue;
            }
            final Site prior=earlier.putIfAbsent(name,site);
            if (prior!=null && !unknown.contains(name)
                && DeclarationVisibility.at(graph,prior.alias(),site.alias(),false)==DeclarationVisibility.VISIBLE) {
                DiagnosticCollector.publish(graph,writer,site.alias(),new Diagnostic(site.name(),
                    Diagnostic.Phase.SEMANTIC,Diagnostic.Severity.ERROR,DiagnosticCodes.CLASS_TYPEDEF_REDECLARATION,List.of(name)));
            }
        }
    }

    private static boolean modern(final Graph graph, final Node node) {
        return graph.treeNodes().contains(node) && node.property(Properties.NAME).isPresent()
            && graph.property(node,Properties.NAME).equals(node.property(Properties.NAME))
            && node.property(Properties.TOKEN_ORDINAL).isPresent() && node.property(Properties.DECLARATION_ORDER).isPresent()
            && graph.property(node,Properties.TOKEN_ORDINAL).equals(node.property(Properties.TOKEN_ORDINAL))
            && graph.property(node,Properties.DECLARATION_ORDER).equals(node.property(Properties.DECLARATION_ORDER))
            && node.property(Properties.DECLARATION_ORDER).orElseThrow()>node.property(Properties.TOKEN_ORDINAL).orElseThrow();
    }

    private static boolean ordered(final Graph graph, final Node node, final int before) {
        return modern(graph,node) && node.property(Properties.TOKEN_ORDINAL).orElseThrow()>=before;
    }

    /** The ordinary declaration pass creates the role; a pre-existing claim cannot contradict it. */
    private static boolean claimCompatible(final Graph graph, final Node node, final Scope scope,
                                           final DeclarationKind kind) {
        final var owners=graph.incoming(node,Relation.DECLARES);
        return (owners.isEmpty() || owners.equals(Set.of(scope)))
            && (kind==null || graph.declarationKind(node).isEmpty() || graph.declarationKind(node).orElseThrow()==kind);
    }

    static Fragment writtenName(final Graph graph, final Node ownerSyntax, final Declaration group,
                                        final Declarator alias, final Map<StringSource,List<CppToken>> cache) {
        if (alias.initializer().isPresent()
            || List.of(ownerSyntax,group,alias).stream().anyMatch(node->graph.edges(node).stream()
                .anyMatch(e->e.relation()==Relation.HAS_MACRO_EXPANSION))) return null;
        final Fragment range=alias.fragment().orElse(null);
        final Fragment enclosing=group.fragment().orElse(null);
        final Fragment body=ownerSyntax.fragment().orElse(null);
        if (range==null || enclosing==null || body==null || !(range.source() instanceof StringSource source)
            || enclosing.source()!=source || body.source()!=source
            || range.begin().offset()<enclosing.begin().offset() || range.end().offset()>enclosing.end().offset()
            || enclosing.begin().offset()<body.begin().offset() || enclosing.end().offset()>body.end().offset()) return null;
        final var physical=cache.computeIfAbsent(source,input->CppLexer.lex(input).tokens());
        // The grouped form still owns exactly one name. Match each real
        // grouping node against its own written pair, then descend in order.
        final List<Fragment> groups=new ArrayList<>();
        Node owner=alias;
        Fragment outer=range;
        for (ParenthesizedDeclarator item=alias.group().orElse(null);item!=null;item=item.group().orElse(null)) {
            final Fragment piece=item.fragment().orElse(null);
            if (piece==null || piece.source()!=source || graph.parent(item).orElse(null)!=owner
                || !graph.treeNodes().contains(item)
                || graph.edges(item).stream().anyMatch(e->e.relation()==Relation.HAS_MACRO_EXPANSION)
                || piece.begin().offset()<outer.begin().offset() || piece.end().offset()>outer.end().offset()
                || owner!=alias && piece.begin().offset()<=outer.begin().offset()) return null;
            final int open=firstToken(physical,piece.begin().offset());
            final int close=firstToken(physical,piece.end().offset())-1;
            if (open>=physical.size() || close<=open || physical.get(open).kind()!=Kind.LEFT_PAREN
                || physical.get(open).fragment().begin().offset()!=piece.begin().offset()
                || physical.get(close).kind()!=Kind.RIGHT_PAREN
                || physical.get(close).fragment().end().offset()!=piece.end().offset()) return null;
            groups.add(piece);outer=piece;owner=item;
        }
        int opened=0;
        int index=firstToken(physical,range.begin().offset());
        if(index==physical.size() || physical.get(index).fragment().begin().offset()!=range.begin().offset()) return null;
        while(index<physical.size()) {
            final CppToken token=physical.get(index++);
            if(token.fragment().end().offset()>range.end().offset()) return null;
            if(token.kind()==Kind.LEFT_PAREN) {
                if(opened>=groups.size() || groups.get(opened).begin().offset()!=token.fragment().begin().offset()) return null;
                opened++;
                continue;
            }
            if(token.kind()==Kind.IDENTIFIER) {
                // A declarator has only its actual group openings, pointer/
                // reference operators and qualifiers before the single name.
                if(opened!=groups.size() || token.fragment().end().offset()>=outer.end().offset() && !groups.isEmpty()) return null;
                return token.nameSpelling().equals(alias.name()) ? token.fragment() : null;
            }
            if(token.kind()!=Kind.STAR && token.kind()!=Kind.AMPERSAND && token.kind()!=Kind.CONST
                && token.kind()!=Kind.VOLATILE) return null;
        }
        return null;
    }

    private static int firstToken(final List<CppToken> tokens,final int offset) {
        int low=0,high=tokens.size();
        while(low<high) {
            final int middle=(low+high)>>>1;
            if(tokens.get(middle).fragment().begin().offset()<offset) low=middle+1;
            else high=middle;
        }
        return low;
    }
}
