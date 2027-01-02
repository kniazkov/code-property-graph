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
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Scope;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.SyntaxError;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;


/** Diagnoses only proved unequal canonical class/typedef types, without changing name lookup. */
final class ClassTypedefConflicts {
    private ClassTypedefConflicts() { }

    private record Occurrence(Node node, Fragment name, ComputedType type) {
        boolean proved() { return name!=null && type!=null; }
    }

    private static Occurrence unknown(final Node node) { return new Occurrence(node,null,null); }

    static void diagnose(final Graph graph, final Writer writer, final TypePool types,
                         final TranslationUnit unit, final java.util.function.Function<Declarator,ComputedType> aliases) {
        if (!unit.declarationSequenceKnown()) return;
        final var classNames=new java.util.HashSet<String>();
        final var aliasNames=new java.util.HashSet<String>();
        for (final Node item:unit.declarations()) {
            if (item instanceof CppClass clazz) classNames.add(clazz.name());
            if (item instanceof Declaration group) {
                group.namedClassSpecifier().ifPresent(clazz->classNames.add(clazz.name()));
                if (group.isTypedef()) group.declarators().forEach(alias->aliasNames.add(alias.name()));
            }
        }
        classNames.retainAll(aliasNames);
        if (classNames.isEmpty()) return;
        final Node scopeNode=ClassNameIndex.single(graph,unit,Relation.HAS_SCOPE);
        if (!(scopeNode instanceof Scope scope) || ClassNameIndex.scopeSyntax(graph,scope)!=unit
            || !ClassNameIndex.exactLocalPath(graph,unit,scope)) return;
        final Map<StringSource,List<CppToken>> tokens=new IdentityHashMap<>();
        final Map<String,List<Occurrence>> buckets=new HashMap<>();
        for (final String name:classNames) buckets.put(name,new ArrayList<>());
        // Only actual direct written declarations from this unit's own list.
        // A recovered or competing occurrence makes its prefix unproved.
        boolean damaged=false;
        for (final Node item:unit.declarations()) {
            if (item instanceof SyntaxError || graph.parent(item).orElse(null)!=unit) damaged=true;
            if (item instanceof CppClass clazz && classNames.contains(clazz.name())) {
                buckets.get(clazz.name()).add(damaged?unknown(clazz):classOccurrence(graph,types,unit,scope,clazz,item,tokens));
            } else if (item instanceof Declaration group) {
                final boolean prefixDamaged=damaged;
                group.namedClassSpecifier().filter(clazz->classNames.contains(clazz.name())).ifPresent(clazz->
                    buckets.get(clazz.name()).add(prefixDamaged?unknown(clazz):classOccurrence(graph,types,unit,scope,clazz,item,tokens)));
                for (final Declarator alias:group.declarators()) {
                    if (classNames.contains(alias.name())) buckets.get(alias.name()).add(!damaged && group.isTypedef()
                        ? aliasOccurrence(graph,unit,scope,group,alias,aliases.apply(alias),tokens) : unknown(alias));
                }
            } else if (item instanceof Function function && classNames.contains(function.name())) {
                buckets.get(function.name()).add(unknown(function));
            }
        }
        for (final var entry:buckets.entrySet()) {
            final String name=entry.getKey();
            final List<Occurrence> sites=entry.getValue();
            if (sites.isEmpty()) continue;
            // A detached, omitted or foreign same-name claim cannot supply
            // an actual declaration or permit diagnosis of this bucket.
            if (graph.edges(scope).stream().anyMatch(edge->edge.relation()==Relation.DECLARES
                && edge.node().property(Properties.NAME).filter(name::equals).isPresent()
                && sites.stream().noneMatch(site->site.node()==edge.node()))) continue;
            if (!sites.getFirst().proved()) continue;
            for (int i=1;i<sites.size();i++) {
                final Occurrence later=sites.get(i);
                final List<Occurrence> earlier=sites.subList(0,i);
                // A later unknown does not invalidate an already proved earlier prefix.
                if (!later.proved() || !orderedAt(graph,earlier,later)) break;
                // Preserve the existing same-kind typedef diagnostic, including
                // F1 followed by a different ordinary alias, without duplicating it.
                if (later.node() instanceof Declarator && earlier.stream().anyMatch(site->
                    site.node() instanceof Declarator && site.type()!=later.type())) continue;
                if (earlier.stream().anyMatch(site->site.type()!=later.type()
                    && (site.node() instanceof CppClass)!=(later.node() instanceof CppClass))) {
                    DiagnosticCollector.publish(graph,writer,later.node(),new Diagnostic(later.name(),
                        Diagnostic.Phase.SEMANTIC,Diagnostic.Severity.ERROR,
                        DiagnosticCodes.CONFLICTING_CLASS_TYPEDEF,List.of(name)));
                }
            }
        }
    }

    private static boolean orderedAt(final Graph graph, final List<Occurrence> previous, final Occurrence site) {
        for (final Occurrence earlier:previous) {
            if (earlier.name().source()!=site.name().source()
                || earlier.name().end().offset()>site.name().begin().offset()
                || DeclarationVisibility.at(graph,earlier.node(),site.node(),false)!=DeclarationVisibility.VISIBLE
                || DeclarationVisibility.at(graph,site.node(),earlier.node(),false)!=DeclarationVisibility.LATER) return false;
        }
        return true;
    }

    private static Occurrence classOccurrence(final Graph graph, final TypePool types, final TranslationUnit unit,
                                              final Scope scope, final CppClass clazz, final Node item,
                                              final Map<StringSource,List<CppToken>> tokens) {
        if (!modern(graph,clazz,scope) || ClassNameIndex.owner(graph,clazz)!=scope
            || !ClassNameIndex.valid(graph,clazz) || !ClassNameIndex.exactLocalPath(graph,clazz,scope)
            || InlineClassWitness.item(graph,clazz)!=item
            || !graph.property(clazz,Properties.CLASS_KEY).equals(clazz.property(Properties.CLASS_KEY))) return unknown(clazz);
        final Fragment name=DeclarationPass.classNameFragment(clazz,tokens);
        if (!physical(graph,unit,item,clazz,name,clazz.name())
            || graph.property(clazz,Properties.DECLARATION_OFFSET).orElse(-1)!=name.end().offset()) return unknown(clazz);
        final Node anchor=ClassNameIndex.anchor(graph,clazz);
        if (!(anchor instanceof CppClass actual) || !ClassNameIndex.valid(graph,actual)
            || ClassNameIndex.owner(graph,actual)!=scope) return unknown(clazz);
        return new Occurrence(clazz,name,types.clazz(anchor,TypePool.model(graph,anchor)));
    }

    private static Occurrence aliasOccurrence(final Graph graph, final TranslationUnit unit, final Scope scope,
                                              final Declaration group, final Declarator alias,
                                              final ComputedType type,
                                              final Map<StringSource,List<CppToken>> tokens) {
        if (type==null || group.memberElaboratedTypedefKey().isPresent()
            || graph.parent(alias).orElse(null)!=group || graph.scope(group).orElse(null)!=scope
            || group.initDeclarators().size()!=group.declarators().size() || alias.initializer().isPresent()
            || !graph.property(group,Properties.TYPEDEF).equals(group.property(Properties.TYPEDEF))
            || !modern(graph,alias,scope) || graph.declarationKind(alias).orElse(null)!=DeclarationKind.TYPE_ALIAS
            || !ClassNameIndex.exactLocalPath(graph,alias,scope)) return unknown(alias);
        if (List.of(Properties.TYPE_SPELLING,Properties.DECL_SPECIFIER_SPELLING).stream()
            .anyMatch(key->!graph.property(group,key).equals(group.property(key)))) return unknown(alias);
        final Fragment name=ClassTypedefRedeclarations.writtenName(graph,unit,group,alias,tokens);
        if (!physical(graph,unit,group,alias,name,alias.name()) || !actualSpecifiers(group)) return unknown(alias);
        return new Occurrence(alias,name,type);
    }

    private static boolean modern(final Graph graph, final Node node, final Scope scope) {
        final int ordinal=node.property(Properties.TOKEN_ORDINAL).orElse(-1);
        return ordinal>=0 && node.property(Properties.DECLARATION_ORDER).orElse(-1)>ordinal
            && graph.property(node,Properties.TOKEN_ORDINAL).equals(node.property(Properties.TOKEN_ORDINAL))
            && graph.property(node,Properties.DECLARATION_ORDER).equals(node.property(Properties.DECLARATION_ORDER))
            && graph.property(node,Properties.NAME).equals(node.property(Properties.NAME))
            && graph.incoming(node,Relation.DECLARES).equals(Set.of(scope));
    }

    private static boolean physical(final Graph graph, final TranslationUnit unit, final Node item,
                                    final Node node, final Fragment name, final String spelling) {
        if (name==null || !(name.source() instanceof StringSource source)) return false;
        final Fragment whole=unit.fragment().orElse(null),piece=item.fragment().orElse(null),range=node.fragment().orElse(null);
        if (whole==null || piece==null || range==null || whole.source()!=source || piece.source()!=source || range.source()!=source
            || whole.begin().offset()<0 || whole.end().offset()>source.text().length()
            || name.begin().offset()<range.begin().offset() || name.end().offset()>range.end().offset()
            || range.begin().offset()<piece.begin().offset() || range.end().offset()>piece.end().offset()
            || piece.begin().offset()<whole.begin().offset() || piece.end().offset()>whole.end().offset()
            || List.of(item,node).stream().anyMatch(n->graph.edges(n).stream()
                .anyMatch(edge->edge.relation()==Relation.HAS_MACRO_EXPANSION || edge.relation()==Relation.FROM_INCLUDE))) return false;
        return source.text(name).equals(spelling);
    }

    private static boolean actualSpecifiers(final Declaration group) {
        final Fragment range=group.fragment().orElse(null),first=group.declarators().getFirst().fragment().orElse(null);
        if (range==null || first==null || first.source()!=range.source()
            || first.begin().offset()<=range.begin().offset()) return false;
        final var raw=CppLexer.lex(new StringSource(range.source().text(new Fragment(range.source(),range.begin(),first.begin()))));
        final var stored=CppLexer.lex(new StringSource(group.declSpecifierSpelling()));
        final var type=CppLexer.lex(new StringSource(group.typeSpelling()));
        if (!raw.diagnostics().isEmpty() || !stored.diagnostics().isEmpty() || !type.diagnostics().isEmpty()
            || !written(raw.tokens()).equals(written(stored.tokens()))) return false;
        final List<CppToken> base=new ArrayList<>(raw.tokens());
        // A typedef cannot legally have another storage specifier. Reject any
        // contradictory qualifier or spelling rather than inferring a type.
        if (base.stream().filter(t->t.kind()==CppToken.Kind.TYPEDEF).count()!=1 || group.storageClass().isPresent()) return false;
        base.removeIf(t->t.kind()==CppToken.Kind.TYPEDEF);
        if (!written(base).equals(written(type.tokens()))) return false;
        if (group.inlineClassSpecifier().isPresent()) return true; // Inline/anonymous proof belongs to its own evaluator.
        if (base.stream().filter(t->t.kind()==CppToken.Kind.CONST).count()!=(group.isConst()?1:0)
            || base.stream().filter(t->t.kind()==CppToken.Kind.VOLATILE).count()!=(group.isVolatile()?1:0)) return false;
        final var id=group.typeIdentifier().orElse(null);
        if (id==null) return true; // Builtin base has already been canonicalized by the declaration type evaluator.
        final var ids=base.stream().filter(t->t.kind()==CppToken.Kind.IDENTIFIER).toList();
        final var fragment=id.fragment().orElse(null);
        return ids.size()==1 && fragment!=null && fragment.source()==range.source()
            && ids.getFirst().nameSpelling().equals(id.name()) && group.namedType().filter(id.name()::equals).isPresent()
            && range.begin().offset()+ids.getFirst().fragment().begin().offset()==fragment.begin().offset()
            && range.begin().offset()+ids.getFirst().fragment().end().offset()==fragment.end().offset();
    }

    private static List<List<String>> written(final List<CppToken> tokens) {
        return tokens.stream().map(t->List.of(t.kind().name(),t.spelling())).toList();
    }
}
