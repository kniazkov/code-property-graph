/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis.dataflow;

import com.kniazkov.cpg.analysis.ClassNameIndex;
import com.kniazkov.cpg.analysis.CallableClauseProof;
import com.kniazkov.cpg.graph.Edge;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.AddressOf;
import com.kniazkov.cpg.tree.AdditionAssignment;
import com.kniazkov.cpg.tree.Assignment;
import com.kniazkov.cpg.tree.ArraySpecifier;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Constructor;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.DefaultEvaluation;
import com.kniazkov.cpg.tree.Expression;
import com.kniazkov.cpg.tree.For;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.FunctionSuffix;
import com.kniazkov.cpg.tree.Grouping;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.MemberAccess;
import com.kniazkov.cpg.tree.MemberAccessKind;
import com.kniazkov.cpg.tree.MemberCall;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Parameter;
import com.kniazkov.cpg.tree.PreIncrement;
import com.kniazkov.cpg.tree.ReferenceSpecifier;
import com.kniazkov.cpg.tree.UnorderedEvaluation;
import com.kniazkov.cpg.tree.Variable;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Intraprocedural reaching definitions of locals, parameters, and fields of simple local objects.
 * Uses existing CFG, name, and type links without modeling pointers, general call effects, or numeric values.
 */
public final class LocalReachingDefinitions {

    private LocalReachingDefinitions() {
    }

    /**
     * Computes the possible definition sites reaching each reachable local read in one callable.
     * A plain assignment target is not a read; compound assignment and increment first read their target.
     * Parameter nodes are their entry definitions. A missing read and a reachable read without definitions
     * are distinguishable by map membership. Both the map and its sets are immutable.
     *
     * @param graph analyzed graph with CFG and REFERS_TO
     * @param callable a function or constructor definition
     * @return read occurrences mapped to the definitions that may reach them
     */
    public static Map<Variable, Set<Node>> reads(final Graph graph, final Node callable) {
        final var locals = new HashMap<Variable, Set<Node>>();
        readSites(graph, callable).forEach((use, sources) -> {
            if (use instanceof Variable variable) {
                locals.put(variable, sources);
            }
        });
        return Map.copyOf(locals);
    }

    /**
     * Computes definition sites for direct local and supported field reads. Field access requires known class
     * type and an explicit dot receiver bound to a local object declared outside a loop.
     * Only trivial default constructors with literal field initializers supply definitions at declaration.
     *
     * @param graph analyzed graph with CFG, REFERS_TO, and (for fields) declaration types
     * @param callable a function or constructor definition
     * @return immutable read-to-definition map, with no DFG publication
     */
    public static Map<Expression, Set<Node>> readSites(final Graph graph, final Node callable) {
        final var binding = new Binding(graph, callable, null);
        final var methods = new ReceiverCallFlow.Session(binding);
        final var solved = solve(binding, Map.of(), methods);
        final var reads = new HashMap<Expression, Set<Node>>();
        solved.inputs().forEach((point, in) -> {
            if (point instanceof Expression expression && binding.isRead(expression)) {
                final StorageLocation location = binding.location(expression);
                if (location != null && !binding.aliased(location)) {
                    reads.put(expression, in.definitionsAt(location));
                }
            }
        });
        return Map.copyOf(reads);
    }

    static ForwardDataFlow.Result<Node, ReachingDefinitions.State<StorageLocation, Node>> solve(
            final Binding binding, final Map<StorageLocation, Set<Node>> incoming,
            final ReceiverCallFlow.Session methods) {
        final Graph graph = binding.graph();
        final Node callable = binding.callable();
        final var parameters = switch (callable) {
            case Function function -> function.parameters();
            case Constructor constructor -> constructor.parameters();
            default -> throw new IllegalArgumentException("Expected a function or constructor");
        };
        final var entry = targets(graph, callable, Relation.HAS_ENTRY);
        final var lattice = new ReachingDefinitions<StorageLocation, Node>();
        if (entry.isEmpty()) {
            return new ForwardDataFlow.Result<>(lattice.bottom(), Map.of(), Map.of());
        }
        if (entry.size() != 1) {
            throw new IllegalArgumentException("Expected one CFG entry for the callable");
        }
        final var seeds = new HashMap<>(incoming);
        for (final Parameter parameter : parameters) {
            if (parameter.name().isPresent() && !unprovedFunctionDeclarator(graph, parameter) && !unprovedParameterStorage(graph, parameter)) {
                seeds.put(new StorageLocation.Local(parameter), Set.of(parameter));
            }
        }
        final var flow = new OperandFlow(graph, entry.getFirst());
        return ForwardDataFlow.solve(lattice, Map.of(entry.getFirst(), lattice.reachable(seeds)), flow::successors,
            (point, in) -> methods != null && point instanceof MemberCall call
                ? methods.transfer(lattice, call, in) : binding.transfer(lattice, point, in));
    }

    static List<Node> targets(final Graph graph, final Node source, final Relation relation) {
        return graph.edges(source).stream().filter(edge -> edge.relation() == relation).map(Edge::node).toList();
    }

    /** Only a positively known const pointer is rejected here; unknown lvalues keep the existing flow policy. */
    static boolean constPointerTarget(final Graph graph, final Expression target) {
        final var types = targets(graph, target, Relation.HAS_TYPE);
        return types.size() == 1 && types.getFirst() instanceof ComputedType type
            && type.kind() == ComputedType.Kind.POINTER && type.qualifiers().isConst();
    }

    static boolean referenceDeclarator(final Graph graph, final Node node) {
        if (!(node instanceof Declarator declarator)) return false;
        if (declarator.operators().stream().anyMatch(ReferenceSpecifier.class::isInstance)) return true;
        final var types = targets(graph, declarator, Relation.HAS_TYPE);
        if (types.size() == 1 && types.getFirst() instanceof ComputedType type) {
            return type.kind() == ComputedType.Kind.REFERENCE;
        }
        // A visible alias may still have an unproved (including historical
        // reference-qualified) type. Do not treat its initializer as a known scalar copy.
        if (graph.parent(declarator).orElse(null) instanceof Declaration group) {
            return group.typeIdentifier().stream().flatMap(name -> targets(graph, name, Relation.REFERS_TO).stream())
                .anyMatch(alias -> alias instanceof Declarator
                    && graph.parent(alias).orElse(null) instanceof Declaration definition && definition.isTypedef());
        }
        return false;
    }

    static boolean unprovedFunctionDeclarator(final Graph graph, final Node node) {
        return switch (node) {
            case Declarator declarator -> {
                final var pointer = functionPointee(graph, declarator);
                if (pointer != null) {
                    // A pointer object is scalar storage, but an unknown or
                    // incompatible initializer is not a reaching definition.
                    // The same rule applies to a pointer typedef alias.
                    yield declarator.initializer().filter(source -> functionPointee(graph, source) != pointer).isPresent();
                }
                yield declarator.modifiers().stream().anyMatch(FunctionSuffix.class::isInstance);
            }
            case Parameter parameter -> parameter.declarator().stream().flatMap(shape -> shape.modifiers().stream())
                .anyMatch(FunctionSuffix.class::isInstance)
                && !provedPointerParameter(graph, parameter);
            case null, default -> false;
        };
    }

    private static ComputedType functionPointee(final Graph graph, final Node node) {
        final var types = targets(graph, node, Relation.HAS_TYPE);
        if (types.size() != 1 || !(types.getFirst() instanceof ComputedType pointer)
            || pointer.kind() != ComputedType.Kind.POINTER) return null;
        final var elements = targets(graph, pointer, Relation.TYPE_ELEMENT);
        return elements.size() == 1 && elements.getFirst() instanceof ComputedType function
            && graph.functionSignature(function).isPresent() ? function : null;
    }

    static boolean unprovedFunctionPointerWrite(final Graph graph, final Node point) {
        return switch (point) {
            case Assignment assignment -> {
                final var wanted = functionPointee(graph, assignment.left());
                yield wanted != null && functionPointee(graph, assignment) != wanted;
            }
            case AdditionAssignment assignment -> functionPointee(graph, assignment.left()) != null;
            case PreIncrement increment -> functionPointee(graph, increment.operand()) != null;
            default -> false;
        };
    }

    private static boolean unprovedParameterStorage(final Graph graph, final Parameter parameter) {
        // A proved reference shape is not a binding or scalar entry definition.
        // A forbidden parameter must not acquire a reaching definition either.
        return graph.property(parameter, com.kniazkov.cpg.tree.Properties.INVALID_FUNCTION_TYPE).orElse(false)
            || targets(graph, parameter, Relation.HAS_TYPE).stream().anyMatch(node ->
                node instanceof ComputedType type && type.kind() == ComputedType.Kind.REFERENCE);
    }

    private static boolean provedPointerParameter(final Graph graph, final Parameter parameter) {
        final var types = targets(graph, parameter, Relation.HAS_TYPE);
        return types.size() == 1 && types.getFirst() instanceof ComputedType type
            && type.kind() == ComputedType.Kind.POINTER;
    }

    static boolean arrayDeclarator(final Graph graph, final Node node) {
        if (!(node instanceof Declarator declarator)) return false;
        if (!declarator.modifiers().isEmpty() && declarator.modifiers().getLast() instanceof ArraySpecifier) return true;
        final var types = targets(graph, declarator, Relation.HAS_TYPE);
        return types.size() == 1 && types.getFirst() instanceof ComputedType type && type.kind() == ComputedType.Kind.ARRAY;
    }

    record Binding(Graph graph, Node callable, Declarator receiver, Set<Node> addressTaken) {

        Binding(final Graph graph, final Node callable, final Declarator receiver) {
            this(graph, callable, receiver, addressedEntities(graph, callable));
        }

        private static Set<Node> addressedEntities(final Graph graph, final Node callable) {
            final var result = new HashSet<Node>();
            final var pending = new ArrayDeque<Node>();
            pending.push(callable);
            while (!pending.isEmpty()) {
                final Node node = pending.pop();
                if (node != callable && (node instanceof Function || node instanceof Constructor || node instanceof CppClass)) {
                    continue;
                }
                if (node instanceof com.kniazkov.cpg.tree.cpp.Sizeof) {
                    // An address in an unevaluated operand cannot introduce aliasing.
                    continue;
                }
                final Expression selected = node instanceof AddressOf address ? address.operand()
                    : referenceDeclarator(graph, node) ? ((Declarator) node).initializer().orElse(null) : null;
                if (selected != null) {
                    // A direct reference initializer may select alias storage; until binding is modeled,
                    // withhold scalar reaching-definition claims for that potentially addressed entity.
                    Expression operand = selected;
                    while (operand instanceof Grouping group) {
                        operand = group.expression();
                    }
                    if (operand instanceof Variable) {
                        final var found = targets(graph, operand, Relation.REFERS_TO);
                        if (found.size() == 1) {
                            result.add(found.getFirst());
                        }
                    }
                }
                for (final var role : node.type().children()) {
                    // Only committed alternatives are traversed by later semantic passes.
                    final var alternatives = node instanceof com.kniazkov.cpg.tree.AlternativeNode choice
                        ? choice.alternatives() : List.<Node>of();
                    for (final Node child : node.children(role.tag())) {
                        if (alternatives.stream().noneMatch(candidate -> candidate == child)) {
                            pending.push(child);
                        }
                    }
                }
            }
            return Set.copyOf(result);
        }

        boolean aliased(final StorageLocation location) {
            // This lattice does not yet model alias writes. Withhold reaching definitions
            // for address-taken storage instead of treating a prior direct write as proof.
            return switch (location) {
                case StorageLocation.Local local -> addressTaken.contains(local.declaration());
                case StorageLocation.Field field -> addressTaken.contains(field.receiver()) || addressTaken.contains(field.declaration());
            };
        }

        boolean isRead(final Expression expression) {
            final Node parent = graph.parent(expression).orElse(null);
            Node addressed = expression;
            Node enclosing = parent;
            while (enclosing instanceof Grouping) {
                addressed = enclosing;
                enclosing = graph.parent(enclosing).orElse(null);
            }
            if (enclosing instanceof AddressOf address && address.operand() == addressed
                || referenceDeclarator(graph, enclosing) && ((Declarator) enclosing).initializer().orElse(null) == addressed) {
                return false; // Selecting a place is not reading the stored scalar value.
            }
            return !(parent instanceof Assignment assign && assign.left() == expression)
                && !(expression instanceof Variable && parent instanceof MemberAccess member
                    && member.receiver() == expression && member.access() == MemberAccessKind.DOT);
        }

        StorageLocation location(final Node target) {
            if (target instanceof Variable) {
                final Node bound = singleTarget(target, Relation.REFERS_TO);
                if (isLocal(bound)) {
                    return new StorageLocation.Local(bound);
                }
                if (receiver != null && bound instanceof Declarator field && !referenceDeclarator(graph, field)
                    && !arrayDeclarator(graph, field) && graph.parent(callable).orElse(null) instanceof CppClass owner
                    && graph.parent(field).flatMap(graph::parent).orElse(null) == owner) {
                    // In a method the resolved unqualified field name uses this call's receiver.
                    return new StorageLocation.Field(receiver, field);
                }
                return null;
            }
            if (target instanceof MemberAccess access && access.access() == MemberAccessKind.DOT
                && access.receiver() instanceof Variable
                && singleTarget(access.receiver(), Relation.REFERS_TO) instanceof Declarator receiver
                && objectClass(receiver, access) instanceof CppClass clazz) {
                final var matches = clazz.members().stream().filter(Declaration.class::isInstance)
                    .map(Declaration.class::cast).filter(decl -> !decl.isTypedef())
                    .flatMap(decl -> decl.declarators().stream())
                    .filter(decl -> decl.name().equals(access.name()) && !referenceDeclarator(graph, decl)
                        && !arrayDeclarator(graph, decl)).toList();
                return matches.size() == 1 ? new StorageLocation.Field(receiver, matches.getFirst()) : null;
            }
            return null;
        }

        Node singleTarget(final Node source, final Relation relation) {
            final var matches = targets(graph, source, relation);
            return matches.size() == 1 ? matches.getFirst() : null;
        }

        Node objectClass(final Declarator receiver, final Node use) {
            if (!isLocal(receiver) || !(singleTarget(receiver, Relation.HAS_TYPE) instanceof ComputedType type)
                || type.kind() != ComputedType.Kind.CLASS) {
                return null;
            }
            // One declaration occurrence represents one object only in the supported, non-loop case.
            for (Node scope = graph.parent(receiver).orElse(null); scope != callable && scope != null;
                 scope = graph.parent(scope).orElse(null)) {
                if (scope instanceof For) {
                    return null;
                }
            }
            return ClassNameIndex.visibleDefinition(graph, type, use).orElse(null);
        }

        private void initializeFields(final Declarator receiver, final Map<StorageLocation, Set<Node>> out) {
            if (receiver.initializer().isPresent() || !(objectClass(receiver, receiver) instanceof CppClass clazz)) {
                return;
            }
            final var constructors = clazz.members().stream().filter(Constructor.class::isInstance)
                .map(Constructor.class::cast).filter(ctor -> ctor.parameters().isEmpty()
                    || CallableClauseProof.possibleVoidAlias(graph, ctor.parameters())).toList();
            if (constructors.size() != 1 || constructors.getFirst().isVariadic()
                || !constructors.getFirst().parameters().isEmpty()
                || !constructors.getFirst().body().statements().isEmpty()) {
                return;
            }
            final var ctor = constructors.getFirst();
            // The initializer node belongs to the constructor; the destination key belongs to this receiver.
            for (final var init : ctor.initializers()) {
                if (init.arguments().size() == 1 && init.arguments().getFirst() instanceof IntegerLiteral
                    && singleTarget(init.identifier(), Relation.REFERS_TO) instanceof Declarator field
                    && graph.parent(field).flatMap(graph::parent).orElse(null) == clazz
                    && !referenceDeclarator(graph, field) && !arrayDeclarator(graph, field)) {
                    out.put(new StorageLocation.Field(receiver, field), Set.of(init));
                }
            }
        }

        boolean isLocal(final Node node) {
            if (!(node instanceof Parameter || node instanceof Declarator)) {
                return false;
            }
            if (unprovedFunctionDeclarator(graph, node)) {
                // Unproved function shapes or initializers cannot establish
                // scalar reaching definitions. Proved pointer objects and
                // adjusted pointer parameters are actual local storage.
                return false;
            }
            if (node instanceof Parameter parameter && unprovedParameterStorage(graph, parameter)) return false;
            if (node instanceof Declarator && (referenceDeclarator(graph, node) || arrayDeclarator(graph, node) || !(graph.parent(node).orElse(null) instanceof Declaration group)
                || group.isTypedef())) {
                return false;
            }
            for (Node parent = graph.parent(node).orElse(null); parent != null;
                 parent = graph.parent(parent).orElse(null)) {
                if (parent == callable) {
                    return true;
                }
                // A member declaration or a different callable is not this callable's local storage.
                if (parent instanceof Function || parent instanceof Constructor || parent instanceof CppClass
                    || parent instanceof FunctionSuffix suffix
                        && !(callable instanceof Function function && function.suffix().orElse(null) == suffix)
                        && !(callable instanceof Constructor ctor && ctor.suffix().orElse(null) == suffix)) {
                    return false; // A nested prototype is not this callable's local storage.
                }
            }
            return false;
        }

        ReachingDefinitions.State<StorageLocation, Node> transfer(
                final ReachingDefinitions<StorageLocation, Node> lattice, final Node point,
                final ReachingDefinitions.State<StorageLocation, Node> in) {
            final StorageLocation written = switch (point) {
                case Declarator decl -> isLocal(decl) ? new StorageLocation.Local(decl) : null;
                case Assignment assign -> constPointerTarget(graph, assign.left()) ? null : location(assign.left());
                case AdditionAssignment assign -> location(assign.left());
                case PreIncrement increment -> location(increment.operand());
                default -> null;
            };
            if (written == null) {
                return in;
            }
            final var after = new HashMap<>(in.definitions());
            if (unprovedFunctionPointerWrite(graph, point)) {
                // An unproved write cannot establish a new definition or
                // preserve a stale one across a potentially changed pointer.
                after.remove(written);
            } else if (point instanceof Declarator decl && decl.initializer().isEmpty()) {
                // Re-entering an uninitialized declaration starts a new lifetime, not a scalar definition.
                after.remove(written);
                initializeFields(decl, after);
            } else {
                after.put(written, Set.of(point));
            }
            return lattice.reachable(after);
        }
    }

    /**
     * An analysis-only overapproximation of unordered operand regions. Each operand can see the incoming
     * state and effects of other operands. A group may also retain incoming definitions on its normal
     * continuation even if an operand must write; no execution order is added to the graph.
     */
    private static final class OperandFlow {

        private final Graph graph;
        private final Map<Node, List<Node>> additions = new HashMap<>();
        private final Set<Node> noBypass = new HashSet<>();

        OperandFlow(final Graph graph, final Node entry) {
            this.graph = graph;
            final var work = new ArrayDeque<Node>();
            final var seen = new HashSet<Node>();
            work.add(entry);
            while (!work.isEmpty()) {
                final Node point = work.removeFirst();
                if (!seen.add(point)) {
                    continue;
                }
                work.addAll(CfgSuccessors.of(graph, point));
                if (point instanceof UnorderedEvaluation) {
                    final List<Node> all = targets(graph, point, Relation.CFG_EVALUATES);
                    final var continuation = CfgSuccessors.of(graph, point);
                    // An ordinary written subcall can itself start at its own default evaluation.
                    // Only the opaque defaults belonging to THIS group's call are excluded.
                    final List<Node> members = all.stream().filter(member ->
                        !(member instanceof DefaultEvaluation)
                            || !targets(graph, member, Relation.CFG_DEFAULT_CALL).equals(continuation)
                            || !CfgSuccessors.of(graph, member).isEmpty()).toList();
                    additions.computeIfAbsent(point, ignored -> new ArrayList<>()).addAll(members);
                    work.addAll(members);
                    if (all.size() != members.size() && members.size() == 1) {
                        // Opaque defaults have no modeled data effects. Preserve the old
                        // guaranteed written operand transfer without imposing a public CFG order.
                        noBypass.add(point);
                        connectMemberTails(members, CfgSuccessors.of(graph, point));
                    } else {
                        connectMemberTails(members, List.of(point));
                    }
                }
            }
        }

        private void connectMemberTails(final List<Node> members, final List<Node> continuations) {
            final var pending = new ArrayDeque<>(members);
            final var seen = new HashSet<Node>();
            while (!pending.isEmpty()) {
                final Node point = pending.removeFirst();
                if (!seen.add(point)) {
                    continue;
                }
                final List<Node> next = CfgSuccessors.of(graph, point);
                if (next.isEmpty()) {
                    // Returning effects to the group models unknown order without permuting the operands.
                    additions.computeIfAbsent(point, ignored -> new ArrayList<>()).addAll(continuations);
                } else {
                    pending.addAll(next);
                }
            }
        }

        List<Node> successors(final Node point) {
            final var extra = additions.get(point);
            final var next = noBypass.contains(point) ? List.<Node>of() : CfgSuccessors.of(graph, point);
            if (extra == null) {
                return next;
            }
            final var combined = new ArrayList<>(next);
            combined.addAll(extra);
            return combined;
        }
    }
}
