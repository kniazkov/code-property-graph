/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.AlternativeNode;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.ErrorExpression;
import com.kniazkov.cpg.tree.cpp.Sizeof;
import com.kniazkov.cpg.tree.cpp.Typeid;
import com.kniazkov.cpg.tree.ArraySpecifier;
import com.kniazkov.cpg.tree.Constructor;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Property;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Identifier;
import com.kniazkov.cpg.tree.MemberInitializer;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Parameter;
import com.kniazkov.cpg.tree.Scope;
import com.kniazkov.cpg.tree.Variable;
import com.kniazkov.cpg.tree.cpp.CppClass;
import com.kniazkov.cpg.tree.cpp.CppTypeId;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Links simple unqualified C++03 name uses without resolving calls or overload sets. */
public final class NameLookupPass implements Pass {

    private final boolean reportErrors;

    public NameLookupPass() { this(true); }

    public NameLookupPass(final boolean reportErrors) { this.reportErrors = reportErrors; }

    private record Visit(Node node, boolean inDefault, boolean unevaluated) { }

    @Override
    public void run(final Graph input, final Writer writer) {
        final var lookup = new Lookup(input);
        final var pending = new ArrayDeque<Visit>();
        pending.push(new Visit(input.root(), false, false));
        while (!pending.isEmpty()) {
            final var visit = pending.pop();
            final Node node = visit.node();
            // A recovered expression is not proof of evaluation or a name use.
            if (visit.inDefault() && node instanceof ErrorExpression) continue;
            final Optional<Node> target = switch (node) {
                case Variable variable -> visit.inDefault() ? lookup.defaultVariable(variable) : lookup.unqualified(variable);
                case NamedCall call -> visit.inDefault() ? Optional.empty() : lookup.namedObject(call);
                case Identifier identifier -> lookup.identifier(identifier);
                default -> Optional.empty();
            };
            target.ifPresent(declaration -> {
                writer.addEdge(node, declaration, Relation.REFERS_TO);
                if (visit.inDefault() && !visit.unevaluated() && node instanceof Variable variable
                    && DefaultNameContext.forbidden(input, declaration)) {
                    // Preserve the actual lexical target, even when evaluation is illegal.
                    writer.addProperty(node, Properties.INVALID_DEFAULT_NAME, true);
                    if (reportErrors) DiagnosticCollector.publish(input, writer, node,
                        new Diagnostic(node.fragment().orElse(null), Diagnostic.Phase.SEMANTIC,
                            Diagnostic.Severity.ERROR, DiagnosticCodes.INVALID_DEFAULT_NAME, List.of(variable.name())));
                }
            });
            if (reportErrors && target.isEmpty() && node instanceof Identifier name) {
                lookup.elaboratedDiagnostic(name).ifPresent(diagnostic ->
                    DiagnosticCollector.publish(input, writer, name, diagnostic));
            }
            final List<? extends Node> alternatives = node instanceof AlternativeNode choice
                ? choice.alternatives() : List.of();
            final var roles = new ArrayList<>(node.type().children());
            for (final var role : roles.reversed()) {
                final boolean defaultRole = Identifiers.DEFAULT_ARGUMENT.equals(role.tag());
                if (defaultRole && (!(node instanceof Parameter parameter)
                    || !DefaultNameContext.supported(input, parameter))) continue;
                for (final Node child : node.children(role.tag()).reversed()) {
                    if (alternatives.stream().noneMatch(candidate -> candidate == child)) {
                        // sizeof is unevaluated. typeid evaluation needs later proof:
                        // binding its name is safe, diagnosing evaluation is not.
                        pending.push(new Visit(child, visit.inDefault() || defaultRole,
                            visit.unevaluated() || node instanceof Sizeof || node instanceof Typeid));
                    }
                }
            }
        }
    }

    static final class Lookup {

        private final Graph graph;
        private final UnresolvedNameShadows shadows;
        private final MixedClassHiding.Potential mixed;
        private final Map<Scope, Map<String, List<Node>>> names = new IdentityHashMap<>();
        private final Map<Node, DeclarationTypePass.DeclaratorTypes> aliasMemos = new IdentityHashMap<>();

        Lookup(final Graph graph) {
            this.graph = graph;
            shadows = new UnresolvedNameShadows(graph);
            mixed = new MixedClassHiding.Potential(graph,shadows);
            for (final Node node : graph.nodes()) {
                if (node instanceof Scope scope) {
                    final Map<String, List<Node>> table = new HashMap<>();
                    graph.edges(scope).stream().filter(edge -> edge.relation() == Relation.DECLARES)
                        .map(edge -> edge.node()).filter(declaration -> !(declaration instanceof Identifier)
                            || shadows.occurrences().accepted(declaration)).forEach(declaration ->
                            declaredName(declaration).ifPresent(name ->
                                table.computeIfAbsent(name, unused -> new ArrayList<>()).add(declaration)));
                    names.put(scope, table);
                }
            }
        }

        Optional<Node> unqualified(final Variable use) {
            return unqualified(use, use.name(), false);
        }

        Optional<Node> defaultVariable(final Variable use) {
            try {
                return unqualified(use).filter(target -> {
                    // Imported DECLARES facts must agree with the actual syntax owner.
                    final var owner = graph.parent(target).flatMap(graph::scope);
                    return owner.isPresent() && graph.incoming(target, Relation.DECLARES)
                        .equals(java.util.Set.of(owner.orElseThrow()));
                });
            } catch (final IllegalStateException malformedScope) {
                return Optional.empty();
            }
        }

        /** An ungrouped call can name an ordinary object without resolving a function. */
        Optional<Node> namedObject(final NamedCall call) {
            try {
                return unqualified(call, call.name(), true);
            } catch (final IllegalStateException malformedScope) {
                // Imported contradictory lexical scopes are not binding evidence.
                return Optional.empty();
            }
        }

        private Optional<Node> unqualified(final Node use, final String name, final boolean namedCall) {
            final var seen = Collections.newSetFromMap(new IdentityHashMap<Scope, Boolean>());
            for (Scope scope = graph.scope(use).orElse(null); scope != null && seen.add(scope);
                 scope = enclosing(scope).orElse(null)) {
                if (shadows.blocks(scope, name, use) || shadows.occurrences().visible(scope, name, use, null) == null) return Optional.empty();
                if (namedCall && classScope(scope)) {
                    // Class members, accessibility and inherited names require
                    // separate lookup proof. Never leak an outer object here.
                    return Optional.empty();
                }
                Node target = null;
                List<Node> competing = null;
                // Inspect every declared name for a named call, including
                // unsupported kinds that must not expose an outer object.
                final var visibleNames = namedCall ? graph.edges(scope).stream()
                    .filter(edge -> edge.relation() == Relation.DECLARES
                        && edge.node().property(Properties.NAME).filter(name::equals).isPresent()
                        && (!(edge.node() instanceof Identifier) || shadows.occurrences().accepted(edge.node())))
                    .map(com.kniazkov.cpg.graph.Edge::node).toList() : candidates(scope, name);
                for (final Node candidate : visibleNames) {
                    // A name is not declared until its own array suffix is complete.
                    // This structural guard also works for macro-produced dimensions.
                    if (ownArrayBound(candidate, use)) {
                        continue;
                    }
                    // Complete-class lookup sees members declared later. Local lookup remains
                    // point-sensitive, and an ambiguous inner scope must not fall through.
                    if (!classScope(scope)) {
                        final var visibility = DeclarationVisibility.at(graph, candidate, use, !namedCall);
                        if (visibility == DeclarationVisibility.UNKNOWN) return Optional.empty();
                        if (visibility == DeclarationVisibility.LATER) continue;
                    }
                    if (candidate instanceof Function function
                        && ParameterScopeRules.redeclaresParameter(graph, function)
                        || candidate instanceof Declarator declarator
                        && (ParameterScopeRules.redeclaresParameter(graph, declarator)
                        || ControlledScopeRules.redeclaresHeader(graph, declarator)
                        || ControlledScopeRules.redeclaresInitializer(graph, declarator))) {
                        // A diagnosed paired-scope redeclaration is not a valid shadow.
                        return Optional.empty();
                    }
                    if (target == null) target = candidate;
                    else {
                        if (competing == null) competing = new ArrayList<>(List.of(target));
                        competing.add(candidate);
                    }
                }
                if (competing == null && mixed.at(scope,name,use)) {
                    // The actual mixed syntax may not be omitted from an
                    // imported index to manufacture a single visible binding.
                    return Optional.empty();
                }
                if (competing != null) {
                    // Only an independently proved compatible class can be
                    // hidden by a unique actual non-type in this same scope.
                    // Other multiple candidates keep the old conservative stop.
                    if (!MixedClassHiding.possible(competing,shadows.occurrences())) return Optional.empty();
                    final var proof=MixedClassHiding.prove(graph,scope,use,name,competing,shadows);
                    if (proof.isEmpty() || proof.orElseThrow().nonTypes().size()!=1) return Optional.empty();
                    target=proof.orElseThrow().nonTypes().getFirst();
                }
                if (target != null) {
                    if (!namedCall) return isValue(target) ? Optional.of(target) : Optional.empty();
                    // A function remains a candidate for CALL_LOOKUP, never a
                    // REFERS_TO target of this syntax. A missing type does not
                    // invalidate the lexical identity of a genuine object.
                    final boolean ordinary = target instanceof Parameter || target instanceof Declarator
                        && graph.parent(target).orElse(null) instanceof Declaration declaration && !declaration.isTypedef();
                    return ordinary && graph.treeNodes().contains(target)
                        && graph.incoming(target, Relation.DECLARES).size() == 1
                        && graph.incoming(target, Relation.DECLARES).contains(scope) ? Optional.of(target) : Optional.empty();
                }
            }
            return Optional.empty();
        }

        Optional<Node> identifier(final Identifier use) {
            if (ClassOccurrenceReplay.claimed(graph, use)) return Optional.empty();
            final Node parent = graph.parent(use).orElse(null);
            if (parent instanceof Declaration declaration && declaration.typeIdentifier().orElse(null) == use
                || parent instanceof Function function && function.typeIdentifier().orElse(null) == use
                || parent instanceof Parameter parameter && parameter.typeIdentifier().orElse(null) == use
                || parent instanceof CppTypeId typeId && typeId.typeIdentifier().orElse(null) == use) {
                return TypeNameLookup.target(graph, use, this::equivalentAliases, shadows);
            }
            return initializerField(use);
        }

        Optional<Diagnostic> elaboratedDiagnostic(final Identifier use) {
            if (TypeNameLookup.elaboratedKey(graph, use).isEmpty()) return Optional.empty();
            final var proof = ElaboratedLookup.prove(graph, use, shadows);
            return proof.diagnostic(use, TypeNameLookup.elaboratedKey(graph, use).orElseThrow());
        }

        private Optional<Declarator> equivalentAliases(final List<Declarator> declarations) {
            Node unit = declarations.getFirst();
            while (!(unit instanceof TranslationUnit) && graph.parent(unit).isPresent()) {
                unit = graph.parent(unit).orElseThrow();
            }
            // REFERS_TO-only analysis may privately compare type identities. The
            // same canonical resolver is reused lazily; no HAS_TYPE, diagnostics
            // or other relations leave this comparison memo.
            final var memo = aliasMemos.computeIfAbsent(unit, owner -> {
                final var types = new DeclarationTypePass.DeclaratorTypes(graph, new Writer() {
                    @Override
                    public void addEdge(final Node source, final Node target, final Relation relation) { }

                    @Override
                    public <T> void addProperty(final Node node, final Property<T> key, final T value) { }
                }, new TypePool(), false);
                types.prepareAliases(owner);
                return types;
            });
            return memo.equivalentAliases(declarations);
        }

        Optional<Node> initializerField(final Identifier name) {
            if (!(graph.parent(name).orElse(null) instanceof MemberInitializer initializer)
                || initializer.identifier() != name
                || !(graph.parent(initializer).orElse(null) instanceof Constructor ctor)
                || !(graph.parent(ctor).orElse(null) instanceof CppClass clazz)) {
                return Optional.empty();
            }
            // Only the initializer's target uses this rule. Its arguments enter normal lookup.
            final List<Node> fields = graph.scope(clazz).stream()
                .flatMap(scope -> candidates(scope, name.name()).stream())
                .filter(node -> node instanceof Declarator && isValue(node)).toList();
            return fields.size() == 1 ? Optional.of(fields.getFirst()) : Optional.empty();
        }

        private boolean ownArrayBound(final Node candidate, final Node use) {
            if (!(candidate instanceof Declarator || candidate instanceof Parameter)) {
                return false;
            }
            boolean array = false;
            for (Node parent = graph.parent(use).orElse(null); parent != null;
                 parent = graph.parent(parent).orElse(null)) {
                array |= parent instanceof ArraySpecifier;
                if (parent instanceof Declarator || parent instanceof Parameter) {
                    return array && parent == candidate;
                }
            }
            return false;
        }

        private Optional<Scope> enclosing(final Scope scope) {
            final var parents = graph.edges(scope).stream().filter(edge -> edge.relation() == Relation.PARENT_SCOPE)
                .map(com.kniazkov.cpg.graph.Edge::node).toList();
            return parents.size() == 1 && parents.getFirst() instanceof Scope parent ? Optional.of(parent) : Optional.empty();
        }

        private List<Node> candidates(final Scope scope, final String name) {
            return names.getOrDefault(scope, Map.of()).getOrDefault(name, List.of());
        }

        private boolean classScope(final Scope scope) {
            return graph.incoming(scope, Relation.HAS_SCOPE).stream().anyMatch(CppClass.class::isInstance);
        }

        private boolean isValue(final Node declaration) {
            return switch (declaration) {
                case Declarator declarator -> !(graph.parent(declarator).orElse(null) instanceof Declaration group)
                    || !group.isTypedef();
                case Parameter ignored -> true;
                case Function ignored -> true;
                default -> false;
            };
        }
    }

    private static Optional<String> declaredName(final Node node) {
        return switch (node) {
            case Declarator declarator -> Optional.of(declarator.name());
            case CppClass clazz -> Optional.of(clazz.name());
            case Identifier name -> Optional.of(name.name());
            case Function function -> Optional.of(function.name());
            case Constructor ctor -> Optional.of(ctor.name());
            case Parameter parameter -> parameter.name();
            default -> Optional.empty();
        };
    }
}
