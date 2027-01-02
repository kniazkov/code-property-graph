/*
 * Copyright 2027 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Identifier;
import com.kniazkov.cpg.tree.MetadataSource;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Scope;
import com.kniazkov.cpg.tree.SyntaxError;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.util.List;
import java.util.Optional;

/** A direct same-name inline typedef proves identity without merging its two declarations. */
final class SameNameInlineAlias {
    private SameNameInlineAlias() { }

    /** No local, multi-declarator, derived, qualified or initialized alias is admitted. */
    static boolean syntax(final Graph graph, final Declaration group, final CppClass clazz, final Node owner) {
        if (!(owner instanceof TranslationUnit || owner instanceof CppClass enclosing
                && graph.parent(enclosing).orElse(null) instanceof TranslationUnit unit
                && unit.declarationSequenceKnown() && unit.declarations().contains(enclosing)
                && !enclosing.name().equals(clazz.name()))
            || !group.isTypedef() || group.isConst() || group.isVolatile() || group.storageClass().isPresent()
            || group.declarators().size()!=1 || group.initDeclarators().size()!=1
            || group.typeIdentifier().isPresent() || group.namedType().isPresent()
            || !graph.property(group,Properties.TYPEDEF).equals(group.property(Properties.TYPEDEF))
            || !graph.property(group,Properties.CONST).equals(group.property(Properties.CONST))
            || !graph.property(group,Properties.VOLATILE).equals(group.property(Properties.VOLATILE))
            || !graph.property(group,Properties.STORAGE_CLASS).equals(group.property(Properties.STORAGE_CLASS))
            || !graph.property(group,Properties.TYPE_SPELLING).equals(group.property(Properties.TYPE_SPELLING))
            || !graph.property(group,Properties.DECL_SPECIFIER_SPELLING).equals(group.property(Properties.DECL_SPECIFIER_SPELLING))
            || !graph.property(clazz,Properties.NAME).equals(clazz.property(Properties.NAME))
            || !graph.property(clazz,Properties.CLASS_KEY).equals(clazz.property(Properties.CLASS_KEY))) return false;
        final var alias=group.declarators().getFirst();
        if (!alias.name().equals(clazz.name()) || alias.group().isPresent() || !alias.modifiers().isEmpty()
            || alias.initializer().isPresent()) return false;
        final var items=InlineClassWitness.explicitItems(owner);
        final int index=items.indexOf(group);
        if (index<0) return false;
        // A previously written non-class occurrence is not the class/typedef
        // identity exception. Collision diagnosis belongs to its own pass.
        for (final Node item:items.subList(0,index)) {
            if (item instanceof SyntaxError || item instanceof Declaration earlier
                && earlier.declarators().stream().anyMatch(d->d.name().equals(clazz.name()))
                || item instanceof Function function && function.name().equals(clazz.name())) return false;
        }
        return true;
    }

    /** The alias itself must be an actual, declared direct identifier, also on JSON replay. */
    static boolean declared(final Graph graph, final InlineClassWitness.Site site) {
        final var alias=site.group().declarators().getFirst();
        if (!InlineClassWitness.declared(graph,site,alias)) return false;
        final Fragment name=alias.fragment().orElse(null);
        if (name==null || name.end().offset()-name.begin().offset()!=alias.name().length()
            || graph.property(alias,Properties.DECLARATION_OFFSET).orElse(-1)!=name.end().offset()) return false;
        final var items=InlineClassWitness.explicitItems(site.owner());
        final int index=items.indexOf(site.group());
        // Do not accept an extra, foreign or unprovably ordered name omitted
        // from the actual earlier syntax. A later actual occurrence is separate.
        for (final var edge:graph.edges(site.scope())) {
            final Node candidate=edge.node();
            if (edge.relation()!=Relation.DECLARES || candidate==alias || candidate==site.clazz()
                || candidate instanceof CppClass || candidate instanceof Identifier
                || candidate.property(Properties.NAME).filter(alias.name()::equals).isEmpty()) continue;
            final Node item=ClassNameIndex.directChild(graph,candidate,site.owner());
            if (items.indexOf(item)<=index
                || DeclarationVisibility.at(graph,candidate,site.clazz(),false)!=DeclarationVisibility.LATER) return false;
        }
        return true;
    }

    /**
     * Select the written typedef occurrence only after independent class-prefix
     * proof. This is ordinary direct object/field lookup, not elaborated lookup.
     */
    static Optional<Declarator> target(final Graph graph, final Scope scope, final List<Node> candidates,
                                       final Identifier use, final ClassOccurrenceReplay replay) {
        final var aliases=candidates.stream().filter(node->TypeNameLookup.isAlias(graph,node))
            .map(Declarator.class::cast).toList();
        if (aliases.size()!=1) return Optional.empty();
        final Declarator alias=aliases.getFirst();
        if (!(graph.parent(alias).orElse(null) instanceof Declaration group)
            || !(graph.parent(use).orElse(null) instanceof Declaration object)
            || object.typeIdentifier().orElse(null)!=use || object.isTypedef()
            || object.elaboratedClassKey().isPresent() || object.memberElaboratedTypedefKey().isPresent()
            || !graph.property(object,Properties.TYPEDEF).equals(object.property(Properties.TYPEDEF))) return Optional.empty();
        final var clazz=group.namedClassSpecifier().orElse(null);
        if (clazz==null || !clazz.name().equals(alias.name())) return Optional.empty();
        final var site=InlineClassWitness.committed(graph,clazz);
        if (site==null || site.scope()!=scope || !syntax(graph,group,clazz,site.owner())
            || !declared(graph,site) || graph.parent(object).orElse(null)!=site.owner()
            || graph.scope(object).orElse(null)!=scope || !ClassNameIndex.exactLocalPath(graph,use,scope)
            || !graph.property(use,Properties.NAME).equals(use.property(Properties.NAME))
            || use.property(Properties.TOKEN_ORDINAL).isEmpty()
            || !graph.property(use,Properties.TOKEN_ORDINAL).equals(use.property(Properties.TOKEN_ORDINAL))
            || DeclarationVisibility.at(graph,alias,use,false)!=DeclarationVisibility.VISIBLE) return Optional.empty();
        final var items=InlineClassWitness.explicitItems(site.owner());
        final int before=items.indexOf(group),after=items.indexOf(object);
        final Fragment earlier=alias.fragment().orElse(null),later=use.fragment().orElse(null);
        final Fragment enclosing=object.fragment().orElse(null);
        if (before<0 || after<=before || earlier==null || later==null || enclosing==null
            || earlier.source()!=later.source() || enclosing.source()!=later.source()
            || later.begin().offset()<earlier.end().offset() || later.begin().offset()<enclosing.begin().offset()
            || later.end().offset()>=enclosing.end().offset()
            || later.end().offset()-later.begin().offset()!=use.name().length()
            || !(later.source() instanceof MetadataSource) && !later.source().text(later).equals(use.name())
            || !ElaboratedLookup.actualObjectUse(graph,object,use,scope)
            || graph.edges(use).stream().anyMatch(e->e.relation()==Relation.HAS_MACRO_EXPANSION)
            || graph.edges(object).stream().anyMatch(e->e.relation()==Relation.HAS_MACRO_EXPANSION)) return Optional.empty();
        final var classes=candidates.stream().filter(node->node!=alias).toList();
        if (!classes.contains(clazz) || classes.stream().anyMatch(node->!(node instanceof CppClass) && !replay.accepted(node))) return Optional.empty();
        final Node latest=ClassNameIndex.target(graph,scope,classes,use,replay).orElse(null);
        final Node anchor=ClassNameIndex.anchor(graph,clazz);
        if (latest==null || anchor==null || ClassNameIndex.anchor(graph,latest)!=anchor) return Optional.empty();
        return Optional.of(alias);
    }
}
