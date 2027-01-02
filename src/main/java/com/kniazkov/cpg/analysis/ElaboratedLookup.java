/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.DeclarationKind;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.For;
import com.kniazkov.cpg.tree.If;
import com.kniazkov.cpg.tree.While;
import com.kniazkov.cpg.tree.Switch;
import com.kniazkov.cpg.tree.Identifier;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Parameter;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Scope;
import com.kniazkov.cpg.tree.SyntaxError;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.CppClass;
import com.kniazkov.cpg.tree.cpp.AmbiguousStatement;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Proof of the narrow unqualified elaborated object lookup, not ordinary lookup. */
final class ElaboratedLookup {
    enum State { FOUND_CLASS, INVALID, ABSENT, UNKNOWN }

    record Proof(State state, Node target, String actualKey) {
        Proof(final State state, final Node target) { this(state, target, null); }
        Optional<Node> classTarget() {
            return state == State.FOUND_CLASS ? Optional.of(target) : Optional.empty();
        }

        Optional<Diagnostic> diagnostic(final Identifier use, final String key) {
            final String code;
            final List<String> arguments;
            if (state == State.INVALID && (target instanceof CppClass || target instanceof Identifier)) {
                code = DiagnosticCodes.CONFLICTING_ELABORATED_CLASS_KEY;
                arguments = List.of(use.name(), key, actualKey);
            } else if (state == State.INVALID) {
                code = DiagnosticCodes.INVALID_ELABORATED_ALIAS;
                arguments = List.of(use.name(), key);
            } else if (state == State.ABSENT && "enum".equals(key)) {
                code = DiagnosticCodes.MISSING_ELABORATED_ENUM;
                arguments = List.of(use.name());
            } else return Optional.empty();
            return Optional.of(new Diagnostic(use.fragment().orElse(null), Diagnostic.Phase.SEMANTIC,
                Diagnostic.Severity.ERROR, code, arguments));
        }
    }

    private static final Proof UNKNOWN = new Proof(State.UNKNOWN, null);
    private static final Proof ABSENT = new Proof(State.ABSENT, null);

    private ElaboratedLookup() { }

    static Proof prove(final Graph graph, final Identifier use, final UnresolvedNameShadows shadows) {
        final var occurrences = shadows.occurrences();
        if (ClassOccurrenceReplay.claimed(graph, use)) return UNKNOWN;
        return prove(graph, use, shadows, occurrences);
    }

    static Proof prove(final Graph graph, final Identifier use, final UnresolvedNameShadows shadows,
                       final ClassOccurrenceReplay occurrences) {
        return prove(graph,use,shadows,occurrences,true);
    }

    private static Proof prove(final Graph graph, final Identifier use, final UnresolvedNameShadows shadows,
                               final ClassOccurrenceReplay occurrences, final boolean priorHeaderBarrier) {
        final String key = TypeNameLookup.elaboratedKey(graph, use).orElse(null);
        if (key == null || !modern(graph, use, false)) return UNKNOWN;
        if (ElaboratedHeaderWitness.key(graph,use).isPresent()) {
            final var header=shadows.headerSite(use);
            if (header==null) return UNKNOWN;
            return provePath(graph,use,shadows,occurrences,key,header.unit(),List.of(new Frame(header.unit(),header.function(),header.owner())),header,priorHeaderBarrier);
        }
        if (!(graph.parent(use).orElse(null) instanceof Declaration group)
            || group.declarators().isEmpty() || group.declarators().size() != group.initDeclarators().size()
            || !graph.edges(use).stream().filter(edge -> edge.relation() == Relation.HAS_SCOPE).toList().isEmpty()
            || !graph.edges(group).stream().filter(edge -> edge.relation() == Relation.HAS_SCOPE).toList().isEmpty()) return UNKNOWN;
        final Node owner = graph.parent(group).orElse(null);
        if (!(owner instanceof TranslationUnit || owner instanceof Block || owner instanceof CppClass)) return UNKNOWN;
        final var path = actualPath(graph, owner, group);
        if (path.isEmpty() || !actualObjectUse(graph, group, use, path.getFirst().scope())) return UNKNOWN;
        return provePath(graph,use,shadows,occurrences,key,owner,path,null,priorHeaderBarrier);
    }

    private static Proof provePath(final Graph graph, final Identifier use, final UnresolvedNameShadows shadows,
                                   final ClassOccurrenceReplay occurrences, final String key, final Node owner,
                                   final List<Frame> path, final ElaboratedHeaderWitness.Site header,
                                   final boolean priorHeaderBarrier) {
        final var ordinals = new HashSet<Integer>();
        ordinals.add(use.property(Properties.TOKEN_ORDINAL).orElseThrow());
        for (final Frame frame : path) {
            // The earliest actual header might introduce a class, but this
            // stage has no producer. Never infer a later canonical occurrence
            // until that earlier possibility is independently settled.
            if (priorHeaderBarrier && frame.owner() instanceof TranslationUnit unit
                && priorHeaderRisk(graph,use,use.name(),shadows,occurrences,unit,frame.child(),header)) return UNKNOWN;
            final var candidates = candidates(graph, frame, use, ordinals, occurrences);
            if (candidates == null || shadows.blocks(frame.scope(), use.name(), use)) return UNKNOWN;
            final var classes = candidates.stream().filter(node -> node instanceof CppClass || occurrences.accepted(node)).toList();
            final var aliases = candidates.stream().filter(node -> TypeNameLookup.isAlias(graph, node)).toList();
            if (!aliases.isEmpty()) {
                // A direct TU object can name the exact class behind a proved
                // same-name inline typedef. The local/member/header branches
                // must retain their previous conservative boundary.
                if (header==null && owner==frame.owner() && owner instanceof TranslationUnit && !classes.isEmpty()) {
                    final var actual=SameNameInlineAlias.elaboratedTarget(graph,frame.scope(),candidates,use,occurrences,key);
                    if (actual.isPresent() && ClassNameIndex.valid(graph,actual.orElseThrow()))
                        return classProof(key,actual.orElseThrow());
                }
                return aliases.size() == 1 && classes.isEmpty() && candidates.size() == 1
                    ? new Proof(State.INVALID, aliases.getFirst()) : UNKNOWN;
            }
            if (!classes.isEmpty()) {
                if (classes.stream().allMatch(CppClass.class::isInstance)
                    && ClassNameIndex.ordered(graph, classes.stream().map(CppClass.class::cast).toList()).isEmpty()) return UNKNOWN;
                final Node selected = ClassNameIndex.target(graph, frame.scope(), classes, use, occurrences).orElse(null);
                if (selected instanceof CppClass clazz && ClassNameIndex.valid(graph, clazz)) return classProof(key, clazz);
                final var introduced = occurrences.occurrence(selected);
                return introduced == null ? UNKNOWN : classProof(key, selected, introduced.key());
            }
            if (frame.owner() instanceof CppClass clazz) {
                // Only the actual containing class's injected name is supported.
                // Other member-scope elaborated lookup is outside this proof.
                if (clazz.name().equals(use.name())) {
                    final boolean ownMember = owner == clazz || frame.child() instanceof Function;
                    if (!ownMember) return UNKNOWN;
                    final var injected = ClassNameIndex.injectedClassName(graph, frame.scope(), use, occurrences);
                    return injected.map(actual -> classProof(key, actual)).orElse(UNKNOWN);
                }
                // Direct class-member grammar remains own-name only. A method's
                // existing block lookup can still reach its outer lexical scope.
                if (owner == clazz || !(frame.child() instanceof Function)) return UNKNOWN;
            }
        }
        return ABSENT;
    }

    /** Nonrecursive prior-prefix barrier. The nested proof deliberately excludes this scan;
     * every preceding relevant header is checked independently against its own visible prefix. */
    static boolean priorHeaderRisk(final Graph graph, final Node use, final String name, final UnresolvedNameShadows shadows,
                                           final ClassOccurrenceReplay occurrences, final TranslationUnit unit,
                                           final Node active, final ElaboratedHeaderWitness.Site header) {
        final var marked=shadows.markedHeaders(unit,name);
        if (marked.isEmpty()) return false;
        final int position=unit.declarations().indexOf(active);
        if (position<0) return true;
        final int useOrdinal=use.property(Properties.TOKEN_ORDINAL).orElseThrow();
        for (final var mark : marked) {
            if (mark.token()==use) continue;
            final int candidate=unit.declarations().indexOf(mark.function());
            if (candidate<0) return true;
            boolean earlier=candidate<position;
            if (candidate==position) {
                if (header!=null && header.function()==mark.function()) {
                    if (header.slot()==mark.slot()) return true;
                    earlier=mark.slot()<header.slot();
                } else if (mark.function().bodyOptional().isPresent()
                    && ClassNameIndex.directChild(graph,use,mark.function())==mark.function().bodyOptional().orElseThrow()) {
                    earlier=true;
                } else return true;
            }
            final int ordinal=mark.token().property(Properties.TOKEN_ORDINAL).orElse(-1);
            if (!graph.property(mark.token(),Properties.TOKEN_ORDINAL).equals(mark.token().property(Properties.TOKEN_ORDINAL))
                || ordinal<0 || earlier && ordinal>=useOrdinal || !earlier && ordinal<=useOrdinal) return true;
            // A structurally and temporally later slot is not a possible
            // earlier introduction, even when its own spelling is unproved.
            if (!earlier) continue;
            if (shadows.headerSite(mark.token())==null) return true;
            if (occurrences.accepted(mark.token())) continue;
            if (ClassOccurrenceReplay.claimed(graph,mark.token())) return true;
            final var prior=prove(graph,mark.token(),shadows,occurrences,false);
            if (prior.state()==State.ABSENT || prior.state()==State.UNKNOWN) return true;
        }
        return false;
    }

    /** The written base belongs to real, modern object declarators in this scope. */
    static boolean actualObjectUse(final Graph graph, final Declaration group, final Identifier use,
                                           final Scope scope) {
        int previous = use.property(Properties.TOKEN_ORDINAL).orElseThrow();
        for (final Declarator decl : group.declarators()) {
            if (graph.parent(decl).orElse(null) != group || !modern(graph, decl, true)
                || !graph.incoming(decl, Relation.DECLARES).equals(Set.of(scope))
                || graph.declarationKind(decl).filter(kind -> !kind.introducesTypeName()).isEmpty()) return false;
            final int ordinal = decl.property(Properties.TOKEN_ORDINAL).orElseThrow();
            if (ordinal <= previous) return false;
            previous = ordinal;
        }
        return true;
    }

    private static Proof classProof(final String key, final CppClass clazz) {
        return classProof(key, clazz, clazz.key().spelling());
    }

    private static Proof classProof(final String key, final Node occurrence, final String actualKey) {
        final boolean compatible = !"enum".equals(key) && ("union".equals(key) == "union".equals(actualKey));
        return new Proof(compatible ? State.FOUND_CLASS : State.INVALID, occurrence, actualKey);
    }

    record Frame(Node owner, Node child, Scope scope) { }

    /** Require the exact structural chain; no skipped, invented or duplicate scopes. */
    static List<Frame> actualPath(final Graph graph, final Node owner, Node child) {
        final var result = new ArrayList<Frame>();
        for (Node node = owner; node != null; node = graph.parent(node).orElse(null)) {
            if (node instanceof SyntaxError) return List.of();
            final var scopes = graph.edges(node).stream().filter(edge -> edge.relation() == Relation.HAS_SCOPE).toList();
            final boolean expected = node instanceof TranslationUnit || node instanceof Block
                || node instanceof Function || node instanceof CppClass || node instanceof For
                || node instanceof If branch && branch.conditionDeclaration().isPresent()
                || node instanceof While loop && loop.conditionDeclaration().isPresent()
                || node instanceof Switch selection && selection.conditionDeclaration().isPresent();
            final boolean transparent = node instanceof If || node instanceof While || node instanceof Switch;
            if ((!expected && !transparent) || scopes.size() != (expected ? 1 : 0)) return List.of();
            if (expected) {
                if (!(scopes.getFirst().node() instanceof Scope scope)
                    || !graph.incoming(scope, Relation.HAS_SCOPE).equals(Set.of(node))) return List.of();
                if (!result.isEmpty() && !parents(graph, result.getLast().scope()).equals(List.of(scope))) return List.of();
                result.add(new Frame(node, child, scope));
            }
            if (node instanceof TranslationUnit unit) {
                return unit.declarationSequenceKnown() && parents(graph, result.getLast().scope()).isEmpty()
                    ? result : List.of();
            }
            child = node;
        }
        return List.of();
    }

    private static List<Node> parents(final Graph graph, final Scope scope) {
        return graph.edges(scope).stream().filter(edge -> edge.relation() == Relation.PARENT_SCOPE).map(edge -> edge.node()).toList();
    }

    /** Verify visible declaration edges against the active syntax list, not just an imported index. */
    private static List<Node> candidates(final Graph graph, final Frame frame, final Identifier use,
                                         final Set<Integer> ordinals, final ClassOccurrenceReplay occurrences) {
        return candidates(graph, frame, use, use.name(), ordinals, occurrences, null);
    }

    /** Same actual index checks; the shared written token is only a positional witness. */
    static List<Node> categoryCandidates(final Graph graph, final Frame frame, final Identifier witness,
                                         final Set<Integer> ordinals, final ClassOccurrenceReplay occurrences,
                                         final AmbiguousStatement choice) {
        return candidates(graph, frame, witness, witness.name(), ordinals, occurrences, choice);
    }

    /** The same ordered inventory, with an actual committed name use rather than a type token. */
    static List<Node> ordinaryCandidates(final Graph graph, final Frame frame, final Node use, final String name,
                                         final Set<Integer> ordinals, final ClassOccurrenceReplay occurrences) {
        return candidates(graph, frame, use, name, ordinals, occurrences, null);
    }

    private static List<Node> candidates(final Graph graph, final Frame frame, final Node use, final String name,
                                         final Set<Integer> ordinals, final ClassOccurrenceReplay occurrences,
                                         final AmbiguousStatement choice) {
        final List<? extends Node> syntax = switch (frame.owner()) {
            case TranslationUnit unit -> unit.declarations();
            case Block block -> block.statements();
            case CppClass clazz -> clazz.members();
            case Function function -> function.parameters();
            case For loop -> java.util.stream.Stream.concat(
                java.util.stream.Stream.concat(loop.initializer().stream(), loop.conditionDeclaration().stream()),
                java.util.stream.Stream.of(loop.body())).toList();
            case If branch -> java.util.stream.Stream.concat(
                java.util.stream.Stream.concat(branch.conditionDeclaration().stream(), java.util.stream.Stream.of(branch.thenBranch())),
                branch.elseBranch().stream()).toList();
            case While loop -> java.util.stream.Stream.concat(loop.conditionDeclaration().stream(),
                java.util.stream.Stream.of(loop.body())).toList();
            case Switch selection -> java.util.stream.Stream.concat(selection.conditionDeclaration().stream(),
                java.util.stream.Stream.of(selection.body())).toList();
            default -> List.of();
        };
        if (frame.owner() instanceof Function function) {
            if (function.bodyOptional().orElse(null) != frame.child()) return null;
        } else if (!syntax.contains(frame.child())) return null;
        final var actual = new ArrayList<Node>();
        final var allNamed = new ArrayList<Node>();
        boolean after = false;
        for (final Node item : syntax) {
            final boolean active = item == frame.child();
            if (active) after = true;
            if (!after && item instanceof SyntaxError) return null;
            final List<? extends Node> declarations;
            if (item instanceof Declaration group && group.namedClassSpecifier().filter(clazz->
                InlineClassWitness.committed(graph,clazz)!=null).isPresent()) {
                final var actualGroup=new ArrayList<Node>();actualGroup.add(group.namedClassSpecifier().orElseThrow());
                actualGroup.addAll(group.declarators());declarations=actualGroup;
            } else declarations=item instanceof Declaration group?group.declarators():List.of(item);
            if (!after && item instanceof Declaration group && group.declarators().size() != group.initDeclarators().size()) return null;
            for (final Node candidate : declarations) {
                final boolean matching = candidate.property(Properties.NAME).filter(name::equals).isPresent();
                if (!matching) {
                    if (!after && (candidate instanceof CppClass || candidate instanceof Declarator
                        || candidate instanceof Function || candidate instanceof Parameter && candidate.property(Properties.NAME).isPresent())
                        && (!modern(graph, candidate, true)
                            || !ordinals.add(candidate.property(Properties.TOKEN_ORDINAL).orElseThrow())
                            || !graph.incoming(candidate, Relation.DECLARES).equals(Set.of(frame.scope()))
                            || DeclarationVisibility.at(graph, candidate, use, false) != DeclarationVisibility.VISIBLE)) return null;
                    continue;
                }
                if (!(candidate instanceof CppClass || candidate instanceof Declarator || candidate instanceof Function
                    || candidate instanceof Parameter) || !modern(graph, candidate, true)
                    || !ordinals.add(candidate.property(Properties.TOKEN_ORDINAL).orElseThrow())
                    || !graph.incoming(candidate, Relation.DECLARES).equals(Set.of(frame.scope()))) return null;
                allNamed.add(candidate);
                final var visible = DeclarationVisibility.at(graph, candidate, use, false);
                // The actual sibling sequence and logical declaration boundary
                // must agree. A forged later occurrence cannot become visible.
                // The active enclosing function/class name can already be
                // visible in its body; the active object's own names cannot.
                if (visible == DeclarationVisibility.UNKNOWN
                    || !after && visible != DeclarationVisibility.VISIBLE
                    || after && !active && visible != DeclarationVisibility.LATER
                    || active && item instanceof Declaration && !(candidate instanceof CppClass) && visible != DeclarationVisibility.LATER) return null;
                if (visible == DeclarationVisibility.VISIBLE) {
                    final var kind = graph.declarationKind(candidate).orElse(null);
                    if (kind == null || candidate instanceof CppClass clazz && !ClassNameIndex.valid(graph, clazz)
                        || candidate instanceof Declarator decl && (!(graph.parent(decl).orElse(null) instanceof Declaration group)
                            || group.isTypedef() != (kind == DeclarationKind.TYPE_ALIAS))
                        || !(candidate instanceof CppClass) && !TypeNameLookup.isAlias(graph, candidate) && kind.introducesTypeName()) return null;
                    actual.add(candidate);
                }
            }
        }
        final var introduced = choice == null ? occurrences.visible(frame.scope(), name, use, null)
            : occurrences.visibleForCategory(frame.scope(), name, (Identifier) use, choice);
        if (introduced == null) return null;
        for (final Node occurrence : introduced) {
            if (!ordinals.add(occurrence.property(Properties.TOKEN_ORDINAL).orElseThrow())) return null;
            actual.add(occurrence);
        }
        final var indexed = graph.edges(frame.scope()).stream().filter(edge -> edge.relation() == Relation.DECLARES)
            .map(edge -> edge.node()).filter(node -> !(node instanceof Identifier)).filter(node -> node.property(Properties.NAME).filter(name::equals).isPresent()).toList();
        return indexed.size() == allNamed.size() && indexed.containsAll(allNamed) ? actual : null;
    }

    private static boolean modern(final Graph graph, final Node node, final boolean declaration) {
        return graph.treeNodes().contains(node) && node.property(Properties.TOKEN_ORDINAL).isPresent()
            && graph.property(node, Properties.TOKEN_ORDINAL).equals(node.property(Properties.TOKEN_ORDINAL))
            && (!declaration || node.property(Properties.DECLARATION_ORDER).isPresent()
                && node.property(Properties.DECLARATION_ORDER).orElseThrow() > node.property(Properties.TOKEN_ORDINAL).orElseThrow()
                && graph.property(node, Properties.DECLARATION_ORDER).equals(node.property(Properties.DECLARATION_ORDER)));
    }
}
