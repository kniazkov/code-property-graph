/*
 * Copyright 2027 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.DeclarationKind;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.AlternativeNode;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.FunctionSuffix;
import com.kniazkov.cpg.tree.Identifier;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Scope;
import com.kniazkov.cpg.tree.StorageClass;
import com.kniazkov.cpg.tree.SyntaxError;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.ArrayList;
import java.util.Map;
import java.util.List;
import java.util.Optional;

/** Independently verifies the actual class and non-type inventory of a mixed lexical bucket. */
final class MixedClassHiding {

    record Bucket(List<Node> classes, List<Node> nonTypes) { }

    private MixedClassHiding() { }

    private record Site(Node occurrence, int index) { }

    /** Only names with both possible categories in actual direct syntax get indexed.
     * This is a fail-closed trigger, not a declaration or visibility proof. */
    static final class Potential {
        private record Sites(List<Site> classes, List<Site> values) { }
        private final Map<Node,Map<String,Sites>> mixed = new IdentityHashMap<>();
        private final Graph graph;
        Potential(final Graph graph) {
            this.graph=graph;
            // Build solely from actual syntax, not DECLARES or recorded call
            // results. Keep detached owners reached by the old scope path too.
            final var owners=java.util.Collections.newSetFromMap(new IdentityHashMap<Node,Boolean>());
            for (final Node node : graph.treeNodes()) {
                if (node instanceof TranslationUnit || node instanceof Block) owners.add(node);
            }
            for (final Node node : graph.nodes()) {
                if (node instanceof Scope scope) {
                    final Node owner=ClassNameIndex.scopeSyntax(graph,scope);
                    if (owner instanceof TranslationUnit || owner instanceof Block) owners.add(owner);
                }
            }
            for (final Node owner : owners) {
                final var items=owner instanceof TranslationUnit unit ? unit.declarations() : ClassNameIndex.sequence(owner);
                if (items==null) continue;
                final Map<String,List<Site>> classes=new HashMap<>();
                final Map<String,List<Site>> values=new HashMap<>();
                for (int i=0;i<items.size();i++) {
                    final Node item=items.get(i);
                    if (item instanceof CppClass clazz) add(classes,clazz.name(),clazz,i);
                    if (item instanceof Declaration group) {
                        final CppClass inline=group.namedClassSpecifier().orElse(null);
                        if(inline!=null && InlineClassWitness.committed(graph,inline)!=null) add(classes,inline.name(),inline,i);
                    }
                    if (item instanceof Declaration group && !group.isTypedef()) {
                        for (final Declarator decl : group.declarators()) add(values,decl.name(),decl,i);
                        if (group.elaboratedClassKey().filter(key -> !"enum".equals(key)).isPresent()) {
                            final Identifier token=group.typeIdentifier().orElse(null);
                            if (token!=null) add(classes,token.name(),token,i);
                        }
                    }
                    if (item instanceof Function function) {
                        add(values,function.name(),function,i);
                        if (owner instanceof TranslationUnit) {
                            for (final var mark : ElaboratedHeaderWitness.marked(function)) {
                                add(classes,mark.token().name(),mark.token(),i);
                            }
                        }
                    }
                }
                classes.forEach((name,entries) -> {
                    if (values.containsKey(name)) mixed.computeIfAbsent(owner,unused -> new HashMap<>())
                        .put(name,new Sites(entries,values.get(name)));
                });
            }
        }

        private static void add(final Map<String,List<Site>> names, final String name, final Node occurrence,
                                final int index) {
            names.computeIfAbsent(name,unused -> new ArrayList<>()).add(new Site(occurrence,index));
        }

        boolean at(final Scope scope,final String name,final Node use,final UnresolvedNameShadows shadows) {
            return atOwner(ClassNameIndex.scopeSyntax(graph,scope),name,use,shadows);
        }

        boolean contains(final Node owner,final String name) {
            return mixed.getOrDefault(owner,Map.of()).containsKey(name);
        }

        boolean atOwner(final Node owner,final String name,final Node use,final UnresolvedNameShadows shadows) {
            final Sites sites=mixed.getOrDefault(owner,Map.of()).get(name);
            if (sites==null) return false;
            final var sequence=ClassNameIndex.sequence(owner);
            // Old unordered syntax can trigger a stop, never prove a prefix.
            if (sequence==null) return true;
            final int position=sequence.indexOf(ClassNameIndex.directChild(graph,use,owner));
            if (position<0) return true;
            if (sites.values().stream().allMatch(site -> later(site,position,use))) return false;
            for (final Site site : sites.classes()) {
                if (later(site,position,use)) continue;
                if (!(site.occurrence() instanceof Identifier token) || shadows.occurrences().accepted(token)) return true;
                // A written elaborated use of an already visible class is
                // not a possible introduction into this ordinary scope.
                final var proof=ElaboratedLookup.prove(graph,token,shadows,shadows.occurrences());
                if (proof.state()==ElaboratedLookup.State.ABSENT || proof.state()==ElaboratedLookup.State.UNKNOWN)
                    return true;
            }
            return false;
        }

        private boolean later(final Site candidate,final int position,final Node use) {
            final var ordinal=candidate.occurrence().property(Properties.TOKEN_ORDINAL);
            final var at=use.property(Properties.TOKEN_ORDINAL);
            if (ordinal.isEmpty() || at.isEmpty()
                || !graph.property(candidate.occurrence(),Properties.TOKEN_ORDINAL).equals(ordinal)
                || !graph.property(use,Properties.TOKEN_ORDINAL).equals(at)) return false;
            return candidate.index()>position && ordinal.orElseThrow()>at.orElseThrow()
                || candidate.index()==position && DeclarationVisibility.at(graph,candidate.occurrence(),use,false)
                    ==DeclarationVisibility.LATER;
        }
    }

    static boolean possible(final List<Node> visible, final ClassOccurrenceReplay replay) {
        return visible.stream().anyMatch(node -> isClass(node,replay))
            && visible.stream().anyMatch(node -> !isClass(node,replay));
    }

    private static boolean isClass(final Node node, final ClassOccurrenceReplay replay) {
        return node instanceof CppClass || replay.accepted(node);
    }

    /**
     * Reuses the exact prefix inventory, including all intervening frames.
     * An imported DECLARES bucket must not hide an omitted closer syntax name.
     * Only an actual committed modern occurrence can be a semantic reference.
     */
    static Optional<Bucket> prove(final Graph graph, final Scope owner, final Node use, final String name,
                                  final List<Node> visible, final UnresolvedNameShadows shadows) {
        try {
            if (!(use instanceof Variable || use instanceof NamedCall) || use.fragment().isEmpty()
                || use.property(Properties.TOKEN_ORDINAL).isEmpty()
                || !graph.property(use,Properties.TOKEN_ORDINAL).equals(use.property(Properties.TOKEN_ORDINAL))
                || use.property(Properties.NAME).filter(name::equals).isEmpty()
                || !graph.property(use,Properties.NAME).equals(use.property(Properties.NAME))
                || !ClassNameIndex.exactLocalPath(graph,use,owner)) return Optional.empty();
            final Scope inner = graph.scope(use).orElse(null);
            if (inner == null) return Optional.empty();
            final Node actual = ClassNameIndex.scopeSyntax(graph,inner);
            if (actual == null) return Optional.empty();
            final Node child = ClassNameIndex.directChild(graph,use,actual);
            if (child == null) return Optional.empty();
            final var path = ElaboratedLookup.actualPath(graph,actual,child);
            if (path.isEmpty() || path.getFirst().scope()!=inner) return Optional.empty();
            final var ordinals = new HashSet<Integer>();
            ordinals.add(use.property(Properties.TOKEN_ORDINAL).orElseThrow());
            final var replay = shadows.occurrences();
            for (final var frame : path) {
                // No new member, prototype, condition or controlled-scope lookup rule.
                if (!(frame.owner() instanceof TranslationUnit || frame.owner() instanceof Block
                    || frame.owner() instanceof Function function && function.bodyOptional().orElse(null)==frame.child()))
                    return Optional.empty();
                if (shadows.blocks(frame.scope(),name,use) || omittedIntroduction(graph,frame,use,name,shadows,replay))
                    return Optional.empty();
                final var actualNames = ElaboratedLookup.ordinaryCandidates(graph,frame,use,name,ordinals,replay);
                if (actualNames==null) return Optional.empty();
                if (frame.scope()!=owner) {
                    if (!actualNames.isEmpty()) return Optional.empty();
                    continue;
                }
                if (!(frame.owner() instanceof TranslationUnit || frame.owner() instanceof Block)
                    || actualNames.size()!=visible.size() || !actualNames.containsAll(visible)) return Optional.empty();
                final var bucket = partition(graph,owner,actualNames,replay);
                // The ordinary class identity is independently proved; no
                // cached HAS_TYPE or REFERS_TO is required by a name pass.
                return bucket.filter(value -> ClassNameIndex.target(graph,owner,value.classes(),use,replay).isPresent());
            }
            return Optional.empty();
        } catch (final IllegalStateException malformed) {
            return Optional.empty();
        }
    }

    static Optional<Bucket> partition(final Graph graph, final Scope owner, final List<Node> candidates,
                                      final ClassOccurrenceReplay replay) {
        final var classes = candidates.stream().filter(node -> isClass(node,replay)).toList();
        final var values = candidates.stream().filter(node -> !isClass(node,replay)).toList();
        if (classes.isEmpty() || values.isEmpty() || !ClassNameIndex.categoryClassPrefix(graph,owner,classes,replay)
            || values.stream().anyMatch(node -> !actualNonType(graph,node))) return Optional.empty();
        return Optional.of(new Bucket(classes,values));
    }

    private static boolean actualNonType(final Graph graph, final Node node) {
        final DeclarationKind kind=graph.declarationKind(node).orElse(null);
        if (!noRecovery(node)) return false;
        if (node instanceof Function function) {
            return kind==(function.bodyOptional().isPresent()?DeclarationKind.DEFINITION:DeclarationKind.DECLARATION_ONLY)
                && !ParameterScopeRules.redeclaresParameter(graph,function);
        }
        if (!(node instanceof Declarator declarator) || !(graph.parent(node).orElse(null) instanceof Declaration group)
            || group.isTypedef() || !group.declarators().contains(declarator)
            || group.declarators().size()!=group.initDeclarators().size() || !noRecovery(group)
            || !declarator.modifiers().isEmpty() && declarator.modifiers().getLast() instanceof FunctionSuffix
            || ParameterScopeRules.redeclaresParameter(graph,declarator)
            || ControlledScopeRules.redeclaresHeader(graph,declarator)
            || ControlledScopeRules.redeclaresInitializer(graph,declarator)) return false;
        final var expected = group.storageClass().orElse(null)==StorageClass.EXTERN && declarator.initializer().isEmpty()
            ? DeclarationKind.DECLARATION_ONLY : DeclarationKind.DEFINITION;
        return kind==expected;
    }

    private static boolean noRecovery(final Node root) {
        final var pending = new ArrayDeque<Node>();
        pending.push(root);
        while (!pending.isEmpty()) {
            final Node node=pending.pop();
            if (node instanceof SyntaxError) return false;
            final var rejected=node instanceof AlternativeNode choice ? choice.alternatives() : List.of();
            for (final var role : node.type().children()) {
                for (final Node child : node.children(role.tag())) {
                    if (rejected.stream().noneMatch(candidate -> candidate==child)) pending.push(child);
                }
            }
        }
        return true;
    }

    /** An omitted actual introduction is not permission to accept a later indexed class. */
    static boolean omittedIntroduction(final Graph graph, final ElaboratedLookup.Frame frame,
                                               final Node use, final String name, final UnresolvedNameShadows shadows,
                                               final ClassOccurrenceReplay replay) {
        if (frame.owner() instanceof TranslationUnit unit
            && ElaboratedLookup.priorHeaderRisk(graph,use,name,shadows,replay,unit,frame.child(),null)) return true;
        final var sequence=ClassNameIndex.sequence(frame.owner());
        if (sequence==null) return false;
        final int position=sequence.indexOf(frame.child());
        if (position<0) return true;
        for (final Node item : sequence.subList(0,position)) {
            if (!(item instanceof Declaration group) || group.isTypedef() || group.elaboratedClassKey().isEmpty()) continue;
            final Identifier token=group.typeIdentifier().orElse(null);
            if (token==null || !token.name().equals(name) || replay.accepted(token)) continue;
            final var proof=ElaboratedLookup.prove(graph,token,shadows,replay);
            if (proof.state()==ElaboratedLookup.State.ABSENT || proof.state()==ElaboratedLookup.State.UNKNOWN)
                return true;
        }
        return false;
    }
}
