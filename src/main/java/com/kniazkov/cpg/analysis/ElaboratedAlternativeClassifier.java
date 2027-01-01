/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.BinaryOperator;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Expression;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.Project;
import com.kniazkov.cpg.tree.Identifier;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Parameter;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Property;
import com.kniazkov.cpg.tree.Variable;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.AmbiguousStatement;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;

/** Proves only the name category of a real withheld ordinary statement alternative. */
final class ElaboratedAlternativeClassifier {
    enum Category { TYPE, VALUE, UNKNOWN }

    private static final Writer DISCARD = new Writer() {
        @Override public void addEdge(final Node source, final Node target, final Relation relation) { }
        @Override public <T> void addProperty(final Node node, final Property<T> key, final T value) { }
    };

    private ElaboratedAlternativeClassifier() { }

    static Map<AmbiguousStatement, Category> classify(final Graph syntax, final Set<AmbiguousStatement> withheld,
                                                       final Set<AmbiguousStatement> headerWithheld, final Set<AmbiguousStatement> mixedWithheld,
                                                       final Set<AmbiguousStatement> inlineWithheld, final List<List<Fragment>> macroInvocations,
                                                       final ExecutorService workers) throws InterruptedException {
        if (withheld.isEmpty()) return Map.of();
        final Graph ordinary;
        try {
            final var scoped = GraphPassGroup.run(syntax,List.of(new ScopePass()),workers);
            ordinary = GraphPassGroup.run(scoped,List.of(new DeclarationPass(false)),workers);
        } catch (final ExecutionException failure) {
            throw new IllegalStateException("Elaborated syntax-category proof failed",failure.getCause());
        }
        // The overlay retains earlier UNKNOWN records as well as proved ones.
        // Its writer is discarded; no declaration fact belongs to either
        // speculative branch or to the final syntax snapshot.
        // Keep the established object-only proof for choices outside the
        // new direct-header barrier, even in a translation unit containing both.
        final var replay=withheld.stream().anyMatch(choice -> !headerWithheld.contains(choice) && !inlineWithheld.contains(choice))
            ? ClassOccurrenceReplay.produce(ordinary,DISCARD) : null;
        final var headers=headerWithheld.isEmpty() ? null : ClassOccurrenceReplay.produce(ordinary,DISCARD,true);
        final var shadows=new UnresolvedNameShadows(ordinary);
        final Map<AmbiguousStatement,Category> result=new IdentityHashMap<>();
        for(final AmbiguousStatement choice:withheld) {
            if (ordinary.treeNodes().contains(choice) && !inlineWithheld.contains(choice)) {
                result.put(choice,category(ordinary,choice,headerWithheld.contains(choice)?headers:replay,shadows,mixedWithheld.contains(choice)));
            }
        }
        if (!inlineWithheld.isEmpty()) {
            try {
                // Local claims live in a separate private snapshot. Never
                // publish them into the legacy B4/C4/mixed category path.
                final var local=GraphPassGroup.run(ordinary,List.of(new NamedInlineDeclarationPass(true)),workers);
                final var localReplay=ClassOccurrenceReplay.produce(local,DISCARD);
                final var localShadows=new UnresolvedNameShadows(local);
                for (final AmbiguousStatement choice:inlineWithheld) if (local.treeNodes().contains(choice))
                    result.put(choice,LocalInlineAlternativeClassifier.category(local,choice,localReplay,localShadows,
                        invocations(local,choice,macroInvocations)));
            } catch (final ExecutionException failure) {
                throw new IllegalStateException("Local inline syntax-category proof failed",failure.getCause());
            }
        }
        return result;
    }

    private static List<Fragment> invocations(final Graph graph, final Node choice, final List<List<Fragment>> invocations) {
        if (invocations.isEmpty()) return List.of();
        Node unit=choice;
        while(unit!=null && !(unit instanceof TranslationUnit)) unit=graph.parent(unit).orElse(null);
        final List<? extends Node> units=graph.root() instanceof Project project?project.translationUnits():List.of(graph.root());
        final int index=units.indexOf(unit);
        // The preliminary syntax preserves the actual translation-unit order.
        if(index<0 || invocations.size()!=units.size()) throw new IllegalStateException("Missing actual preprocessing unit");
        return invocations.get(index);
    }

    private static Category category(final Graph graph, final AmbiguousStatement choice,
                                     final ClassOccurrenceReplay replay, final UnresolvedNameShadows shadows, final boolean mixed) {
        final Identifier token=witness(graph,choice);
        final Node parent=graph.parent(choice).orElse(null);
        if (token==null || !(parent instanceof Block block) || !block.statements().contains(choice)) return Category.UNKNOWN;
        final var path=ElaboratedLookup.actualPath(graph,block,choice);
        if (path.isEmpty()) return Category.UNKNOWN;
        if (mixed && path.stream().anyMatch(frame -> !(frame.owner() instanceof TranslationUnit || frame.owner() instanceof Block
            || frame.owner() instanceof Function function && function.bodyOptional().orElse(null)==frame.child()))) return Category.UNKNOWN;
        final Set<Integer> ordinals=new HashSet<>();
        ordinals.add(token.property(Properties.TOKEN_ORDINAL).orElseThrow());
        for (final var frame:path) {
            if(shadows.blocks(frame.scope(),token.name(),token)) return Category.UNKNOWN;
            if (mixed && MixedClassHiding.omittedIntroduction(graph,frame,token,token.name(),shadows,replay)) return Category.UNKNOWN;
            if(frame.owner() instanceof CppClass clazz) {
                // Only the existing actual containing-class injected category.
                return ClassNameIndex.injectedCategory(graph,clazz,frame.scope(),block,token,replay)
                    ? Category.TYPE : Category.UNKNOWN;
            }
            final var candidates=ElaboratedLookup.categoryCandidates(graph,frame,token,ordinals,replay,choice);
            if(candidates==null) return Category.UNKNOWN;
            if(candidates.isEmpty()) continue;
            if (mixed) {
                // The leading token is a private witness, not a committed use.
                if (!(frame.owner() instanceof TranslationUnit || frame.owner() instanceof Block)
                    || candidates.stream().noneMatch(CppClass.class::isInstance)) return Category.UNKNOWN;
                return MixedClassHiding.partition(graph,frame.scope(),candidates,replay).isPresent()
                    ? Category.VALUE : Category.UNKNOWN;
            }
            final var classes=candidates.stream().filter(node->node instanceof CppClass || replay.accepted(node)).toList();
            final var aliases=candidates.stream().filter(node->TypeNameLookup.isAlias(graph,node)).toList();
            final var values=candidates.stream().filter(node->!(node instanceof CppClass) && !replay.accepted(node)
                && !TypeNameLookup.isAlias(graph,node)).toList();
            if(!classes.isEmpty() && !ClassNameIndex.categoryClassPrefix(graph,frame.scope(),classes,replay)) return Category.UNKNOWN;
            if(!aliases.isEmpty()) return classes.isEmpty() && values.isEmpty() ? Category.TYPE : Category.UNKNOWN;
            // An actual non-type in the same ordinary scope hides the class
            // category. This says nothing about a unique semantic binding.
            if(!values.isEmpty()) return values.stream().allMatch(node->actualValue(graph,node)) ? Category.VALUE : Category.UNKNOWN;
            return classes.isEmpty() ? Category.UNKNOWN : Category.TYPE;
        }
        return Category.UNKNOWN;
    }

    private static boolean actualValue(final Graph graph, final Node node) {
        if(graph.declarationKind(node).filter(kind->!kind.introducesTypeName()).isEmpty()) return false;
        return switch(node) {
            case Declarator item -> graph.parent(item).orElse(null) instanceof Declaration group
                && !group.isTypedef() && !ParameterScopeRules.redeclaresParameter(graph,item)
                && !ControlledScopeRules.redeclaresInitializer(graph,item) && !ControlledScopeRules.redeclaresHeader(graph,item);
            case Function function -> !ParameterScopeRules.redeclaresParameter(graph,function);
            case Parameter ignored -> true;
            default -> false;
        };
    }

    /** The leading written token is shared by both independently parsed alternatives. */
    static Identifier witness(final Graph graph, final AmbiguousStatement choice) {
        if (!(choice.declarationAlternative() instanceof Declaration declaration) || declaration.isTypedef()
            || declaration.elaboratedClassKey().isPresent() || declaration.declarators().isEmpty()
            || declaration.declarators().size()!=declaration.initDeclarators().size()
            || graph.parent(declaration).orElse(null)!=choice || graph.parent(choice.expression()).orElse(null)!=choice) return null;
        final Identifier token=declaration.typeIdentifier().orElse(null);
        if(token==null || graph.parent(token).orElse(null)!=declaration || declaration.namedType().filter(token.name()::equals).isEmpty()) return null;
        Expression leading=choice.expression().expression().orElse(null);
        while(leading instanceof BinaryOperator binary) leading=binary.left();
        if(!(leading instanceof Variable variable) || !variable.name().equals(token.name())) return null;
        final var range=choice.fragment().orElse(null);
        final var written=token.fragment().orElse(null);
        if(range==null || written==null || range.source()!=written.source() || !range.begin().equals(written.begin())
            || written.end().offset()>range.end().offset() || !choice.fragment().equals(declaration.fragment())
            || !choice.fragment().equals(choice.expression().fragment()) || !token.fragment().equals(variable.fragment())) return null;
        final var ordinal=token.property(Properties.TOKEN_ORDINAL);
        if(ordinal.isEmpty() || !ordinal.equals(variable.property(Properties.TOKEN_ORDINAL))
            || !ordinal.equals(graph.property(token,Properties.TOKEN_ORDINAL))
            || !ordinal.equals(graph.property(variable,Properties.TOKEN_ORDINAL))) return null;
        // Alternative tokens are not actual declaration/reference occurrences.
        if(!graph.incoming(token,Relation.DECLARES).isEmpty() || !graph.incoming(variable,Relation.DECLARES).isEmpty()
            || graph.edges(choice).stream().anyMatch(edge->edge.relation()==Relation.HAS_SCOPE)
            || graph.edges(token).stream().anyMatch(edge->edge.relation()==Relation.HAS_SCOPE || edge.relation()==Relation.REFERS_TO)
            || graph.edges(variable).stream().anyMatch(edge->edge.relation()==Relation.HAS_SCOPE || edge.relation()==Relation.REFERS_TO)) return null;
        return token;
    }
}
