/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.graph;

import com.kniazkov.cpg.analysis.ClassNameIndex;
import com.kniazkov.cpg.analysis.AnonymousClassIdentity;
import com.kniazkov.cpg.analysis.MixedClassCallValidation;
import com.kniazkov.cpg.analysis.PendingInlineClassNames;
import com.kniazkov.cpg.analysis.PendingMemberTypedefNames;
import com.kniazkov.cpg.tree.Identifier;

import com.kniazkov.cpg.tree.ChildDescriptor;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.DeclarationEntity;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.StorageClass;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Call;
import com.kniazkov.cpg.tree.cpp.CppClass;
import com.kniazkov.cpg.tree.cpp.CppAnonymousClassSpecifier;
import com.kniazkov.cpg.tree.CvQualifiers;
import com.kniazkov.cpg.tree.FunctionTypeParameter;
import com.kniazkov.cpg.tree.Parameter;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Scope;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Property;
import com.kniazkov.cpg.tree.Properties;
import java.math.BigInteger;
import java.util.AbstractSet;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.EnumMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * An immutable code property graph.
 *
 * <p>A graph consists of a root node, a set of relations between nodes, and
 * extra properties attached to nodes. Relations are grouped by their source
 * node; the source is the key of the map and each {@link Edge} stores the
 * target node and the relation kind.</p>
 *
 * <p>Vertices and edge endpoints are matched by instance identity.</p>
 */
public final class Graph {

    private final Node root;
    private final TreeParentIndex parents;
    private final Map<Node, Set<Edge>> edges;
    private final Map<Node, Map<Relation, Set<Node>>> incoming;
    private final Map<Node, Map<Property<?>, Object>> properties;
    private final Set<Node> nodes;
    private final List<Identifier> identifierDeclarationClaims;
    private final PendingInlineClassNames pendingInlineNames;
    private final PendingMemberTypedefNames pendingMemberNames;
    // Immutable syntax inventory, lazily built only for readback of FOUND.
    private volatile MixedClassCallValidation mixedClassCallValidation;

    private Graph(
        final Node root,
        final Map<NodeKey, Set<Edge>> edges,
        final Map<NodeKey, ? extends Map<Property<?>, Object>> properties,
        final List<Node> preferredOrder
    ) {
        this.root = Objects.requireNonNull(root, "root");
        this.parents = new TreeParentIndex(root);

        // Defensive copy: each outgoing edge set becomes immutable.
        final Map<Node, Set<Edge>> edgeCopy = new IdentityHashMap<>();
        for (final var entry : edges.entrySet()) {
            edgeCopy.put(
                entry.getKey().node(),
                Collections.unmodifiableSet(new LinkedHashSet<>(entry.getValue()))
            );
        }
        this.edges = Collections.unmodifiableMap(edgeCopy);

        // Defensive copy: each property map becomes immutable.
        final Map<Node, Map<Property<?>, Object>> propertyCopy = new IdentityHashMap<>();
        for (final var entry : properties.entrySet()) {
            propertyCopy.put(
                entry.getKey().node(),
                Collections.unmodifiableMap(new LinkedHashMap<>(entry.getValue()))
            );
        }
        this.properties = Collections.unmodifiableMap(propertyCopy);

        this.incoming = new IdentityHashMap<>();
        for (final var outgoing : this.edges.entrySet()) {
            for (final Edge edge : outgoing.getValue()) {
                incoming.computeIfAbsent(edge.node(), ignored -> new EnumMap<>(Relation.class))
                    .computeIfAbsent(edge.relation(), ignored -> identitySet())
                    .add(outgoing.getKey());
            }
        }
        incoming.values().forEach(kinds -> kinds.replaceAll(
            (kind, sources) -> Collections.unmodifiableSet(sources)
        ));

        final Set<Node> vertices = identitySet();
        final List<Node> ordered = new ArrayList<>();
        final List<Declaration> inlineGroups = new ArrayList<>();
        final List<Declaration> markedMembers = new ArrayList<>();
        final Deque<Node> pending = new ArrayDeque<>();
        pending.add(root);
        pending.addAll(this.edges.keySet());
        pending.addAll(this.incoming.keySet());
        pending.addAll(this.properties.keySet());
        while (!pending.isEmpty()) {
            final Node node = pending.removeFirst();
            if (vertices.add(node)) {
                ordered.add(node);
                if (node instanceof Declaration group) {
                    if (group.namedClassSpecifier().isPresent()) inlineGroups.add(group);
                    if (group.memberElaboratedTypedefKey().isPresent()) markedMembers.add(group);
                }
                for (final ChildDescriptor descriptor : node.type().children()) {
                    pending.addAll(node.children(descriptor.tag()));
                }
            }
        }
        final List<Node> iterationOrder = orderVertices(ordered, vertices, preferredOrder);
        // A raw claim is not a proved declaration. Index only the existing
        // edge/property candidates so ordinary graphs have a constant-time
        // empty fast path for replay and readback.
        final Set<Node> claims = identitySet();
        this.properties.forEach((node, values) -> {
            if (node instanceof Identifier && (values.containsKey(Properties.DECLARATION_KIND)
                || values.containsKey(Properties.DECLARATION_ORDER))) claims.add(node);
        });
        this.incoming.forEach((node, relations) -> {
            if (node instanceof Identifier && relations.containsKey(Relation.DECLARES)) claims.add(node);
        });
        this.identifierDeclarationClaims = claims.isEmpty() ? List.of() : iterationOrder.stream()
            .filter(claims::contains).map(Identifier.class::cast).toList();
        this.pendingInlineNames = new PendingInlineClassNames(this,inlineGroups);
        this.pendingMemberNames = new PendingMemberTypedefNames(this,markedMembers);
        this.nodes = Collections.unmodifiableSet(new AbstractSet<>() {
            @Override
            public Iterator<Node> iterator() {
                return iterationOrder.iterator();
            }

            @Override
            public int size() {
                return iterationOrder.size();
            }

            @Override
            public boolean contains(final Object node) {
                return vertices.contains(node);
            }
        });
    }

    private static List<Node> orderVertices(
        final List<Node> vertices, final Set<Node> membership, final List<Node> preferredOrder
    ) {
        if (preferredOrder.isEmpty()) {
            return vertices;
        }
        final Set<Node> remaining = identitySet();
        remaining.addAll(membership);
        final List<Node> result = new ArrayList<>(vertices.size());
        for (final Node node : preferredOrder) {
            if (remaining.remove(node)) {
                result.add(node);
            }
        }
        for (final Node node : vertices) {
            if (remaining.remove(node)) {
                result.add(node);
            }
        }
        return result;
    }

    private static Set<Node> identitySet() {
        return Collections.newSetFromMap(new IdentityHashMap<>());
    }

    /**
     * Creates a builder for a graph.
     *
     * @return a new builder
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * Returns the root node.
     *
     * @return the root node
     */
    public Node root() {
        return root;
    }

    /**
     * Returns the structural parent of a node in the tree rooted at {@link #root()}.
     * Semantic edges do not participate in this lookup.
     *
     * @param node the node to look up by instance identity
     * @return the parent, or empty for the root or a node outside the tree
     */
    public Optional<Node> parent(final Node node) {
        return parents.parent(Objects.requireNonNull(node, "node"));
    }

    /**
     * Returns the effective cv-qualification of a computed type in this graph.
     * Array qualification is that of its element, recursively through array
     * layers only. The first non-array type contributes its own qualifier set;
     * in particular, a pointer's pointee does not determine the pointer's cv.
     * Missing, ambiguous or cyclic element edges yield no conclusion.
     *
     * @param type the computed type belonging to this graph
     * @return the effective set, or empty if the element chain is not established
     */
    public Optional<CvQualifiers> effectiveCvQualifiers(final ComputedType type) {
        Objects.requireNonNull(type, "type");
        if (!nodes.contains(type)) {
            return Optional.empty();
        }
        final Set<Node> seen = identitySet();
        ComputedType current = type;
        while (current.kind() == ComputedType.Kind.ARRAY) {
            if (!seen.add(current)) {
                return Optional.empty();
            }
            ComputedType element = null;
            for (final Edge edge : edges(current)) {
                if (edge.relation() == Relation.TYPE_ELEMENT) {
                    if (element != null || !(edge.node() instanceof ComputedType item)) {
                        return Optional.empty();
                    }
                    element = item;
                }
            }
            if (element == null || element.kind() == ComputedType.Kind.VOID
                || element.kind() == ComputedType.Kind.REFERENCE
                || element.kind() == ComputedType.Kind.ARRAY && element.arrayBound().isEmpty()) {
                return Optional.empty();
            }
            current = element;
        }
        return Optional.of(current.qualifiers());
    }

    /**
     * The parameter's proved type before mandatory array/function adjustment.
     * If it was not adjusted, the actual HAS_TYPE already describes the written
     * type. Historical graphs without a written-type edge retain that behavior.
     */
    public Optional<ComputedType> parameterWrittenType(final Parameter parameter) {
        if (!nodes.contains(Objects.requireNonNull(parameter))) return Optional.empty();
        final var actual = uniqueComputedTarget(parameter, Relation.HAS_TYPE);
        if (edges(parameter).stream().noneMatch(edge -> edge.relation() == Relation.HAS_WRITTEN_TYPE)) return actual;
        // Validate the explicit distinction in an imported graph rather than
        // treating an arbitrary detached written type as a proved adjustment.
        final var pointer = actual.orElse(null);
        final var written = uniqueComputedTarget(parameter, Relation.HAS_WRITTEN_TYPE).orElse(null);
        if (pointer == null || pointer.kind() != ComputedType.Kind.POINTER || written == null) return Optional.empty();
        final var expected = switch (written.kind()) {
            case ARRAY -> uniqueComputedTarget(written, Relation.TYPE_ELEMENT).orElse(null);
            case FUNCTION -> functionSignature(written).isPresent() ? written : null;
            default -> null;
        };
        return expected != null && uniqueComputedTarget(pointer, Relation.TYPE_ELEMENT).orElse(null) == expected
            ? Optional.of(written) : Optional.empty();
    }

    /**
     * Returns the complete function type of a proved callable occurrence.
     * The historical HAS_TYPE relation of a Function is still its result,
     * never the functional type itself. Incomplete or conflicting edges do
     * not constitute a function type.
     */
    public Optional<ComputedType> functionType(final Node occurrence) {
        if (!nodes.contains(Objects.requireNonNull(occurrence))
            || property(occurrence, Properties.INVALID_FUNCTION_TYPE).orElse(false)) return Optional.empty();
        final var result = uniqueComputedTarget(occurrence, Relation.HAS_TYPE).orElse(null);
        return uniqueComputedTarget(occurrence, Relation.HAS_FUNCTION_TYPE)
            .filter(type -> functionSignature(type).filter(signature -> signature.result() == result).isPresent());
    }

    /**
     * Reads a function's result and parameter types by position rather than
     * relying on unordered, identity-deduplicated graph edges. Malformed
     * or incomplete JSON facts therefore cannot masquerade as an empty list.
     */
    public Optional<FunctionSignature> functionSignature(final ComputedType type) {
        if (!nodes.contains(Objects.requireNonNull(type)) || type.kind() != ComputedType.Kind.FUNCTION) {
            return Optional.empty();
        }
        final var result = uniqueComputedTarget(type, Relation.TYPE_RESULT).orElse(null);
        if (result == null || result.kind() == ComputedType.Kind.FUNCTION || result.kind() == ComputedType.Kind.ARRAY
            || !validReferenceComponent(result)) {
            return Optional.empty();
        }
        final var slots = new ArrayList<FunctionTypeParameter>();
        for (final Edge edge : edges(type)) {
            if (edge.relation() != Relation.TYPE_PARAMETER) continue;
            if (!(edge.node() instanceof FunctionTypeParameter slot)) return Optional.empty();
            slots.add(slot);
        }
        // Check the count before allocating the result; an arbitrary count in
        // imported JSON must not determine allocation size.
        if (type.functionParameterCount().orElse(-1) != slots.size()) return Optional.empty();
        slots.sort(java.util.Comparator.comparingInt(FunctionTypeParameter::position));
        final var parameters = new ArrayList<ComputedType>(slots.size());
        for (int position = 0; position < slots.size(); position++) {
            final var slot = slots.get(position);
            if (slot.position() != position
                || incoming(slot, Relation.TYPE_PARAMETER).size() != 1) return Optional.empty();
            final var parameter = uniqueComputedTarget(slot, Relation.TYPE_ELEMENT).orElse(null);
            if (parameter == null || parameter.kind() == ComputedType.Kind.VOID
                || parameter.kind() == ComputedType.Kind.FUNCTION || parameter.kind() == ComputedType.Kind.ARRAY
                || !validReferenceComponent(parameter)) {
                return Optional.empty();
            }
            parameters.add(parameter);
        }
        return Optional.of(new FunctionSignature(result, parameters));
    }

    /** A reference component needs one genuine referent, not just a reference kind label. */
    private boolean validReferenceComponent(final ComputedType type) {
        if (type.kind() != ComputedType.Kind.REFERENCE) return true;
        final var element = uniqueComputedTarget(type, Relation.TYPE_ELEMENT).orElse(null);
        return element != null && element.kind() != ComputedType.Kind.VOID
            && element.kind() != ComputedType.Kind.REFERENCE;
    }

    private Optional<ComputedType> uniqueComputedTarget(final Node source, final Relation relation) {
        ComputedType result = null;
        for (final var edge : edges(source)) {
            if (edge.relation() != relation) continue;
            if (result != null || !(edge.node() instanceof ComputedType target)) return Optional.empty();
            result = target;
        }
        return Optional.ofNullable(result);
    }

    /** Whether any persisted default-availability facts (even malformed ones) exist for this occurrence. */
    public boolean hasDefaultArgumentFacts(final Function function) {
        return property(function, Properties.DEFAULT_ARGUMENT_STATUS).isPresent()
            || property(function, Properties.DEFAULT_ARGUMENT_COUNT).isPresent()
            || edges(function).stream().anyMatch(edge -> edge.relation() == Relation.AVAILABLE_DEFAULT);
    }

    /**
     * Projects persisted availability in signature-slot order. Absent or
     * inconsistent facts are not an explicitly UNPROVEN result, and a
     * COMPLETE result may legitimately have no available defaults.
     * Neither the original expression nor the graph is modified.
     */
    public Optional<DefaultArguments> defaultArguments(final Function function) {
        return DefaultArgumentProjection.read(this, function);
    }

    /** Whether any persisted effective-argument facts, even malformed ones, exist. */
    public boolean hasEffectiveArgumentFacts(final Call call) {
        return property(call, Properties.EFFECTIVE_ARGUMENT_STATUS).isPresent()
            || property(call, Properties.EFFECTIVE_ARGUMENT_COUNT).isPresent()
            || edges(call).stream().anyMatch(edge -> edge.relation() == Relation.EFFECTIVE_TARGET
                || edge.relation() == Relation.HAS_DEFAULT_APPLICATION);
    }

    /** Reads an ordered effective argument proof without modifying syntax or executing anything. */
    public Optional<EffectiveArguments> effectiveArguments(final Call call) {
        return EffectiveArgumentProjection.read(this, call);
    }

    /**
     * Plans positional arguments from persisted lexical/type evidence without
     * publishing new application facts. A language analysis may additionally
     * reconfirm its lexical and conversion semantics before using the plan.
     */
    public EffectiveArgumentPlan planEffectiveArguments(final NamedCall call,
        final java.util.function.Function<com.kniazkov.cpg.tree.Expression, ComputedType> typed) {
        return EffectiveArgumentProjection.prepare(this, call, typed);
    }

    /** Whether any facts of the ordinary called-name lookup product are present. */
    public boolean hasCallLookupFacts(final NamedCall call) {
        return property(call, Properties.CALL_LOOKUP_STATUS).isPresent()
            || property(call, Properties.CALL_CANDIDATE_COUNT).isPresent()
            || edges(call).stream().anyMatch(edge -> edge.relation() == Relation.CALL_CANDIDATE
                || edge.relation() == Relation.CALL_LOOKUP_SCOPE);
    }

    /**
     * Projects persisted lookup facts without choosing a function or inferring
     * an argument conversion. Empty means absent or inconsistent data, not
     * the successfully computed NOT_FOUND status.
     */
    public Optional<CallLookupResult> callLookup(final NamedCall call) {
        Objects.requireNonNull(call);
        if (!treeNodes().contains(call)) return Optional.empty();
        final var value = property(call, Properties.CALL_LOOKUP_STATUS).orElse(null);
        final var count = property(call, Properties.CALL_CANDIDATE_COUNT).orElse(null);
        if (value == null || count == null || count < 0) return Optional.empty();
        final CallLookupResult.Status status;
        try {
            status = CallLookupResult.Status.valueOf(value);
        } catch (final IllegalArgumentException invalid) {
            return Optional.empty();
        }
        final var scopeEdges = edges(call).stream().filter(edge -> edge.relation() == Relation.CALL_LOOKUP_SCOPE).toList();
        if (scopeEdges.size() > 1 || !scopeEdges.isEmpty() && !(scopeEdges.getFirst().node() instanceof Scope)) return Optional.empty();
        final Scope chosen = scopeEdges.isEmpty() ? null : (Scope) scopeEdges.getFirst().node();
        if (chosen != null && !enclosingCallScope(call, chosen)) return Optional.empty();
        final var candidates = new ArrayList<Function>();
        for (final Edge edge : edges(call)) {
            if (edge.relation() != Relation.CALL_CANDIDATE) continue;
            if (!(edge.node() instanceof Function function) || !treeNodes().contains(function)
                || !function.name().equals(call.name()) || chosen == null
                || incoming(function, Relation.DECLARES).size() != 1
                || !incoming(function, Relation.DECLARES).contains(chosen)
                || callVisibility(function, call, chosen) != CallVisibility.VISIBLE) return Optional.empty();
            candidates.add(function);
        }
        if (candidates.size() != count || (status == CallLookupResult.Status.FOUND) != !candidates.isEmpty()
            || (status == CallLookupResult.Status.FOUND || status == CallLookupResult.Status.HIDDEN) && chosen == null
            || status == CallLookupResult.Status.NOT_FOUND && chosen != null) return Optional.empty();
        if (status == CallLookupResult.Status.FOUND && !completeCallCandidates(call, chosen, candidates)) {
            return Optional.empty();
        }
        return Optional.of(new CallLookupResult(status, Optional.ofNullable(chosen),
            CallLookupResult.orderedOccurrences(this, candidates)));
    }

    private boolean enclosingCallScope(final NamedCall call, final Scope chosen) {
        final Set<Node> seen = identitySet();
        // A malformed imported parent chain cannot prove that the selected
        // scope belongs to the actual lexical path of this call occurrence.
        try {
            for (Scope current = scope(call).orElse(null); current != null && seen.add(current);
                 current = uniqueEntityTarget(current, Relation.PARENT_SCOPE, Scope.class).orElse(null)) {
                if (current == chosen) return true;
            }
        } catch (final IllegalStateException invalid) {
            return false;
        }
        return false;
    }

    private MixedClassCallValidation mixedClassCallValidation() {
        var validation=mixedClassCallValidation;
        if (validation==null) {
            synchronized (this) {
                validation=mixedClassCallValidation;
                if (validation==null) {
                    validation=new MixedClassCallValidation(this);
                    mixedClassCallValidation=validation;
                }
            }
        }
        return validation;
    }

    private boolean completeCallCandidates(final NamedCall call, final Scope chosen, final List<Function> candidates) {
        if (pendingInlineNames.blocksThrough(call,chosen,call.name()) || pendingMemberNames.blocksThrough(call,chosen,call.name())) return false;
        final var mixed=mixedClassCallValidation().validate(call,chosen,candidates);
        if (mixed.isPresent()) return mixed.orElseThrow();
        // Count detects missing edges; a structural cross-check also prevents
        // a self-consistent but partial imported bucket, or an imported
        // outer-scope result that ignored a closer declared name.
        final Set<Node> seen = identitySet();
        for (Scope current = scope(call).orElse(null); current != null && seen.add(current);
             current = uniqueEntityTarget(current, Relation.PARENT_SCOPE, Scope.class).orElse(null)) {
            if (ClassNameIndex.blocksImportedClaim(this, current, call.name(), call)) return false;
            for (final var edge : edges(current)) {
                if (edge.relation() != Relation.DECLARES
                    || edge.node().property(Properties.NAME).filter(call.name()::equals).isEmpty()) continue;
                // A malformed prior claim was rejected by the scope guard above.
                // Clearly later malformed claims do not become candidates.
                if (edge.node() instanceof Identifier name && !ClassNameIndex.verifiedIntroducedOccurrence(this, name)) continue;
                final var visibility = callVisibility(edge.node(), call, current);
                if (visibility == CallVisibility.LATER) continue;
                if (visibility != CallVisibility.VISIBLE || current != chosen
                    || !(edge.node() instanceof Function function)
                    || candidates.stream().noneMatch(candidate -> candidate == function)) return false;
            }
            if (current == chosen) return true;
        }
        return false;
    }

    private enum CallVisibility { VISIBLE, LATER, UNKNOWN }

    private CallVisibility callVisibility(final Node declaration, final NamedCall call, final Scope scope) {
        // Complete-class lookup has its original distinct visibility rule.
        if (incoming(scope, Relation.HAS_SCOPE).stream().anyMatch(CppClass.class::isInstance)) return CallVisibility.VISIBLE;
        if (translationUnit(declaration) != translationUnit(call)) return CallVisibility.UNKNOWN;
        final var boundary = property(declaration, Properties.DECLARATION_ORDER);
        final var ordinal = property(call, Properties.TOKEN_ORDINAL);
        if (boundary.isPresent() || ordinal.isPresent() || property(declaration, Properties.TOKEN_ORDINAL).isPresent()) {
            if (boundary.isEmpty() || ordinal.isEmpty() || translationUnit(call) == null) return CallVisibility.UNKNOWN;
            return boundary.orElseThrow() <= ordinal.orElseThrow() ? CallVisibility.VISIBLE : CallVisibility.LATER;
        }
        // Legacy snapshots use the physical point only when a proof was
        // already published. Metadata fragments after JSON need not share an
        // identical Source instance, so retain the persisted proof's range.
        final var point = property(declaration, Properties.DECLARATION_OFFSET);
        final var written = declaration.fragment().orElse(null);
        final var use = call.fragment().orElse(null);
        if (point.isEmpty() || written == null || use == null || !written.source().name().equals(use.source().name())) {
            return CallVisibility.UNKNOWN;
        }
        return point.orElseThrow() <= use.begin().offset() ? CallVisibility.VISIBLE : CallVisibility.LATER;
    }

    private TranslationUnit translationUnit(final Node node) {
        for (Node current = node; current != null; current = parent(current).orElse(null)) {
            if (current instanceof TranslationUnit unit) return unit;
        }
        return null;
    }

    /** The same-region entity of an actual declaration occurrence, if its membership is proved. */
    public Optional<DeclarationEntity> declarationEntity(final Node occurrence) {
        if (!treeNodes().contains(Objects.requireNonNull(occurrence))) return Optional.empty();
        return uniqueEntityTarget(occurrence, Relation.HAS_ENTITY, DeclarationEntity.class)
            .filter(entity -> entityOccurrences(entity).stream().anyMatch(node -> node == occurrence));
    }

    /**
     * Reads the supported ordinary object declaration type without inferring
     * linkage, completing an array, or interpreting an unknown function alias.
     * The role and structural owner are independent proof requirements.
     */
    public Optional<ComputedType> ordinaryObjectDeclarationType(final Declarator occurrence) {
        if (!(parent(occurrence).orElse(null) instanceof Declaration group)
            || !(parent(group).orElse(null) instanceof TranslationUnit unit)
            || !unit.declarationSequenceKnown() || group.isTypedef()
            || group.storageClass().filter(storage -> storage != StorageClass.EXTERN).isPresent()) return Optional.empty();
        final var expected = group.storageClass().orElse(null) == StorageClass.EXTERN && occurrence.initializer().isEmpty()
            ? DeclarationKind.DECLARATION_ONLY : DeclarationKind.DEFINITION;
        if (declarationKind(occurrence).orElse(null) != expected) return Optional.empty();
        final var type = uniqueComputedTarget(occurrence, Relation.HAS_TYPE).orElse(null);
        if (type == null || effectiveCvQualifiers(type).map(CvQualifiers::isConst).orElse(true)) return Optional.empty();
        return ordinaryObjectShape(type) ? Optional.of(type) : Optional.empty();
    }

    /**
     * Proves an outer array-bound refinement for direct ordinary object declarations.
     * The effective entity type is a real written member type, not a replacement
     * for any occurrence's original type.
     */
    public Optional<ArrayCompletion> ordinaryArrayCompletion(final List<Declarator> occurrences) {
        return ArrayCompletionProof.prove(this, occurrences);
    }

    /** An exact compatible completion, or exact conflicting declarations (never both). */
    public record ArrayCompletion(ComputedType type, List<Declarator> conflicts) {
        public ArrayCompletion {
            conflicts = List.copyOf(conflicts);
        }
    }

    Optional<ComputedType> completionArrayType(final Declarator occurrence) {
        if (!(parent(occurrence).orElse(null) instanceof Declaration group)
            || !(parent(group).orElse(null) instanceof TranslationUnit unit)
            || !unit.declarationSequenceKnown() || group.isTypedef()
            || group.storageClass().filter(storage -> storage != StorageClass.EXTERN).isPresent()) return Optional.empty();
        final var expected = group.storageClass().orElse(null) == StorageClass.EXTERN && occurrence.initializer().isEmpty()
            ? DeclarationKind.DECLARATION_ONLY : DeclarationKind.DEFINITION;
        if (declarationKind(occurrence).orElse(null) != expected) return Optional.empty();
        final var type = uniqueComputedTarget(occurrence, Relation.HAS_TYPE).orElse(null);
        if (type == null || type.kind() != ComputedType.Kind.ARRAY
            || type.arrayBound().isEmpty() && expected != DeclarationKind.DECLARATION_ONLY
            || effectiveCvQualifiers(type).map(CvQualifiers::isConst).orElse(true)) return Optional.empty();
        final var element = uniqueComputedTarget(type, Relation.TYPE_ELEMENT).orElse(null);
        return element != null && element.kind() != ComputedType.Kind.VOID
            && ordinaryObjectShape(element) ? Optional.of(type) : Optional.empty();
    }

    private boolean ordinaryObjectShape(final ComputedType type) {
        // A pointer may point at void, but an ordinary object or array element
        // cannot be void. Unknown array bounds, class/reference/function shapes
        // and cyclic or missing element edges do not prove this restricted identity.
        final Set<Node> seen = identitySet();
        boolean afterPointer = false;
        for (ComputedType current = type; seen.add(current); ) {
            switch (current.kind()) {
                case CLASS, REFERENCE, FUNCTION -> { return false; }
                case VOID -> { return afterPointer; }
                case ARRAY, POINTER -> {
                    if (current.kind() == ComputedType.Kind.ARRAY && current.arrayBound().isEmpty()) return false;
                    afterPointer = current.kind() == ComputedType.Kind.POINTER;
                    current = uniqueComputedTarget(current, Relation.TYPE_ELEMENT).orElse(null);
                    if (current == null) return false;
                }
                default -> { return true; }
            }
        }
        return false;
    }

    /** Distinguishes actual shape conflicts from duplicate noncanonical imported type vertices. */
    public boolean differentOrdinaryObjectTypes(final ComputedType first, final ComputedType second) {
        if (!ordinaryObjectShape(first) || !ordinaryObjectShape(second)) return false;
        ComputedType left = first;
        ComputedType right = second;
        while (left != right) {
            if (left.kind() != right.kind() || left.qualifiers() != right.qualifiers()
                || !left.arrayBound().equals(right.arrayBound())) return true;
            if (left.kind() != ComputedType.Kind.ARRAY && left.kind() != ComputedType.Kind.POINTER) return false;
            left = uniqueComputedTarget(left, Relation.TYPE_ELEMENT).orElseThrow();
            right = uniqueComputedTarget(right, Relation.TYPE_ELEMENT).orElseThrow();
        }
        return false;
    }

    /** Returns the declaration scope of the detached entity, not the function's own scope. */
    public Optional<Scope> entityScope(final DeclarationEntity entity) {
        return detachedEntity(entity) ? uniqueEntityTarget(entity, Relation.ENTITY_SCOPE, Scope.class) : Optional.empty();
    }

    /** Returns the entity's canonical type, conventionally a full signature for a function. */
    public Optional<ComputedType> entityType(final DeclarationEntity entity) {
        return detachedEntity(entity) ? uniqueComputedTarget(entity, Relation.ENTITY_TYPE) : Optional.empty();
    }

    /**
     * Returns the distinct written occurrences in preprocessed declaration order.
     * Reject conflicting imported memberships rather than projecting a partial
     * group as a complete entity.
     */
    public List<Node> entityOccurrences(final DeclarationEntity entity) {
        final var scope = entityScope(entity).orElse(null);
        final var type = entityType(entity).orElse(null);
        if (scope == null || type == null) return List.of();
        final var owners = incoming(scope, Relation.HAS_SCOPE);
        if (owners.size() != 1 || !(owners.iterator().next() instanceof TranslationUnit unit)
            || !unit.declarationSequenceKnown()) return List.of();
        final var ordinals = new java.util.HashSet<Integer>();
        final var result = new ArrayList<Node>();
        for (final Node occurrence : incoming(entity, Relation.HAS_ENTITY)) {
            final Node structuralOwner = parent(occurrence).orElse(null);
            if ((entity.kind() == DeclarationEntity.Kind.FUNCTION ? structuralOwner != unit
                : !(structuralOwner instanceof Declaration) || parent(structuralOwner).orElse(null) != unit)
                || uniqueEntityTarget(occurrence, Relation.HAS_ENTITY, DeclarationEntity.class).orElse(null) != entity
                || incoming(occurrence, Relation.DECLARES).size() != 1
                || !incoming(occurrence, Relation.DECLARES).contains(scope)) return List.of();
            final Integer ordinal = occurrence.property(Properties.TOKEN_ORDINAL).orElse(null);
            if (ordinal == null || !ordinals.add(ordinal)
                || !occurrence.property(Properties.NAME).filter(entity.name()::equals).isPresent()) return List.of();
            final var role = declarationKind(occurrence).orElse(null);
            if (role != DeclarationKind.DECLARATION_ONLY && role != DeclarationKind.DEFINITION) return List.of();
            if (entity.kind() == DeclarationEntity.Kind.FUNCTION
                && (!(occurrence instanceof Function function)
                    || role != (function.bodyOptional().isPresent() ? DeclarationKind.DEFINITION : DeclarationKind.DECLARATION_ONLY)
                    || functionType(function).orElse(null) != type)) return List.of();
            if (entity.kind() == DeclarationEntity.Kind.OBJECT && !(occurrence instanceof Declarator)) return List.of();
            result.add(occurrence);
        }
        if (entity.kind() == DeclarationEntity.Kind.OBJECT && result.size() < 2) return List.of();
        result.sort(java.util.Comparator.comparingInt(node -> node.property(Properties.TOKEN_ORDINAL).orElseThrow()));
        if (entity.kind() == DeclarationEntity.Kind.OBJECT) {
            final var objects = result.stream().map(Declarator.class::cast).toList();
            // A truncated imported array membership cannot hide another
            // written occurrence, including a prior unknown-bound declaration.
            if (type.kind() == ComputedType.Kind.ARRAY
                && !ArrayCompletionProof.bucket(unit, entity.name()).equals(objects)) return List.of();
            if (objects.stream().anyMatch(item -> ordinaryObjectDeclarationType(item).orElse(null) != type)
                && ordinaryArrayCompletion(objects).filter(proof -> proof.type() == type
                    && proof.conflicts().isEmpty()).isEmpty()) return List.of();
        }
        return List.copyOf(result);
    }

    /** Returns a definition only if the published entity contains exactly one proved definition. */
    public Optional<Node> entityDefinition(final DeclarationEntity entity) {
        final var definitions = entityOccurrences(entity).stream()
            .filter(node -> declarationKind(node).orElse(null) == DeclarationKind.DEFINITION).toList();
        if (definitions.size() != 1) return Optional.empty();
        return uniqueEntityTarget(entity, Relation.ENTITY_DEFINITION, Node.class)
            .filter(node -> node == definitions.getFirst());
    }

    private boolean detachedEntity(final DeclarationEntity entity) {
        return nodes.contains(Objects.requireNonNull(entity)) && !treeNodes().contains(entity);
    }

    private <T extends Node> Optional<T> uniqueEntityTarget(final Node source, final Relation relation, final Class<T> kind) {
        T result = null;
        for (final Edge edge : edges(source)) {
            if (edge.relation() != relation) continue;
            if (result != null || !kind.isInstance(edge.node())) return Optional.empty();
            result = kind.cast(edge.node());
        }
        return Optional.ofNullable(result);
    }

    /**
     * Returns the closest computed scope of a syntax occurrence, starting at the node itself.
     * Empty when the node is detached or no scope pass has published an enclosing scope.
     */
    public Optional<Scope> scope(final Node node) {
        Objects.requireNonNull(node, "node");
        if (!treeNodes().contains(node)) {
            return Optional.empty();
        }
        for (Node current = node; current != null; current = parents.parent(current).orElse(null)) {
            Scope own = null;
            for (final Edge edge : edges(current)) {
                if (edge.relation() == Relation.HAS_SCOPE) {
                    if (own != null) {
                        throw new IllegalStateException("A syntax occurrence opens more than one lexical scope");
                    }
                    own = (Scope) edge.node();
                }
            }
            // Only syntax parents can change the effective scope of this occurrence.
            if (own != null) {
                return Optional.of(own);
            }
        }
        return Optional.empty();
    }

    /**
     * Returns the outgoing relations of a node.
     *
     * @param node the source node
     * @return an immutable set of edges, possibly empty
     */
    public Set<Edge> edges(final Node node) {
        final Set<Edge> result = edges.get(node);
        return result == null ? Collections.emptySet() : result;
    }

    /**
     * Returns the sources of incoming edges of the given kind.
     * Structural parent links are not edges.
     *
     * @param target the target node, matched by instance identity
     * @param relation the relation kind to match
     * @return an immutable set of source nodes, possibly empty
     */
    public Set<Node> incoming(final Node target, final Relation relation) {
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(relation, "relation");
        final Map<Relation, Set<Node>> kinds = incoming.get(target);
        return kinds == null ? Collections.emptySet()
            : kinds.getOrDefault(relation, Collections.emptySet());
    }

    /**
     * Reads an own property first, falling back to pass results.
     *
     * @param node the node
     * @param key the property key
     * @param <T> the value type
     * @return the typed value, or empty if absent
     */
    public <T> Optional<T> property(final Node node, final Property<T> key) {
        Objects.requireNonNull(node, "node");
        Objects.requireNonNull(key, "key");
        return node.property(key).or(() -> {
            final Map<Property<?>, Object> extra = properties.get(node);
            return extra == null ? Optional.empty()
                : Optional.ofNullable(key.valueType().cast(extra.get(key)));
        });
    }

    /** A still-deferred actual inline name may stop a later lookup, but cannot introduce a binding. */
    public boolean blocksDeferredInlineName(final Scope scope, final String name, final Node use) {
        return pendingInlineNames.blocks(scope,name,use) || pendingMemberNames.blocks(scope,name,use);
    }

    /** The independently verified canonical type of an actual unnamed class, if present. */
    public Optional<ComputedType> anonymousClassType(final CppAnonymousClassSpecifier specifier) {
        return AnonymousClassIdentity.verifiedType(this,Objects.requireNonNull(specifier));
    }

    /** The independently verified linkage-only typedef of an actual unnamed class, if present. */
    public Optional<Declarator> linkageTypedef(final CppAnonymousClassSpecifier specifier) {
        return AnonymousClassIdentity.linkageTypedef(this,Objects.requireNonNull(specifier));
    }

    /**
     * Returns the known spelling-based implementation reservation in this declaration context.
     * Absence means no observation; NOT_RESERVED_BY_SPELLING does not rule out library reservations.
     */
    public Optional<IdentifierReservation> identifierReservation(final Node node) {
        return property(node, com.kniazkov.cpg.tree.Properties.IDENTIFIER_RESERVATION).map(IdentifierReservation::valueOf);
    }

    /**
     * Returns the classification computed for this named occurrence, if known.
     * An absent result is not evidence that the occurrence is only a declaration.
     */
    public Optional<DeclarationKind> declarationKind(final Node node) {
        return property(node, com.kniazkov.cpg.tree.Properties.DECLARATION_KIND).map(DeclarationKind::valueOf);
    }

    /** Raw identifier declaration claims, including malformed imports; not semantic proof. */
    public List<Identifier> identifierDeclarationClaims() {
        return identifierDeclarationClaims;
    }

    /**
     * Returns the union of a node's own properties and pass results.
     *
     * @param node the node
     * @return an immutable map, possibly empty
     */
    public Map<Property<?>, Object> properties(final Node node) {
        final Map<Property<?>, Object> own = node.properties();
        final Map<Property<?>, Object> extra = properties.get(node);
        if (extra == null) {
            return own;
        }
        if (own.isEmpty()) {
            return extra;
        }
        final Map<Property<?>, Object> union = new LinkedHashMap<>(extra);
        union.putAll(own);
        return Collections.unmodifiableMap(union);
    }

    /**
     * Enumerates just the root and its structural descendants.
     *
     * @return an immutable, unordered set of nodes matched by identity
     */
    public Set<Node> treeNodes() {
        return parents.nodes();
    }

    /**
     * Enumerates all vertices: the tree, endpoints of edges, nodes with extra
     * properties, and structural descendants of detached vertices.
     * Each snapshot retains its iteration order.
     *
     * @return an immutable set of nodes matched by identity
     */
    public Set<Node> nodes() {
        return nodes;
    }

    /**
     * Returns a builder pre-filled with the current graph data.
     *
     * <p>The builder starts with the same root, relations, and properties, so
     * it can be used to derive a modified graph.</p>
     *
     * @return a builder initialized from this graph
     */
    public Builder edit() {
        final Builder builder = new Builder();
        builder.root = root;
        for (final Map.Entry<Node, Set<Edge>> entry : edges.entrySet()) {
            final Set<Edge> copy = ConcurrentHashMap.newKeySet(entry.getValue().size());
            copy.addAll(entry.getValue());
            builder.edges.put(new NodeKey(entry.getKey()), copy);
        }
        for (final var entry : properties.entrySet()) {
            builder.properties.put(new NodeKey(entry.getKey()), new ConcurrentHashMap<>(entry.getValue()));
        }
        return builder;
    }

    /**
     * Builds an immutable {@link Graph}.
     *
     * <p>Set the root before launching passes. Passes may add edges and properties
     * concurrently, including to the same node. Wait for all writes to finish
     * before creating a snapshot. Setting the root and creating a snapshot
     * are not part of the concurrent write phase.</p>
     */
    public static final class Builder {

        private Node root;
        private final ConcurrentMap<NodeKey, Set<Edge>> edges = new ConcurrentHashMap<>();
        private final ConcurrentMap<NodeKey, ConcurrentMap<Property<?>, Object>> properties =
            new ConcurrentHashMap<>();

        private Builder() {
        }

        /**
         * Sets the root node.
         *
         * @param root the root node
         * @return this builder
         */
        public Builder setRoot(final Node root) {
            this.root = Objects.requireNonNull(root, "root");
            return this;
        }

        /**
         * Adds an outgoing relation from a source node. Exact duplicates are ignored.
         *
         * @param source the source node
         * @param edge   the relation
         * @return this builder
         */
        public Builder addEdge(final Node source, final Edge edge) {
            Objects.requireNonNull(source, "source");
            Objects.requireNonNull(edge, "edge");
            edges.computeIfAbsent(new NodeKey(source), ignored -> ConcurrentHashMap.newKeySet()).add(edge);
            return this;
        }

        /**
         * Adds an outgoing relation from a source node to a target node.
         *
         * @param source   the source node
         * @param target   the target node
         * @param relation the relation kind
         * @return this builder
         */
        public Builder addEdge(final Node source, final Node target, final Relation relation) {
            return addEdge(source, new Edge(target, relation));
        }

        /**
         * Attaches a pass result to a node. Results can be written concurrently.
         * Repeating an equal value is allowed; a different value never replaces it.
         * Values must be immutable scalars: String, Boolean, Integer, Long or BigInteger.
         *
         * @param node the node
         * @param key the property key
         * @param value the non-null property value
         * @param <T> the value type
         * @return this builder
         * @throws IllegalArgumentException if the key is owned by the node type or
         *         the value has the wrong type or is not a supported immutable scalar
         * @throws IllegalStateException if the name or value conflicts with an existing entry
         */
        public <T> Builder addProperty(final Node node, final Property<T> key, final T value) {
            Objects.requireNonNull(node, "node");
            Objects.requireNonNull(key, "key");
            Objects.requireNonNull(value, "value");
            if (key.equals(Properties.MEMBER_ELABORATED_TYPEDEF_KEY)) {
                throw new IllegalArgumentException("A member elaborated typedef key belongs only to written syntax");
            }
            if (node instanceof CppAnonymousClassSpecifier && (key.equals(Properties.NAME)
                || key.equals(Properties.TYPE_NAME) || key.equals(Properties.ELABORATED_CLASS_KEY))
                || node instanceof Declaration declaration && declaration.inlineClassSpecifier().isPresent()
                    && (key.equals(Properties.NAME) || declaration.namedClassSpecifier().isPresent()
                        && (key.equals(Properties.TYPE_NAME) || key.equals(Properties.ELABORATED_CLASS_KEY)))) {
                throw new IllegalArgumentException("An unnamed class-specifier cannot acquire a name property");
            }
            if (node.type().properties().stream().anyMatch(own -> own.name().equals(key.name()))) {
                throw new IllegalArgumentException("property belongs to the node type: " + key.name());
            }
            if (!key.valueType().equals(value.getClass())
                || !(value instanceof String || value instanceof Boolean
                    || value instanceof Integer || value instanceof Long || value instanceof BigInteger)) {
                throw new IllegalArgumentException("unsupported property value: " + key.name());
            }
            PropertyRegistry.instance().register(key);
            final Object previous = properties
                .computeIfAbsent(new NodeKey(node), ignored -> new ConcurrentHashMap<>())
                .putIfAbsent(key, value);
            if (previous != null && !previous.equals(value)) {
                throw new IllegalStateException("conflicting values for property: " + key.name());
            }
            return this;
        }

        /**
         * Tells whether the builder can produce a graph.
         *
         * @return {@code true} if the root node has been set
         */
        public boolean valid() {
            return root != null;
        }

        /**
         * Creates an immutable graph after the passes have finished writing their results.
         *
         * @return the graph
         * @throws IllegalStateException if the builder is not in a valid state
         * @throws IllegalArgumentException if the root tree contains a cycle or repeated node
         */
        public Graph create() {
            return create(Collections.emptyList());
        }

        /**
         * Creates an immutable graph with a preferred vertex iteration order.
         * The preference matches vertices by identity and does not change membership.
         * Unknown vertices and repeated entries are ignored; unlisted vertices follow
         * in their default order.
         *
         * @param preferredOrder the vertices to enumerate first
         * @return the graph
         * @throws IllegalStateException if the builder has no root
         * @throws IllegalArgumentException if the root tree contains a cycle or repeated node
         */
        public Graph create(final List<Node> preferredOrder) {
            Objects.requireNonNull(preferredOrder, "preferredOrder");
            if (!valid()) {
                throw new IllegalStateException("Graph requires a root node");
            }
            return new Graph(root, edges, properties, preferredOrder);
        }
    }

    /**
     * Preserves identity semantics in builder maps that do not support identity keys directly.
     */
    private record NodeKey(Node node) {

        @Override
        public boolean equals(final Object other) {
            return other instanceof NodeKey key && node == key.node;
        }

        @Override
        public int hashCode() {
            return System.identityHashCode(node);
        }
    }
}
