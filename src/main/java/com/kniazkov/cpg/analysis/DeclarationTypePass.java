/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.DeclarationKind;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.cpp.CppLexer;
import com.kniazkov.cpg.parser.cpp.CppBaseTypeSpecifiers;
import com.kniazkov.cpg.parser.cpp.CppToken;
import com.kniazkov.cpg.parser.cpp.CppTargetDataModel;
import com.kniazkov.cpg.tree.AlternativeNode;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Constructor;
import com.kniazkov.cpg.tree.ComputedType.Kind;
import com.kniazkov.cpg.tree.CvQualifiers;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.DeclaratorModifier;
import com.kniazkov.cpg.tree.ArraySpecifier;
import com.kniazkov.cpg.tree.FunctionSuffix;
import com.kniazkov.cpg.tree.Identifier;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.ReferenceSpecifier;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Parameter;
import com.kniazkov.cpg.tree.AmbiguousParameter;
import com.kniazkov.cpg.tree.PointerSpecifier;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Scope;
import com.kniazkov.cpg.tree.StorageClass;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.cpp.CppClass;
import com.kniazkov.cpg.tree.cpp.CppAnonymousClassSpecifier;
import com.kniazkov.cpg.tree.cpp.CppTypeId;
import java.math.BigInteger;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Optional;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Locale;

/** Computes declaration, parameter and function-result types on a prepared scope graph. */
public final class DeclarationTypePass implements Pass {

    private final TypePool pool;
    private final Node subtree;
    private final boolean reportErrors;

    /** Creates an isolated run over the entire input graph. */
    public DeclarationTypePass() {
        this(null, null, true);
    }

    DeclarationTypePass(final TypePool pool, final Node subtree) {
        this(pool, subtree, true);
    }

    DeclarationTypePass(final TypePool pool, final Node subtree, final boolean reportErrors) {
        this.pool = pool;
        this.subtree = subtree;
        this.reportErrors = reportErrors;
    }

    @Override
    public void run(final Graph graph, final Writer writer) {
        final var pending = new ArrayDeque<Node>();
        final TypePool types = subtree == null ? new TypePool() : pool;
        final var declarations = new DeclaratorTypes(graph, writer, types, reportErrors);
        final Node root = subtree == null ? graph.root() : subtree;
        declarations.prepareAliases(root);
        // Types of nested clauses, aliases, named functions and objects share
        // one dependency evaluator. Tree traversal still publishes each
        // occurrence's own HAS_TYPE independently.
        pending.push(root);
        while (!pending.isEmpty()) {
            final Node node = pending.pop();
            final ComputedType type = switch (node) {
                case Declarator declarator -> declarations.resolve(declarator);
                case Parameter parameter -> declarations.resolve(parameter);
                case CppTypeId typeId -> declarations.resolve(typeId);
                case Function function -> declarations.resolve(function);
                case CppClass clazz -> classType(graph, writer, types, clazz);
                case CppAnonymousClassSpecifier specifier -> declarations.anonymousType(specifier);
                case Identifier name when declarations.shadows.occurrences().accepted(name) -> classType(graph, writer, types, name);
                default -> null;
            };
            if (type != null) writer.addEdge(node, type, Relation.HAS_TYPE);
            final List<? extends Node> rejected = node instanceof AlternativeNode choice
                ? choice.alternatives() : List.of();
            for (final var role : new ArrayList<>(node.type().children()).reversed()) {
                for (final Node child : node.children(role.tag()).reversed()) {
                    if (rejected.stream().noneMatch(candidate -> candidate == child)) {
                        pending.push(child);
                    }
                }
            }
        }
    }

    private static ComputedType adjustParameter(final Writer writer, final TypePool types,
                                                final ComputedType written, final CppTargetDataModel model) {
        if (written.kind() != Kind.ARRAY && written.kind() != Kind.FUNCTION) return written;
        // Adjust exactly the outermost array dimension, or the actual
        // function type. Other recursive layers remain part of the element.
        final var element = written.kind() == Kind.ARRAY ? types.element(written) : written;
        if (element == null) return null;
        final var pointer = types.pointer(element, model);
        writer.addEdge(pointer, element, Relation.TYPE_ELEMENT);
        return pointer;
    }

    private static void functionType(final Writer writer, final TypePool types, final ComputedType result,
                                     final Map<Parameter, ComputedType> normalized, final Function function) {
        // Variadic, cv-qualified function types and return-type legality
        // remain separate tasks. An incomplete clause cannot identify a type.
        if (!fixedComponent(result, true) || function.suffix().isEmpty()
            || function.isVariadic() || function.isMethodConst()) return;
        final var parameters = fixedParameters(function.parameters(), normalized);
        if (parameters != null) {
            writer.addEdge(function, publishFunctionType(writer, types, result, parameters), Relation.HAS_FUNCTION_TYPE);
        }
    }

    private static List<ComputedType> fixedParameters(final List<Parameter> parameters,
                                                       final Map<Parameter, ComputedType> normalized) {
        final var result = new ArrayList<ComputedType>(parameters.size());
        final var names = new java.util.HashSet<String>();
        for (final Parameter parameter : parameters) {
            final ComputedType type = normalized.get(parameter);
            if (!fixedComponent(type, false) || parameter.name().filter(name -> !names.add(name)).isPresent()) return null;
            // Historical grouped syntax could not record the lexical choice.
            // Do not reinterpret it as a proved fixed signature on reanalysis.
            if (parameter.isUnprovedParenthesizedName()) return null;
            result.add(type);
        }
        return result;
    }

    /** The same identity and indexed slots serve named callables and function-shaped parameters. */
    private static ComputedType publishFunctionType(final Writer writer, final TypePool types,
                                                     final ComputedType result, final List<ComputedType> parameters) {
        final var shape = types.function(result, parameters);
        writer.addEdge(shape.type(), result, Relation.TYPE_RESULT);
        for (int index = 0; index < parameters.size(); index++) {
            final var slot = shape.slots().get(index);
            writer.addEdge(shape.type(), slot, Relation.TYPE_PARAMETER);
            writer.addEdge(slot, parameters.get(index), Relation.TYPE_ELEMENT);
        }
        return shape.type();
    }

    private static boolean fixedComponent(final ComputedType type, final boolean result) {
        return type != null && type.qualifiers() == CvQualifiers.NONE && switch (type.kind()) {
            case ARRAY, FUNCTION -> false;
            case VOID -> result;
            default -> true;
        };
    }

    private static ComputedType functionResult(final Graph graph, final Writer writer, final TypePool types,
                                               final DeclaratorTypes declarations, final Function function) {
        final String result = function.normalizedReturnType();
        final var identifier = function.typeIdentifier().orElse(null);
        final ComputedType namedBase = identifier == null ? null : declarations.knownBase(identifier);
        if (identifier != null && namedBase == null) return null;
        if (result != null) {
            // Preserve the historical simple spelling path and its conservative
            // alias boundary. No pointer to a reference or array-valued result
            // is fabricated by lifting the legacy string.
            if (namedBase != null && (namedBase.kind() == Kind.ARRAY || namedBase.kind() == Kind.FUNCTION)) {
                final var header = function.declarator().orElse(null);
                if (header == null) return null;
                if (header.modifiers().size() == 1) {
                    reportFunctionRestriction(graph, writer, function, function, identifier,
                        DiagnosticCodes.INVALID_FUNCTION_RESULT, resultReason(namedBase.kind()), declarations.reportErrors);
                    return null;
                }
                // A pointer to an array alias is not a direct array result.
                // The simple legacy spelling already captures the pointer
                // prefix and its qualifiers.
            }
            if (namedBase != null && namedBase.kind() == Kind.REFERENCE) {
                // A bare alias of an existing reference is a valid result,
                // but a written pointer on top of it is not.
                final var header = function.declarator().orElse(null);
                if (header == null) return null;
                if (header.modifiers().size() == 1) return namedBase;
                final var pointer = header.modifiers().getFirst();
                reportFunctionRestriction(graph, writer, function, function, pointer,
                    DiagnosticCodes.INVALID_REFERENCE_DECLARATOR, "POINTER_TO_REFERENCE", declarations.reportErrors);
                return null;
            }
            return written(graph, writer, types, function, result, namedBase);
        }
        final var header = function.declarator().orElse(null);
        if (header == null || function.baseName().isEmpty()) return null;
        // Historical recursive JSON did not retain expanded base qualifiers.
        // Even matching raw spelling cannot exclude a macro that supplied cv.
        // Preserve such graphs and abstain from creating new type facts.
        final var qualifiers = function.baseQualifiers().orElse(null);
        if (qualifiers == null) return null;
        final var model = TypePool.model(graph, function);
        final var base = identifier == null ? base(graph, writer, types, function, function.baseName().orElseThrow(), model) : namedBase;
        final var modifiers = header.modifiers();
        if (modifiers.isEmpty() || modifiers.getLast() != function.suffix().orElse(null)) return null;
        // The last suffix names this callable, not its result. The preceding
        // modifiers can include a different, nested prototype clause and are
        // already dependency-proved by the shared resolver.
        final var resultModifiers = modifiers.subList(0, modifiers.size() - 1);
        return qualifyAndLift(graph, writer, types, base, qualifiers, resultModifiers, model,
            declarations.reportErrors, declarations.normalizedParameters, function, true);
    }

    private static ComputedType typeIdType(final Graph graph, final Writer writer, final TypePool types,
                                          final DeclaratorTypes declarations, final CppTypeId typeId, final boolean reportErrors) {
        final var model = TypePool.model(graph, typeId);
        final var identifier = typeId.typeIdentifier().orElse(null);
        final ComputedType base = identifier == null
            ? base(graph, writer, types, typeId, typeId.typeName(), model)
            : declarations.knownBase(identifier);
        // Unlike a parameter, the abstract type-id is not subject to parameter
        // adjustment. Reuse the declaration's canonical cv and modifier rules.
        return qualifyAndLift(graph, writer, types, base, typeId.baseQualifiers(),
            typeId.declarator().map(com.kniazkov.cpg.tree.ParameterDeclarator::modifiers).orElse(List.of()), model, reportErrors,
            declarations.normalizedParameters, typeId, false);
    }

    private static ComputedType parameterType(final Graph graph, final Writer writer, final TypePool types,
                                             final DeclaratorTypes declarations,
                                             final Parameter parameter, final boolean reportErrors,
                                             final Map<Parameter, ComputedType> normalizedParameters) {
        if (parameter instanceof AmbiguousParameter || parameter.isUnprovedParenthesizedName()) return null;
        final var identifier = parameter.typeIdentifier().orElse(null);
        final ComputedType namedBase;
        if (identifier != null) {
            namedBase = declarations.knownBase(identifier);
            // A function typedef can supply a written parameter type and
            // undergo the ordinary adjustment below. Its reference wrapper
            // is structural evidence only, not proof of reference binding.
            // A shadowed or missing base never falls back to class lookup.
            if (namedBase == null || namedBase.kind() == Kind.REFERENCE
                && !structuralReference(types, namedBase)) {
                return null;
            }
        } else {
            namedBase = null;
        }
        final var declarator = parameter.declarator().orElse(null);
        if (declarator == null) {
            return written(graph, writer, types, parameter, parameter.normalizedType(), namedBase);
        }
        final var modifiers = declarator.modifiers();
        // A grouped reference to a function or an array is a structural type,
        // not parameter binding. Leave ordinary reference parameters deferred.
        if (!modifiers.isEmpty() && modifiers.getLast() instanceof ReferenceSpecifier
            && modifiers.stream().noneMatch(FunctionSuffix.class::isInstance)
            && !(modifiers.size() > 1 && modifiers.get(modifiers.size() - 2) instanceof ArraySpecifier)
            && !(modifiers.size() == 1 && namedBase != null
                && (namedBase.kind() == Kind.ARRAY || namedBase.kind() == Kind.FUNCTION
                    || namedBase.kind() == Kind.REFERENCE && structuralReference(types, namedBase)))) return null;
        final var model = TypePool.model(graph, parameter);
        if (namedBase != null && namedBase.kind() == Kind.REFERENCE) {
            return qualifyAndLift(graph, writer, types, namedBase, parameter.structuralBaseQualifiers(),
                modifiers, model, reportErrors, normalizedParameters, parameter, false);
        }
        final ComputedType base = qualifyDeclarationBase(writer, types, namedBase == null
            ? base(graph, writer, types, parameter, parameter.typeName(), model) : namedBase,
            parameter.structuralBaseQualifiers());
        return liftModifiers(graph, writer, types, base, modifiers, model, reportErrors, normalizedParameters, parameter, false);
    }

    private static boolean structuralReference(final TypePool types, final ComputedType type) {
        final var element = types.element(type);
        return element != null && (element.kind() == Kind.ARRAY || element.kind() == Kind.FUNCTION);
    }

    private static boolean arrayReferent(final TypePool types, final ComputedType type) {
        if (type.kind() != Kind.REFERENCE && type.kind() != Kind.POINTER) return false;
        final var element = types.element(type);
        return element != null && element.kind() == Kind.ARRAY;
    }

    private static boolean invalidArrayParameter(final Graph graph, final Writer writer, final TypePool types,
                                                 final Parameter parameter, final ComputedType actual,
                                                 final boolean reportErrors) {
        // The C++03 restriction concerns the immediate referred-to array.
        // Direct array parameters are checked after adjustment; a deeper
        // pointer layer is not evidence of this narrowly supported violation.
        if (!arrayReferent(types, actual) || types.element(actual).arrayBound().isPresent()) return false;
        final var location = parameter.declarator().stream().flatMap(shape -> shape.modifiers().stream())
            .filter(ArraySpecifier.class::isInstance).map(ArraySpecifier.class::cast)
            .filter(array -> array.bound().isEmpty()).findFirst().<Node>map(array -> array)
            .orElseGet(() -> baseLocation(graph, parameter, parameter));
        final var reason = actual.kind() == Kind.POINTER ? "POINTER_TO_UNKNOWN_BOUND" : "REFERENCE_TO_UNKNOWN_BOUND";
        report(graph, writer, parameter, location, DiagnosticCodes.INVALID_ARRAY_PARAMETER, reason, reportErrors);
        // Mark the invalid parameter and enclosing written function type,
        // including nested prototype clauses, independently of diagnostic level.
        // Never propagate through a local declaration or a function body.
        for (Node node = parameter; node != null; node = graph.parent(node).orElse(null)) {
            if (node instanceof Parameter || node instanceof Function) {
                writer.addProperty(node, Properties.INVALID_FUNCTION_TYPE, true);
            }
            if (node instanceof Function || node instanceof Declarator || node instanceof CppTypeId
                || node instanceof Block || node instanceof TranslationUnit || node instanceof Constructor
                || node instanceof CppClass) break;
        }
        return true;
    }

    /**
     * Resolves a declaration's complete type before its relations have to be
     * visible in the graph. A memo and iterative dependency chain keep aliases
     * local to this analysis/TU and make a long alias chain stack-safe.
     */
    static final class DeclaratorTypes {
        private final Graph graph;
        private final Writer writer;
        private final TypePool types;
        private final boolean reportErrors;
        private final UnresolvedNameShadows shadows;
        private final Map<Node, ComputedType> memo = new IdentityHashMap<>();
        // One immutable proof per actual body, even for a long declarator list.
        private final Map<CppAnonymousClassSpecifier, Optional<Declaration>> anonymousOwners = new IdentityHashMap<>();
        private final Map<Parameter, ComputedType> normalizedParameters = new IdentityHashMap<>();

        DeclaratorTypes(final Graph graph, final Writer writer, final TypePool types, final boolean reportErrors) {
            this.graph = graph;
            shadows = new UnresolvedNameShadows(graph);
            this.writer = writer;
            this.types = types;
            this.reportErrors = reportErrors;
        }

        void prepareAliases(final Node root) {
            // Preserve source order for conflict diagnostics. The shared
            // evaluator handles nested dependencies, even when invoked by
            // REFERS_TO-only analysis with a private no-op writer.
            final var aliases = graph.treeNodes().stream().filter(Declarator.class::isInstance)
                .map(Declarator.class::cast).filter(node -> TypeNameLookup.isAlias(graph, node)
                    && within(node, root) && graph.incoming(node, Relation.DECLARES).size() == 1)
                .sorted(Comparator.comparingInt(node ->
                    graph.property(node, Properties.DECLARATION_ORDER).orElse(Integer.MAX_VALUE))).toList();
            for (final var alias : aliases) {
                final var type = resolve(alias);
                if (reportErrors && type != null) reportConflict(alias, type);
            }
            if (reportErrors && root instanceof TranslationUnit unit) {
                ClassTypedefConflicts.diagnose(graph,writer,types,unit,memo::get);
            }
        }

        private boolean within(final Node node, final Node root) {
            for (Node ancestor = node; ancestor != null; ancestor = graph.parent(ancestor).orElse(null)) {
                if (ancestor == root) return true;
            }
            return false;
        }

        Optional<Declarator> equivalentAliases(final List<Declarator> aliases) {
            final ComputedType type = memo.get(aliases.getFirst());
            if (type == null || aliases.stream().anyMatch(alias -> memo.get(alias) != type)) {
                return Optional.empty(); // Unknown or unequal canonical type, never just equal width.
            }
            final var ordered = aliases.stream()
                .filter(alias -> graph.property(alias, Properties.DECLARATION_ORDER).isPresent())
                .sorted(Comparator.comparingInt(alias -> graph.property(alias, Properties.DECLARATION_ORDER).orElseThrow()))
                .toList();
            if (ordered.size() != aliases.size() || ordered.size() > 1
                && graph.property(ordered.get(0), Properties.DECLARATION_ORDER)
                    .equals(graph.property(ordered.get(1), Properties.DECLARATION_ORDER))) {
                return Optional.empty(); // No demonstrated earliest declaration in a historical graph.
            }
            return Optional.of(ordered.getFirst());
        }

        private void reportConflict(final Declarator alias, final ComputedType type) {
            final var owners = graph.incoming(alias, Relation.DECLARES);
            if (owners.size() != 1 || !(owners.iterator().next() instanceof Scope scope)
                || TypeNameLookup.classScope(graph, scope)) return;
            for (final var edge : graph.edges(scope)) {
                if (edge.relation() != Relation.DECLARES || !(edge.node() instanceof Declarator earlier)
                    || earlier == alias || !earlier.name().equals(alias.name()) || !TypeNameLookup.isAlias(graph, earlier)
                    || DeclarationVisibility.at(graph, earlier, alias, false) != DeclarationVisibility.VISIBLE) continue;
                final ComputedType prior = memo.get(earlier);
                if (prior != null && prior != type) {
                    DiagnosticCollector.publish(graph, writer, alias, new Diagnostic(alias.fragment().orElse(null),
                        Diagnostic.Phase.SEMANTIC, Diagnostic.Severity.ERROR, DiagnosticCodes.CONFLICTING_TYPEDEF,
                        List.of(alias.name())));
                    return;
                }
            }
        }

        /**
         * Resolve dependencies explicitly, with one memo for aliases, parameters and
         * object/type-id occurrences. Alias lookup may need all visible equivalent
         * typedefs, not merely the first one; nested clauses add parameter dependencies.
         * No null result is cached before its available dependencies have been evaluated.
         */
        ComputedType resolve(final Node occurrence) {
            if (memo.containsKey(occurrence)) return memo.get(occurrence);
            final var work = new ArrayDeque<DependencyFrame>();
            final Set<Node> active = Collections.newSetFromMap(new IdentityHashMap<>());
            work.push(new DependencyFrame(occurrence, dependencies(occurrence).iterator()));
            active.add(occurrence);
            while (!work.isEmpty()) {
                final var frame = work.peek();
                if (frame.dependencies().hasNext()) {
                    final Node dependency = frame.dependencies().next();
                    // A cyclic malformed input is not evidence of a type; the
                    // final lookup sees no proved type on the active dependency.
                    if (!memo.containsKey(dependency) && active.add(dependency)) {
                        work.push(new DependencyFrame(dependency, dependencies(dependency).iterator()));
                    }
                    continue;
                }
                memo.put(frame.node(), compute(frame.node()));
                active.remove(frame.node());
                work.pop();
            }
            return memo.get(occurrence);
        }

        private record DependencyFrame(Node node, java.util.Iterator<Node> dependencies) { }

        private List<Node> dependencies(final Node node) {
            final var result = new ArrayList<Node>();
            final Identifier identifier = identifier(node);
            if (identifier != null) {
                // In the ambiguous-typedef case gather all candidates first.
                // Only the later canonical comparison can select an alias.
                TypeNameLookup.target(graph, identifier, aliases -> {
                    result.addAll(aliases);
                    return Optional.empty();
                }, shadows).filter(Declarator.class::isInstance).ifPresent(result::add);
            }
            for (final DeclaratorModifier modifier : modifiers(node)) {
                if (modifier instanceof FunctionSuffix suffix) result.addAll(suffix.parameters());
            }
            if (node instanceof Function function && function.declarator().isEmpty()) {
                result.addAll(function.parameters()); // Legacy direct parameter/suffix layout.
            }
            return result;
        }

        private Identifier identifier(final Node node) {
            return switch (node) {
                case Declarator declarator -> graph.parent(declarator)
                    .filter(Declaration.class::isInstance).map(Declaration.class::cast)
                    .flatMap(Declaration::typeIdentifier).orElse(null);
                case Parameter parameter -> parameter.typeIdentifier().orElse(null);
                case Function function -> function.typeIdentifier().orElse(null);
                case CppTypeId id -> id.typeIdentifier().orElse(null);
                default -> null;
            };
        }

        private List<DeclaratorModifier> modifiers(final Node node) {
            return switch (node) {
                case Declarator declarator -> declarator.modifiers();
                case Parameter parameter -> parameter.declarator()
                    .map(com.kniazkov.cpg.tree.ParameterDeclarator::modifiers).orElse(List.of());
                case Function function -> function.declarator()
                    .map(com.kniazkov.cpg.tree.ParameterDeclarator::modifiers).orElse(List.of());
                case CppTypeId id -> id.declarator()
                    .map(com.kniazkov.cpg.tree.ParameterDeclarator::modifiers).orElse(List.of());
                default -> List.of();
            };
        }

        private ComputedType compute(final Node node) {
            return switch (node) {
                case Declarator declarator -> {
                    if (!(graph.parent(declarator).orElse(null) instanceof Declaration group)) yield null;
                    if (group.memberElaboratedTypedefKey().isPresent()) yield null;
                    if (group.namedClassSpecifier().isPresent()) {
                        final var clazz=group.namedClassSpecifier().orElseThrow();
                        final var site=InlineClassWitness.committed(graph,clazz);
                        if (!InlineClassWitness.declared(graph,site,declarator)) yield null;
                        yield fromBase(declarator,group,classType(graph,writer,types,clazz));
                    }
                    if (group.classSpecifier().isPresent()) {
                        final var specifier=group.classSpecifier().orElseThrow();
                        yield fromBase(declarator,group,anonymousBase(specifier));
                    }
                    final var identifier = group.typeIdentifier().orElse(null);
                    final var base = identifier == null
                        ? base(graph, writer, types, group, group.namedType().orElseThrow(), TypePool.model(graph, group))
                        : knownBase(identifier);
                    yield fromBase(declarator, group, base);
                }
                case Parameter parameter -> {
                    final var written = parameterType(graph, writer, types, this, parameter, reportErrors, normalizedParameters);
                    if (written == null) yield null;
                    final var actual = adjustParameter(writer, types, written, TypePool.model(graph, parameter));
                    if (actual == null || invalidArrayParameter(graph, writer, types, parameter, actual, reportErrors)) yield null;
                    if (written != actual) writer.addEdge(parameter, written, Relation.HAS_WRITTEN_TYPE);
                    // Only the signature strips the outermost cv. The parameter
                    // object retains the actual declared type, including its cv.
                    final var normalized = actual.qualifiers() == CvQualifiers.NONE ? actual
                        : types.qualify(actual, CvQualifiers.NONE).unqualified();
                    if (fixedComponent(normalized, false)) normalizedParameters.put(parameter, normalized);
                    yield actual;
                }
                case Function function -> {
                    if (function.aliasDeclarator().isPresent()) {
                        // The prototype has no written parameter nodes. Its
                        // complete fixed signature is the proved alias type,
                        // not a reconstructed clause from the typedef syntax.
                        if (!CppFunctionAliasClassifier.supportedContext(graph.parent(function).orElse(null),
                            function.storageClass().orElse(null))) yield null;
                        final var alias = function.typeIdentifier().map(this::knownBase).orElse(null);
                        if (alias == null || alias.kind() != Kind.FUNCTION) yield null;
                        final var result = types.functionResult(alias);
                        if (result != null) writer.addEdge(function, alias, Relation.HAS_FUNCTION_TYPE);
                        yield result;
                    }
                    final var result = functionResult(graph, writer, types, this, function);
                    if (incompleteFunctionComponents(function, result)) yield null;
                    functionType(writer, types, result, normalizedParameters, function);
                    yield result;
                }
                case CppTypeId id -> typeIdType(graph, writer, types, this, id, reportErrors);
                default -> null;
            };
        }

        /** Prototypes and nested function-shaped declarators are not definitions. */
        private boolean incompleteFunctionComponents(final Function function, final ComputedType result) {
            boolean invalid = false;
            if (incompleteComponent(function, result)) {
                reportFunctionRestriction(graph, writer, function, function,
                    baseLocation(graph, function, function), DiagnosticCodes.INVALID_FUNCTION_RESULT,
                    "INCOMPLETE_CLASS", reportErrors);
                invalid = true;
            }
            for (final Parameter parameter : function.parameters()) {
                if (!actualDefinitionParameter(function, parameter)
                    || !incompleteComponent(function, normalizedParameters.get(parameter))) continue;
                // Retain the written parameter type, but never give an invalid
                // callable a signature, entry definition or call target.
                writer.addProperty(parameter, Properties.INVALID_FUNCTION_TYPE, true);
                reportFunctionRestriction(graph, writer, function, parameter,
                    baseLocation(graph, parameter, parameter), DiagnosticCodes.INVALID_FUNCTION_PARAMETER,
                    "INCOMPLETE_CLASS", reportErrors);
                invalid = true;
            }
            // Only newly verified imported header class identities need
            // this conservative stop; existing ordinary completeness behavior
            // is unchanged. UNKNOWN is not a diagnostic.
            if (function.bodyOptional().isPresent()) {
                invalid |= unknownHeaderComponent(function, result);
                for (final Parameter parameter : function.parameters()) {
                    if (actualDefinitionParameter(function, parameter)) {
                        invalid |= unknownHeaderComponent(function, normalizedParameters.get(parameter));
                    }
                }
            }
            return invalid;
        }

        private boolean unknownHeaderComponent(final Function function, final ComputedType type) {
            if (type == null || type.kind() != Kind.CLASS) return false;
            final Node anchor = types.classAnchor(type);
            return anchor instanceof Identifier token && ElaboratedHeaderWitness.actual(graph, token) != null
                && ClassNameIndex.functionCompleteness(graph, anchor, function) == ClassNameIndex.Completeness.UNKNOWN;
        }

        private boolean actualDefinitionParameter(final Function function, final Parameter parameter) {
            final var suffix = function.suffix().orElse(null);
            if (suffix == null || graph.parent(parameter).orElse(null) != suffix
                || ParameterScopeRules.callableOwner(graph, parameter) != function
                || !suffix.parameters().contains(parameter)) return false;
            // Unnamed parameters have no DECLARES edge or declaration kind:
            // the exact written parameter slot is their only declaration evidence.
            if (parameter.name().isEmpty()) return graph.incoming(parameter, Relation.DECLARES).isEmpty()
                && graph.declarationKind(parameter).isEmpty();
            return graph.declarationKind(parameter).orElse(null) == DeclarationKind.DEFINITION
                && graph.incoming(parameter, Relation.DECLARES).size() == 1
                && graph.scope(function).filter(scope -> graph.incoming(parameter, Relation.DECLARES).contains(scope)).isPresent();
        }

        private boolean incompleteComponent(final Function function, final ComputedType type) {
            return type != null && type.kind() == Kind.CLASS
                && ClassNameIndex.functionCompleteness(graph, types.classAnchor(type), function)
                    == ClassNameIndex.Completeness.INCOMPLETE;
        }

        ComputedType knownBase(final Identifier identifier) {
            if (shadows.occurrences().accepted(identifier)) return classType(graph, writer, types, identifier);
            final Node target = TypeNameLookup.target(graph, identifier, this::equivalentAliases, shadows).orElse(null);
            return target instanceof Declarator alias ? memo.get(alias)
                : target instanceof CppClass || shadows.occurrences().accepted(target) ? classType(graph, writer, types, target) : null;
        }

        private Declaration anonymousOwner(final CppAnonymousClassSpecifier specifier) {
            return anonymousOwners.computeIfAbsent(specifier,key->Optional.ofNullable(AnonymousClassIdentity.owner(graph,key))).orElse(null);
        }

        private ComputedType anonymousBase(final CppAnonymousClassSpecifier specifier) {
            if (anonymousOwner(specifier)==null) return null;
            final ComputedType type=types.clazz(specifier,TypePool.model(graph,specifier));
            writer.addEdge(type,specifier,Relation.TYPE_DECLARATION);
            return type;
        }

        private ComputedType anonymousType(final CppAnonymousClassSpecifier specifier) {
            final ComputedType type=anonymousBase(specifier);
            if (type!=null) {
                final var candidate=AnonymousClassIdentity.linkageCandidate(graph,anonymousOwner(specifier));
                if (candidate!=null && resolve(candidate)==type) writer.addEdge(specifier,candidate,Relation.LINKAGE_TYPEDEF);
            }
            return type;
        }

        private ComputedType fromBase(final Declarator declarator, final Declaration declaration,
                                     final ComputedType base) {
            final var qualifiers = CvQualifiers.of(declaration.isConst(), declaration.isVolatile());
            final var model = TypePool.model(graph, declaration);
            // An initializer cannot define a functional typedef. Do not
            // establish a new type alias from this unsupported declaration.
            if (declaration.isTypedef() && declarator.initializer().isPresent()
                && (base != null && base.kind() == Kind.FUNCTION
                    || !declarator.modifiers().isEmpty() && declarator.modifiers().getLast() instanceof FunctionSuffix)) return null;
            final ComputedType computed = qualifyAndLift(graph, writer, types, base, qualifiers, declarator.modifiers(), model, reportErrors, normalizedParameters, declarator, false);
            // A bare function alias in an ordinary declaration is neither a
            // scalar object nor an already classified callable. Until #636,
            // preserve its written declaration without a fabricated HAS_TYPE.
            if (computed != null && computed.kind() == Kind.FUNCTION && !declaration.isTypedef()) return null;
            if (computed != null && computed.kind() == Kind.ARRAY && computed.arrayBound().isEmpty()
                && reportErrors && definitelyIncompleteDefinition(graph, declarator, declaration)
                && !declarator.modifiers().isEmpty() && declarator.modifiers().getLast() instanceof ArraySpecifier array) {
                DiagnosticCollector.publish(graph, writer, array, new Diagnostic(array.fragment().orElse(null),
                    Diagnostic.Phase.SEMANTIC, Diagnostic.Severity.ERROR, DiagnosticCodes.INCOMPLETE_ARRAY_DEFINITION,
                    List.of(declarator.name())));
            }
            if (computed != null && computed.kind() == Kind.ARRAY && computed.arrayBound().isEmpty()
                && reportErrors && declarator.modifiers().isEmpty()
                && definitelyIncompleteDefinition(graph, declarator, declaration)
                && provedIncompleteArrayAlias(declarator, declaration, base)) {
                // An alias's captured incomplete type is not a written []
                // suffix of this object. Diagnose its actual name instead.
                DiagnosticCollector.publish(graph, writer, declarator, new Diagnostic(
                    DeclarationPass.objectNameFragment(graph, declarator), Diagnostic.Phase.SEMANTIC,
                    Diagnostic.Severity.ERROR, DiagnosticCodes.INCOMPLETE_ARRAY_DEFINITION,
                    List.of(declarator.name())));
            }
            if (computed != null && reportErrors
                && (graph.parent(declaration).orElse(null) instanceof TranslationUnit
                    || graph.parent(declaration).orElse(null) instanceof Block)
                && graph.scope(declaration).filter(scope -> graph.incoming(declarator, Relation.DECLARES).equals(Set.of(scope))).isPresent()) {
                final var kind = graph.declarationKind(declarator).orElse(null);
                if (computed.kind() == Kind.VOID && (kind == com.kniazkov.cpg.graph.DeclarationKind.DEFINITION
                    || kind == com.kniazkov.cpg.graph.DeclarationKind.DECLARATION_ONLY)) {
                    // Even an extern object cannot have void type. A typedef,
                    // pointer or callable result is not this object declaration.
                    DiagnosticCollector.publish(graph, writer, declarator, new Diagnostic(
                        DeclarationPass.objectNameFragment(graph, declarator),
                        Diagnostic.Phase.SEMANTIC, Diagnostic.Severity.ERROR, DiagnosticCodes.INVALID_OBJECT_TYPE,
                        List.of(declarator.name(), computed.kind().name())));
                } else if (kind == com.kniazkov.cpg.graph.DeclarationKind.DEFINITION) {
                    final ComputedType leaf = ArrayClassElement.leaf(types, computed);
                    final Node anchor = leaf == null ? null : types.classAnchor(leaf);
                    if (ClassNameIndex.completeness(graph, anchor, declarator) == ClassNameIndex.Completeness.INCOMPLETE) {
                        // The declared type remains known even though this
                        // particular definition is ill-formed.
                        DiagnosticCollector.publish(graph, writer, declarator, new Diagnostic(
                            DeclarationPass.objectNameFragment(graph, declarator),
                            Diagnostic.Phase.SEMANTIC, Diagnostic.Severity.ERROR, DiagnosticCodes.INCOMPLETE_OBJECT_DEFINITION,
                            List.of(declarator.name(), anchor.property(Properties.NAME).orElseThrow())));
                    }
                }
            }
            if (computed != null && reportErrors) reportIncompleteSelfField(declarator, declaration, computed);
            return computed;
        }

        private void reportIncompleteSelfField(final Declarator field, final Declaration declaration,
                                               final ComputedType computed) {
            if (!(graph.parent(declaration).orElse(null) instanceof CppClass owner)
                || !owner.members().contains(declaration) || !declaration.declarators().contains(field)
                || declaration.isTypedef()
                || declaration.storageClass().filter(storage -> storage != StorageClass.MUTABLE).isPresent()
                || graph.declarationKind(field).orElse(null) != DeclarationKind.DEFINITION) return;
            final ComputedType leaf = ArrayClassElement.leaf(types, computed);
            if (leaf == null) return;
            final var scope = graph.scope(declaration).orElse(null);
            if (scope == null || !graph.incoming(field, Relation.DECLARES).equals(Set.of(scope))
                || ClassNameIndex.injectedClassName(graph, scope, field).orElse(null) != owner) return;
            final Node self = ClassNameIndex.anchor(graph, owner);
            if (self == null || types.classAnchor(leaf) != self) return;
            // A non-static field cannot contain the incomplete class itself
            // by value, although its pointer/reference/typedef may name it.
            DiagnosticCollector.publish(graph, writer, field, new Diagnostic(
                DeclarationPass.objectNameFragment(graph, field), Diagnostic.Phase.SEMANTIC,
                Diagnostic.Severity.ERROR, DiagnosticCodes.INCOMPLETE_OBJECT_DEFINITION,
                List.of(field.name(), owner.name())));
        }

        /** A real, visible typedef chain, not just an imported array kind label. */
        private boolean provedIncompleteArrayAlias(final Declarator object, final Declaration group,
                                                   final ComputedType base) {
            final TranslationUnit unit = unit(object);
            final Identifier name = group.typeIdentifier().orElse(null);
            if (unit == null || !unit.declarationSequenceKnown() || base == null || base.kind() != Kind.ARRAY
                || base.arrayBound().isPresent() || !actualDeclaration(object, group, DeclarationKind.DEFINITION)
                || name == null || !modern(name) || shadows.blocks(graph.scope(group).orElseThrow(), object.name(), object)) {
                return false;
            }
            final Node selected = TypeNameLookup.target(graph, name, candidates -> provedEquivalentAliases(candidates, unit), shadows).orElse(null);
            if (!(selected instanceof Declarator alias) || memo.get(alias) != base) return false;
            return provedAliasChain(alias, name, unit);
        }

        private Optional<Declarator> provedEquivalentAliases(final List<Declarator> aliases, final TranslationUnit unit) {
            // The ordinary type memo can compare equal imported aliases, but
            // that cannot prove an error if any candidate's owner is damaged.
            for (final var alias : aliases) {
                if (!(graph.parent(alias).orElse(null) instanceof Declaration group)
                    || !group.isTypedef() || unit(alias) != unit
                    || !actualDeclaration(alias, group, DeclarationKind.TYPE_ALIAS)) return Optional.empty();
            }
            return equivalentAliases(aliases);
        }

        private boolean provedAliasChain(Declarator alias, Identifier use, final TranslationUnit unit) {
            final Set<Node> seen = Collections.newSetFromMap(new IdentityHashMap<>());
            while (seen.add(alias)) {
                if (!(graph.parent(alias).orElse(null) instanceof Declaration group)
                    || !group.isTypedef() || !actualDeclaration(alias, group, DeclarationKind.TYPE_ALIAS)
                    || unit(alias) != unit || !modern(use)
                    || DeclarationVisibility.at(graph, alias, use, false) != DeclarationVisibility.VISIBLE
                    || memo.get(alias) == null) return false;
                final Identifier next = group.typeIdentifier().orElse(null);
                if (next == null) return true; // Actual builtin base.
                if (!modern(next)) return false;
                final Node target = TypeNameLookup.target(graph, next, candidates -> provedEquivalentAliases(candidates, unit), shadows).orElse(null);
                if (target instanceof CppClass clazz) {
                    return unit(clazz) == unit && modern(clazz) && ClassNameIndex.valid(graph, clazz);
                }
                if (shadows.occurrences().accepted(target)) return unit(target) == unit && modern(target);
                if (!(target instanceof Declarator inner)) return false;
                alias = inner;
                use = next;
            }
            return false;
        }

        private boolean actualDeclaration(final Declarator occurrence, final Declaration group,
                                          final DeclarationKind kind) {
            final Node owner = graph.parent(group).orElse(null);
            if (!(owner instanceof TranslationUnit || owner instanceof Block)
                || graph.parent(occurrence).orElse(null) != group || !group.declarators().contains(occurrence)
                || !modern(occurrence) || occurrence.property(Properties.DECLARATION_ORDER).isEmpty()
                || !graph.property(occurrence, Properties.DECLARATION_ORDER).equals(occurrence.property(Properties.DECLARATION_ORDER))
                || graph.declarationKind(occurrence).orElse(null) != kind) return false;
            final var scopes = graph.edges(owner).stream().filter(edge -> edge.relation() == Relation.HAS_SCOPE).toList();
            return scopes.size() == 1 && scopes.getFirst().node() instanceof Scope scope
                && graph.incoming(scope, Relation.HAS_SCOPE).equals(Set.of(owner))
                && graph.scope(group).filter(actual -> actual == scope).isPresent()
                && graph.incoming(occurrence, Relation.DECLARES).equals(Set.of(scope));
        }

        private boolean modern(final Node node) {
            return node.property(Properties.TOKEN_ORDINAL).isPresent()
                && graph.property(node, Properties.TOKEN_ORDINAL).equals(node.property(Properties.TOKEN_ORDINAL));
        }

        private TranslationUnit unit(final Node node) {
            for (Node current = node; current != null; current = graph.parent(current).orElse(null)) {
                if (current instanceof TranslationUnit unit) return unit;
            }
            return null;
        }
    }

    private static ComputedType qualifyAndLift(final Graph graph, final Writer writer, final TypePool types,
                                               final ComputedType base, final CvQualifiers qualifiers,
                                               final List<DeclaratorModifier> writtenModifiers,
                                               final CppTargetDataModel model, final boolean reportErrors,
                                               final Map<Parameter, ComputedType> normalizedParameters,
                                               final Node occurrence, final boolean functionResult) {
        // Only a written typedef may establish a bare functional type in
        // this declaration path. Other recursive contexts retain their
        // existing boundary; their pointer/reference wrappers still work.
        if (!functionResult && !TypeNameLookup.isAlias(graph, occurrence)
            && !writtenModifiers.isEmpty() && writtenModifiers.getLast() instanceof FunctionSuffix) return null;
        List<DeclaratorModifier> modifiers = writtenModifiers;
        final ComputedType qualifiedBase;
        if (base != null && base.kind() == Kind.REFERENCE) {
            // C++03 historical CWG106 / N1638: cv on an alias of a
            // reference is ignored for a bare declarator; when forming a
            // reference to that alias, union it with the referent's cv.
            // This is deliberately not the later CWG540 collapse rule.
            if (!modifiers.isEmpty() && modifiers.getFirst() instanceof ReferenceSpecifier) {
                final ComputedType referent = types.element(base);
                if (referent == null) return null;
                final var qualifiedReferent = qualifyDeclarationBase(writer, types, referent, qualifiers);
                if (qualifiedReferent == null) return null;
                qualifiedBase = types.reference(qualifiedReferent);
                writer.addEdge(qualifiedBase, qualifiedReferent, Relation.TYPE_ELEMENT);
                // Consume only the first alias-mediated reference operator.
                // Any additional directly written operator is still validated
                // by the ordinary C++03 declarator rules.
                modifiers = modifiers.subList(1, modifiers.size());
            } else {
                qualifiedBase = base;
            }
        } else {
            qualifiedBase = qualifyDeclarationBase(writer, types, base, qualifiers);
        }
        return liftModifiers(graph, writer, types, qualifiedBase, modifiers, model, reportErrors, normalizedParameters,
            occurrence, functionResult);
    }

    private static ComputedType qualifyDeclarationBase(final Writer writer, final TypePool types,
                                                        final ComputedType base, final CvQualifiers qualifiers) {
        // Function cv-qualification has its own context rules (#414).
        // Never pass it to the unqualified function identity constructor.
        if (base != null && base.kind() == Kind.FUNCTION && qualifiers != CvQualifiers.NONE) return null;
        if (base == null || qualifiers == CvQualifiers.NONE || base.kind() != Kind.ARRAY) {
            return qualify(writer, types, base, qualifiers);
        }
        // A cv-qualified array alias qualifies the element, never the array node.
        // Reuse the existing canonical shape construction, including each omitted/known bound.
        final var bounds = new ArrayList<BigInteger>();
        ComputedType element = base;
        while (element.kind() == Kind.ARRAY) {
            bounds.add(element.arrayBound().orElse(null));
            element = types.element(element);
            if (element == null) return null;
        }
        element = qualify(writer, types, element, qualifiers);
        for (final BigInteger bound : bounds.reversed()) {
            element = array(writer, types, element, bound);
        }
        return element;
    }

    private static boolean definitelyIncompleteDefinition(final Graph graph, final Declarator declarator,
                                                          final Declaration declaration) {
        if (declarator.initializer().isPresent() || !graph.property(declarator, Properties.DECLARATION_KIND)
            .filter(com.kniazkov.cpg.graph.DeclarationKind.DEFINITION.name()::equals).isPresent()) {
            return false;
        }
        final Node owner = graph.parent(declaration).orElse(null);
        if (!(owner instanceof TranslationUnit || owner instanceof Block)) {
            return false;
        }
        final Scope scope = graph.scope(owner).orElse(null);
        // An earlier declaration can supply the missing bound; actual redeclaration
        // reconciliation and initializer deduction are later tasks. Only reject an isolated definition.
        return scope != null && graph.edges(scope).stream().filter(edge -> edge.relation() == Relation.DECLARES)
            .map(com.kniazkov.cpg.graph.Edge::node).noneMatch(node -> node != declarator
                && node.property(Properties.NAME).filter(declarator.name()::equals).isPresent());
    }

    private static ComputedType liftModifiers(final Graph graph, final Writer writer, final TypePool types,
                                               final ComputedType base, final List<DeclaratorModifier> modifiers,
                                               final CppTargetDataModel model, final boolean reportErrors,
                                               final Map<Parameter, ComputedType> normalizedParameters,
                                               final Node occurrence, final boolean functionResult) {
        if (base == null) {
            return null;
        }
        Kind current = base.kind();
        CvQualifiers currentCv = base.qualifiers();
        boolean incomplete = current == Kind.ARRAY && base.arrayBound().isEmpty();
        final var bounds = new IdentityHashMap<ArraySpecifier, BigInteger>();
        final var clauses = new IdentityHashMap<FunctionSuffix, List<ComputedType>>();
        Node previous = null;
        boolean uninternable = false;
        for (final DeclaratorModifier modifier : modifiers) {
            // Validate the complete recursive sequence before publishing derived types.
            // Historical typedef reference composition is not a direct operator sequence.
            if (modifier instanceof FunctionSuffix function) {
                // A reference is a valid result type, not a direct function
                // or array return. Remaining function cv/variadic and illegal
                // derived-form diagnostics are separate tasks.
                if (current == Kind.ARRAY || current == Kind.FUNCTION) {
                    reportFunctionRestriction(graph, writer, occurrence, function,
                        previous == null ? baseLocation(graph, occurrence, function) : previous,
                        DiagnosticCodes.INVALID_FUNCTION_RESULT, resultReason(current), reportErrors);
                    return null;
                }
                if (currentCv != CvQualifiers.NONE) return null;
                final var clause = fixedParameters(function.parameters(), normalizedParameters);
                if (clause == null) return null;
                if (function.ellipsis().isPresent()) {
                    // Ellipsis proves the function layer, although its full
                    // type identity has not been implemented. Continue only
                    // the shape validation, never publish a fixed signature.
                    uninternable = true;
                } else {
                    clauses.put(function, clause);
                }
                current = Kind.FUNCTION;
                incomplete = false;
            } else if (modifier instanceof ArraySpecifier array) {
                if (current == Kind.FUNCTION) {
                    reportFunctionRestriction(graph, writer, occurrence, array, array,
                        DiagnosticCodes.INVALID_ARRAY_ELEMENT, "FUNCTION_ELEMENT", reportErrors);
                    return null;
                }
                final String reason = current == Kind.VOID ? "VOID_ELEMENT" : current == Kind.REFERENCE ? "REFERENCE_ELEMENT"
                    : current == Kind.ARRAY && incomplete ? "INCOMPLETE_ARRAY_ELEMENT" : null;
                if (reason != null) {
                    reportFunctionRestriction(graph, writer, occurrence, array, array, DiagnosticCodes.INVALID_ARRAY_ELEMENT, reason, reportErrors);
                    return null;
                }
                final var expression = array.bound().orElse(null);
                final BigInteger bound;
                if (expression == null) {
                    bound = null; // Omitted syntax represents a genuine incomplete type.
                } else {
                    final var proof = ArrayBoundProof.prove(graph, expression);
                    if (proof.status() == ArrayBoundProof.Status.UNKNOWN || proof.status() == ArrayBoundProof.Status.CHILD_ERROR) {
                        // Unsupported constant proof is not a missing bound. Child diagnostics already own their errors.
                        return null;
                    }
                    if (proof.status() != ArrayBoundProof.Status.PROVEN) {
                        reportFunctionRestriction(graph, writer, occurrence, array, expression, DiagnosticCodes.INVALID_ARRAY_BOUND, proof.status().name(), reportErrors);
                        return null;
                    }
                    bound = proof.number();
                    if (bound.signum() <= 0) {
                        reportFunctionRestriction(graph, writer, occurrence, array, expression, DiagnosticCodes.INVALID_ARRAY_BOUND,
                            bound.signum() == 0 ? "ZERO" : "NEGATIVE", reportErrors);
                        return null;
                    }
                }
                bounds.put(array, bound);
                current = Kind.ARRAY;
                currentCv = CvQualifiers.NONE;
                incomplete = bound == null;
            } else {
                final String reason = modifier instanceof ReferenceSpecifier
                    ? current == Kind.VOID ? "REFERENCE_TO_VOID" : current == Kind.REFERENCE ? "REFERENCE_TO_REFERENCE" : null
                    : current == Kind.REFERENCE ? "POINTER_TO_REFERENCE" : null;
                if (reason != null) {
                    reportFunctionRestriction(graph, writer, occurrence, modifier, modifier, DiagnosticCodes.INVALID_REFERENCE_DECLARATOR, reason, reportErrors);
                    return null;
                }
                current = modifier instanceof ReferenceSpecifier ? Kind.REFERENCE : Kind.POINTER;
                currentCv = modifier instanceof PointerSpecifier pointer ? pointer.qualifiers() : CvQualifiers.NONE;
                incomplete = false;
            }
            previous = modifier;
        }
        // Validate the completed result before creating derived graph nodes.
        // An unknown bound/component would already have stopped construction.
        if (functionResult && (current == Kind.ARRAY || current == Kind.FUNCTION)) {
            reportFunctionRestriction(graph, writer, occurrence, occurrence,
                previous == null ? baseLocation(graph, occurrence, occurrence) : previous,
                DiagnosticCodes.INVALID_FUNCTION_RESULT, resultReason(current), reportErrors);
            return null;
        }
        if (uninternable) return null;
        ComputedType type = base;
        for (final DeclaratorModifier modifier : modifiers) {
            switch (modifier) {
                case ArraySpecifier array -> {
                    type = array(writer, types, type, bounds.get(array));
                }
                case ReferenceSpecifier ignored -> {
                    final ComputedType reference = types.reference(type);
                    writer.addEdge(reference, type, Relation.TYPE_ELEMENT);
                    type = reference;
                }
                case FunctionSuffix function -> type = publishFunctionType(writer, types, type, clauses.get(function));
                case PointerSpecifier pointer -> {
                    final ComputedType qualified = types.pointer(type, model);
                    writer.addEdge(qualified, type, Relation.TYPE_ELEMENT);
                    type = qualify(writer, types, qualified, pointer.qualifiers());
                }
            }
        }
        return type;
    }

    private static String resultReason(final Kind kind) {
        return kind == Kind.ARRAY ? "ARRAY_RESULT" : "FUNCTION_RESULT";
    }

    private static Node baseLocation(final Graph graph, final Node occurrence, final Node fallback) {
        final Identifier identifier = switch (occurrence) {
            case Function function -> function.typeIdentifier().orElse(null);
            case Parameter parameter -> parameter.typeIdentifier().orElse(null);
            case CppTypeId id -> id.typeIdentifier().orElse(null);
            case Declarator declarator -> graph.parent(declarator).filter(Declaration.class::isInstance)
                .map(Declaration.class::cast).flatMap(Declaration::typeIdentifier).orElse(null);
            default -> null;
        };
        return identifier == null ? fallback : identifier;
    }

    private static void reportFunctionRestriction(final Graph graph, final Writer writer, final Node occurrence,
                                                  final Node site, final Node location, final String code,
                                                  final String reason, final boolean reportErrors) {
        // Call resolution must see positive invalidity even when the user
        // chooses not to materialize diagnostics. Unknown types do not set it.
        if (occurrence instanceof Function) writer.addProperty(occurrence, Properties.INVALID_FUNCTION_TYPE, true);
        report(graph, writer, site, location, code, reason, reportErrors);
    }

    private static ComputedType array(final Writer writer, final TypePool types, final ComputedType element,
                                      final BigInteger bound) {
        final var shape = types.arrayShape(element, bound);
        writer.addEdge(shape.type(), shape.element(), Relation.TYPE_ELEMENT);
        if (shape.type() != shape.unqualified()) {
            // Same dimensions and representation, but qualification is stripped
            // from the element type, not from a fictitious qualifier on the array.
            writer.addEdge(shape.type(), shape.unqualified(), Relation.TYPE_UNQUALIFIED);
            writer.addEdge(shape.unqualified(), shape.unqualifiedElement(), Relation.TYPE_ELEMENT);
        }
        return shape.type();
    }

    private static void report(final Graph graph, final Writer writer, final Node site, final Node location,
                               final String code, final String reason, final boolean enabled) {
        if (enabled) {
            DiagnosticCollector.publish(graph, writer, site, new Diagnostic(location.fragment().orElse(null),
                Diagnostic.Phase.SEMANTIC, Diagnostic.Severity.ERROR, code, List.of(reason)));
        }
    }

    private static ComputedType written(final Graph graph, final Writer writer, final TypePool types,
                                         final Node anchor, final String spelling) {
        return written(graph, writer, types, anchor, spelling, null);
    }

    private static ComputedType written(final Graph graph, final Writer writer, final TypePool types,
                                         final Node anchor, final String spelling, final ComputedType namedBase) {
        // New nodes retain expanded canonical spelling, old nodes may carry the
        // original written form. The same finite table validates either representation.
        final var lexed = CppLexer.lex(new StringSource(lexerSpelling(anchor, spelling)));
        if (!lexed.diagnostics().isEmpty()) {
            return null;
        }
        final var tokens = lexed.tokens();
        int index = 0;
        final var words = new ArrayList<CppToken.Kind>();
        String named = null;
        CvQualifiers baseQualifiers = CvQualifiers.NONE;
        while (CppBaseTypeSpecifiers.fundamental(tokens.get(index).kind()) || qualifier(tokens.get(index).kind()) != CvQualifiers.NONE
            || named == null && words.isEmpty() && tokens.get(index).kind() == CppToken.Kind.IDENTIFIER) {
            final CppToken token = tokens.get(index++);
            final CvQualifiers item = qualifier(token.kind());
            if (item != CvQualifiers.NONE) {
                if (baseQualifiers.includes(item)) {
                    return null; // malformed legacy written syntax is not type evidence
                }
                baseQualifiers = baseQualifiers.union(item);
            } else if (token.kind() == CppToken.Kind.IDENTIFIER) {
                named = token.nameSpelling();
            } else {
                words.add(token.kind());
            }
        }
        final String name = named == null ? CppBaseTypeSpecifiers.fundamentalName(words).orElse(null)
            : words.isEmpty() ? named : null;
        if (name == null) {
            return null;
        }
        final List<CvQualifiers> pointers = new ArrayList<>();
        while (index < tokens.size() - 1) {
            if (tokens.get(index++).kind() != CppToken.Kind.STAR) {
                return null;
            }
            CvQualifiers qualifiers = CvQualifiers.NONE;
            CvQualifiers item;
            while ((item = qualifier(tokens.get(index).kind())) != CvQualifiers.NONE) {
                if (qualifiers.includes(item)) {
                    return null;
                }
                qualifiers = qualifiers.union(item);
                index++;
            }
            pointers.add(qualifiers);
        }
        // A simple reference alias keeps its referent and ignores added cv
        // on the alias itself. A written star cannot be a pointer to it.
        if (namedBase != null && namedBase.kind() == Kind.REFERENCE) {
            return pointers.isEmpty() ? namedBase : null;
        }
        final var model = TypePool.model(graph, anchor);
        final ComputedType qualifiedBase = qualifyDeclarationBase(writer, types, namedBase == null
            ? base(graph, writer, types, anchor, name, model) : namedBase, baseQualifiers);
        return lift(writer, types, qualifiedBase, pointers, model);
    }

    private static CvQualifiers qualifier(final CppToken.Kind kind) {
        return switch (kind) {
            case CONST -> CvQualifiers.CONST;
            case VOLATILE -> CvQualifiers.VOLATILE;
            default -> CvQualifiers.NONE;
        };
    }

    private static String lexerSpelling(final Node anchor, final String spelling) {
        if (anchor.property(Properties.NORMALIZED_TYPE_SPELLING).isEmpty()) {
            return spelling; // Historical source text must obey the ordinary source policy.
        }
        // Canonical identifier metadata already denotes decoded Unicode identities.
        // Re-encode those identities as source UCNs for this internal lexer only;
        // accepting a raw non-ASCII identifier in the user's source is a separate rule.
        final var encoded = new StringBuilder();
        spelling.codePoints().forEach(point -> {
            if (point <= 0x7f) {
                encoded.appendCodePoint(point);
            } else {
                encoded.append(String.format(Locale.ROOT, point <= 0xffff ? "\\u%04X" : "\\U%08X", point));
            }
        });
        return encoded.toString();
    }

    private static ComputedType lift(final Writer writer, final TypePool types,
                                     final ComputedType base, final List<CvQualifiers> levels, final CppTargetDataModel model) {
        ComputedType type = base;
        for (final CvQualifiers level : levels) {
            if (type == null) {
                break;
            }
            final ComputedType pointer = types.pointer(type, model);
            writer.addEdge(pointer, type, Relation.TYPE_ELEMENT);
            type = qualify(writer, types, pointer, level);
        }
        return type;
    }

    private static ComputedType qualify(final Writer writer, final TypePool types,
                                        final ComputedType base, final CvQualifiers qualifiers) {
        if (base == null || qualifiers == CvQualifiers.NONE) {
            return base;
        }
        final var result = types.qualify(base, qualifiers);
        final ComputedType qualified = result.type();
        // Same semantic shape and target representation, with a different
        // cv set at this one level. The pointee may itself remain qualified.
        writer.addEdge(qualified, result.unqualified(), Relation.TYPE_UNQUALIFIED);
        if (qualified.kind() == Kind.POINTER) {
            writer.addEdge(qualified, result.related(), Relation.TYPE_ELEMENT);
        } else if (qualified.kind() == Kind.CLASS) {
            writer.addEdge(qualified, result.related(), Relation.TYPE_DECLARATION);
        }
        return qualified;
    }

    private static ComputedType base(final Graph graph, final Writer writer, final TypePool types,
                                     final Node anchor, final String name, final CppTargetDataModel model) {
        return switch (name) {
            case "int" -> types.builtin(Kind.INT, model);
            case "unsigned int" -> types.builtin(Kind.UNSIGNED_INT, model);
            case "long" -> types.builtin(Kind.LONG, model);
            case "unsigned long" -> types.builtin(Kind.UNSIGNED_LONG, model);
            case "short" -> types.builtin(Kind.SHORT, model);
            case "unsigned short" -> types.builtin(Kind.UNSIGNED_SHORT, model);
            case "char" -> types.builtin(Kind.CHAR, model);
            case "signed char" -> types.builtin(Kind.SIGNED_CHAR, model);
            case "unsigned char" -> types.builtin(Kind.UNSIGNED_CHAR, model);
            case "wchar_t" -> types.builtin(Kind.WCHAR_T, model);
            case "float" -> types.builtin(Kind.FLOAT, model);
            case "long double" -> types.builtin(Kind.LONG_DOUBLE, model);
            case "bool" -> types.builtin(Kind.BOOL, model);
            case "void" -> types.builtin(Kind.VOID, model);
            case "double" -> types.builtin(Kind.DOUBLE, model);
            default -> {
                final CppClass clazz = lookupClass(graph, anchor, name);
                yield clazz == null ? null : classType(graph, writer, types, clazz);
            }
        };
    }

    private static ComputedType classType(final Graph graph, final Writer writer, final TypePool types,
                                          final Node clazz) {
        final Node anchor = ClassNameIndex.anchor(graph, clazz);
        if (anchor == null) return null;
        final ComputedType type = types.clazz(anchor, TypePool.model(graph, anchor));
        writer.addEdge(type, anchor, Relation.TYPE_DECLARATION);
        return type;
    }

    private static CppClass lookupClass(final Graph graph, final Node anchor, final String name) {
        // Historical nodes without a separate type identifier use the same
        // conservative prefix rule, never a guessed physical offset.
        final var seen = Collections.newSetFromMap(new IdentityHashMap<Scope, Boolean>());
        for (Scope scope = graph.parent(anchor).flatMap(graph::scope).orElse(null);
             scope != null && seen.add(scope); scope = enclosing(graph, scope)) {
            final var visible = new ArrayList<Node>();
            for (final var edge : graph.edges(scope)) {
                final Node declaration = edge.node();
                if (edge.relation() != Relation.DECLARES
                    || declaration.property(Properties.NAME).filter(name::equals).isEmpty()) continue;
                final var position = DeclarationVisibility.at(graph, declaration, anchor, false);
                if (position == DeclarationVisibility.UNKNOWN) return null;
                if (position == DeclarationVisibility.VISIBLE) visible.add(declaration);
            }
            if (!visible.isEmpty()) {
                return ClassNameIndex.target(graph, scope, visible, anchor).filter(CppClass.class::isInstance)
                    .map(CppClass.class::cast).orElse(null);
            }
        }
        return null;
    }

    private static Scope enclosing(final Graph graph, final Scope scope) {
        final var parents = graph.edges(scope).stream().filter(edge -> edge.relation() == Relation.PARENT_SCOPE)
            .map(edge -> (Scope) edge.node()).toList();
        return parents.size() == 1 ? parents.getFirst() : null;
    }
}
