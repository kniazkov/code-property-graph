/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.DeclarationKind;
import com.kniazkov.cpg.graph.IdentifierReservation;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.cpp.CppLexer;
import com.kniazkov.cpg.parser.cpp.CppToken;
import com.kniazkov.cpg.parser.cpp.CppToken.Kind;
import com.kniazkov.cpg.tree.AlternativeNode;
import com.kniazkov.cpg.tree.Constructor;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.FunctionSuffix;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Parameter;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Scope;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.StorageClass;
import com.kniazkov.cpg.tree.SyntaxError;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.HashSet;
import java.util.Collections;
import java.util.Set;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Registers declarations in already-computed lexical scopes, without resolving any name uses. */
public final class DeclarationPass implements Pass {

    private final boolean diagnose;
    private final boolean deferClassDiagnostics;

    public DeclarationPass() {
        this(true);
    }

    DeclarationPass(final boolean diagnose) {
        this(diagnose, false);
    }

    DeclarationPass(final boolean diagnose, final boolean deferClassDiagnostics) {
        this.diagnose = diagnose;
        this.deferClassDiagnostics = deferClassDiagnostics;
    }

    @Override
    public void run(final Graph input, final Writer writer) {
        final Map<StringSource, List<CppToken>> tokens = new IdentityHashMap<>();
        final var pending = new ArrayDeque<Node>();
        final List<Node> occurrences = new ArrayList<>();
        final Set<Node> damaged = Collections.newSetFromMap(new IdentityHashMap<>());
        final Map<Scope, Map<String, List<CppClass>>> classGroups = new IdentityHashMap<>();
        pending.push(input.root());
        while (!pending.isEmpty()) {
            final Node node = pending.pop();
            if (node instanceof SyntaxError) {
                // Mark this path once. A damaged slot must not make its valid
                // siblings lose their classification, but its enclosing body
                // cannot be asserted to be a complete definition.
                Node ancestor = node;
                while (ancestor != null && damaged.add(ancestor)) {
                    ancestor = input.parent(ancestor).orElse(null);
                }
            }
            // A recovered slot is not a declared entity. Only valid declarators
            // inherit the explicit specifiers from their single structural group.
            if (diagnose) {
                checkParameterScope(input, writer, node);
                checkControlledScope(input, writer, node);
            }
            if (node instanceof Declarator) {
                input.parent(node).filter(Declaration.class::isInstance).map(Declaration.class::cast).ifPresent(group -> {
                    group.storageClass().ifPresent(storage -> writer.addProperty(node, Properties.STORAGE_CLASS, storage.name()));
                    // These describe the shared base, not the outermost pointer
                    // itself. Qualified computed types remain a separate pass.
                    if (group.isConst()) {
                        writer.addProperty(node, Properties.BASE_CONST, true);
                    }
                    if (group.isVolatile()) {
                        writer.addProperty(node, Properties.BASE_VOLATILE, true);
                    }
                    if (group.isTypedef()) {
                        writer.addProperty(node, Properties.TYPEDEF, true);
                    }
                });
            }
            // An inline class child is actual syntax and opens a body scope,
            // but this stage does not give it a named declaration claim.
            final Optional<String> name = node instanceof CppClass clazz && PendingInlineClassNames.isInline(input,clazz)
                ? Optional.empty() : name(node);
            if (name.isPresent()) {
                occurrences.add(node);
                final IdentifierReservation reservation = reservation(name.orElseThrow(), declarationContext(input, node));
                if (reservation != null) {
                    // Observation only: C++03 does not require a diagnostic.
                    // Reserved implementation names remain ordinary identifier tokens.
                    writer.addProperty(node, Properties.IDENTIFIER_RESERVATION, reservation.name());
                }
                // A function and class declare their names in the enclosing scope, not their own.
                final var declarationScope = node instanceof Function && ControlledScopeRules.controlledPrototype(input, node)
                    ? input.scope(node).flatMap(own -> input.edges(own).stream()
                        .filter(edge -> edge.relation() == Relation.PARENT_SCOPE)
                        .map(edge -> (com.kniazkov.cpg.tree.Scope) edge.node()).findFirst())
                    : input.parent(node).flatMap(input::scope);
                declarationScope.ifPresent(owner -> {
                    writer.addEdge(owner, node, Relation.DECLARES);
                    if (diagnose && !deferClassDiagnostics && node instanceof CppClass clazz) {
                        classGroups.computeIfAbsent(owner, ignored -> new java.util.HashMap<>())
                            .computeIfAbsent(clazz.name(), ignored -> new ArrayList<>()).add(clazz);
                    }
                    point(node, name.orElseThrow(), tokens).ifPresent(offset ->
                        writer.addProperty(node, Properties.DECLARATION_OFFSET, offset));
                });
            }
            final List<? extends Node> alternatives = node instanceof AlternativeNode choice
                ? choice.alternatives() : List.of();
            final var roles = new ArrayList<>(node.type().children());
            for (final var role : roles.reversed()) {
                for (final Node child : node.children(role.tag()).reversed()) {
                    if (alternatives.stream().noneMatch(candidate -> candidate == child)) {
                        pending.push(child);
                    }
                }
            }
        }
        // The traversal has now seen every recovery node in the active tree.
        // Classification does not merge entities, even when their spellings coincide.
        for (final Node occurrence : occurrences) {
            final DeclarationKind kind = classify(input, occurrence, damaged);
            if (kind != null) {
                writer.addProperty(occurrence, Properties.DECLARATION_KIND, kind.name());
            }
        }
        if (diagnose) {
            for (final Node occurrence : occurrences) {
                if (occurrence instanceof CppClass clazz) ClassTypedefRedeclarations.diagnose(input,writer,clazz,damaged,tokens);
            }
        }
        if (diagnose && !deferClassDiagnostics) {
            classGroups.values().forEach(names -> names.values().forEach(group ->
                diagnoseClassGroup(input, writer, group, damaged, tokens)));
        }
    }

    static void diagnoseClassGroup(final Graph graph, final Writer writer, final List<CppClass> group,
                                            final Set<Node> damaged,
                                            final Map<StringSource, List<CppToken>> tokens) {
        if (group.size() < 2) return;
        final var ordered = ClassNameIndex.ordered(graph, group);
        if (ordered.isEmpty()) return;
        final CppClass first = ordered.getFirst();
        if (damaged.contains(first)) return;
        boolean definition = first.isDefinition();
        for (final CppClass occurrence : ordered.subList(1, ordered.size())) {
            // No assertion about a malformed prefix; keep the genuine recovery instead.
            if (damaged.contains(occurrence)) return;
            final String code;
            if (!ClassNameIndex.compatible(first, occurrence)) {
                code = DiagnosticCodes.CONFLICTING_CLASS_KEY;
            } else if (occurrence.isDefinition() && definition) {
                code = DiagnosticCodes.DUPLICATE_CLASS_DEFINITION;
            } else {
                definition |= occurrence.isDefinition();
                continue;
            }
            DiagnosticCollector.publish(graph, writer, occurrence, new Diagnostic(classNameFragment(occurrence, tokens),
                Diagnostic.Phase.SEMANTIC, Diagnostic.Severity.ERROR, code, List.of(occurrence.name())));
        }
    }

    static Fragment classNameFragment(final CppClass occurrence,
                                               final Map<StringSource, List<CppToken>> tokens) {
        final Fragment range = occurrence.fragment().orElse(null);
        if (range == null || !(range.source() instanceof StringSource source)) return range;
        final var physical = tokens.computeIfAbsent(source, item -> CppLexer.lex(item).tokens());
        final int start = firstToken(physical, range.begin().offset());
        if (start + 1 < physical.size()) {
            final CppToken key = physical.get(start);
            final CppToken name = physical.get(start + 1);
            // The directly written keyword and following identifier prove the
            // exact site. Expanded/mismatched spelling retains the real range.
            if (key.fragment().begin().offset() == range.begin().offset()
                && key.kind().name().equals(occurrence.key().name())
                && name.kind() == Kind.IDENTIFIER && name.nameSpelling().equals(occurrence.name())
                && name.fragment().end().offset() <= range.end().offset()) return name.fragment();
        }
        return range;
    }

    private static void checkParameterScope(final Graph graph, final Writer writer, final Node node) {
        if (node instanceof Function || node instanceof Constructor
            || node instanceof FunctionSuffix suffix && ParameterScopeRules.recursive(graph, suffix)) {
            if (node instanceof Function function && ParameterScopeRules.redeclaresParameter(graph, function)) {
                reportScopeConflict(graph, writer, function, DiagnosticCodes.PARAMETER_REDECLARATION, function.name());
            }
            final Set<String> seen = new HashSet<>();
            for (final Parameter parameter : ParameterScopeRules.parameters(node)) {
                parameter.name().ifPresent(name -> {
                    if (!seen.add(name)) {
                        reportScopeConflict(graph, writer, parameter, DiagnosticCodes.DUPLICATE_PARAMETER_NAME, name);
                    }
                });
            }
        } else if (node instanceof Declarator declarator && ParameterScopeRules.redeclaresParameter(graph, declarator)) {
            reportScopeConflict(graph, writer, declarator, DiagnosticCodes.PARAMETER_REDECLARATION, declarator.name());
        }
    }

    private static void checkControlledScope(final Graph graph, final Writer writer, final Node node) {
        if (node instanceof Declarator declarator) {
            if (ControlledScopeRules.redeclaresInitializer(graph, declarator)) {
                reportScopeConflict(graph, writer, declarator, DiagnosticCodes.CONDITION_REDECLARATION, declarator.name());
            } else if (ControlledScopeRules.redeclaresHeader(graph, declarator)) {
                reportScopeConflict(graph, writer, declarator, DiagnosticCodes.CONTROLLED_REDECLARATION, declarator.name());
            }
        }
    }

    private static void reportScopeConflict(final Graph graph, final Writer writer, final Node anchor,
                                                final String code, final String name) {
        // Retain both written declarations, but diagnose the conflicting occurrence.
        DiagnosticCollector.publish(graph, writer, anchor, new Diagnostic(anchor.fragment().orElse(null),
            Diagnostic.Phase.SEMANTIC, Diagnostic.Severity.ERROR, code, List.of(name)));
    }

    private static Node declarationContext(final Graph input, final Node node) {
        final Node parent = input.parent(node).orElse(null);
        // An object name belongs to the enclosing declaration's context, not to
        // the grouping node. The current grammar has global, class and block scopes.
        return node instanceof Declarator && parent instanceof Declaration
            ? input.parent(parent).orElse(null) : parent;
    }

    private static IdentifierReservation reservation(final String name, final Node context) {
        // Use the canonical identifier, not the written macro/UCN spelling.
        // Uppercase here is the fixed basic-source-character range, not a host
        // Unicode or locale-dependent notion of uppercase.
        if (name.contains("__") || name.length() > 1 && name.charAt(0) == '_'
            && name.charAt(1) >= 'A' && name.charAt(1) <= 'Z') {
            return IdentifierReservation.RESERVED_FOR_ANY_USE;
        }
        if (name.startsWith("_")) {
            if (context == null) {
                // A detached subtree may not prove which namespace owns it.
                return null;
            }
            if (context instanceof TranslationUnit) {
                return IdentifierReservation.RESERVED_IN_GLOBAL_NAMESPACE;
            }
        }
        return IdentifierReservation.NOT_RESERVED_BY_SPELLING;
    }

    private static DeclarationKind classify(final Graph input, final Node node, final Set<Node> damaged) {
        if (damaged.contains(node)) {
            return null;
        }
        return switch (node) {
            case Function function -> function.bodyOptional().isPresent()
                ? DeclarationKind.DEFINITION : DeclarationKind.DECLARATION_ONLY;
            case Constructor ignored -> DeclarationKind.DEFINITION;
            case CppClass clazz -> clazz.isDefinition()
                ? DeclarationKind.TYPE_DEFINITION : DeclarationKind.TYPE_DECLARATION;
            case Parameter ignored -> parameterKind(ParameterScopeRules.callableOwner(input, node), damaged);
            case Declarator declarator -> objectKind(input, declarator);
            default -> null;
        };
    }

    private static DeclarationKind parameterKind(final Node owner, final Set<Node> damaged) {
        if (owner == null || damaged.contains(owner)) {
            return null;
        }
        return switch (owner) {
            case Function function -> function.bodyOptional().isPresent()
                ? DeclarationKind.DEFINITION : DeclarationKind.DECLARATION_ONLY;
            case Constructor ignored -> DeclarationKind.DEFINITION;
            case FunctionSuffix ignored -> DeclarationKind.DECLARATION_ONLY;
            default -> null;
        };
    }

    private static DeclarationKind objectKind(final Graph input, final Declarator node) {
        final Node parent = input.parent(node).orElse(null);
        if (!(parent instanceof Declaration group)) {
            return null;
        }
        if (group.isTypedef()) {
            return DeclarationKind.TYPE_ALIAS;
        }
        // The innermost (last applied) function modifier is a written function
        // declaration, not an object definition. Common callable construction is #607.
        if (!node.modifiers().isEmpty() && node.modifiers().getLast() instanceof FunctionSuffix) {
            return DeclarationKind.DECLARATION_ONLY;
        }
        final StorageClass storage = group.storageClass().orElse(null);
        // In-class static members are declarations even when an initializer is
        // permitted. The external defining occurrence is a distinct later task.
        if (storage == StorageClass.STATIC && input.parent(group).orElse(null) instanceof CppClass) {
            return DeclarationKind.DECLARATION_ONLY;
        }
        return storage == StorageClass.EXTERN && node.initializer().isEmpty()
            ? DeclarationKind.DECLARATION_ONLY : DeclarationKind.DEFINITION;
    }

    private static Optional<String> name(final Node node) {
        return switch (node) {
            case Declarator declarator -> Optional.of(declarator.name());
            case CppClass clazz -> Optional.of(clazz.name());
            case Function function -> Optional.of(function.name());
            case Constructor ctor -> Optional.of(ctor.name());
            case Parameter parameter -> parameter.name();
            default -> Optional.empty();
        };
    }

    private static Optional<Integer> point(final Node node, final String name,
                                           final Map<StringSource, List<CppToken>> cache) {
        final Fragment range = node.fragment().orElse(null);
        if (range == null || !(range.source() instanceof StringSource source)) {
            return Optional.empty();
        }
        if (node instanceof Function function && function.aliasDeclarator().isPresent()) {
            return function.aliasDeclarator().orElseThrow().fragment()
                .filter(piece -> piece.source() == source).map(piece -> piece.end().offset());
        }
        if (node instanceof Function function && function.declarator().isPresent()) {
            // The name may be nested inside grouping and the real header ends
            // after a different suffix. Never guess its boundary from a name token.
            return function.declarator().orElseThrow().fragment().map(piece -> piece.end().offset());
        }
        if (node instanceof Parameter parameter && parameter.declarator().isPresent()) {
            // A grouped name is not necessarily the last token. Its point of
            // declaration follows the complete direct-declarator, not a name
            // guessed by re-lexing the physical text.
            return parameter.defaultArgument().isPresent() ? parameter.declarator().orElseThrow().fragment()
                .filter(piece -> piece.source() == source).map(piece -> piece.end().offset()) : Optional.of(range.end().offset());
        }
        if (node instanceof Declarator declarator
            && declarator.modifiers().stream().anyMatch(FunctionSuffix.class::isInstance)) {
            // Logical NameOrder always covers the complete written suffix chain.
            // An initializer or macro expansion can make a guessed physical end
            // inaccurate; leave physical fallback absent rather than bind early.
            return declarator.initializer().isEmpty() ? Optional.of(range.end().offset()) : Optional.empty();
        }
        // Reuse the same physical token coordinates even when a name spans a line splice.
        final List<CppToken> tokens = cache.computeIfAbsent(source, input -> CppLexer.lex(input).tokens());
        final int start = firstToken(tokens, range.begin().offset());
        final int end = firstToken(tokens, range.end().offset());
        for (int index = start; index < end; index++) {
            final CppToken token = tokens.get(index);
            if (token.kind() != Kind.IDENTIFIER || !token.nameSpelling().equals(name)) {
                continue;
            }
            if (node instanceof Function || node instanceof Constructor) {
                // The result type can have the same spelling; only the name opens the parameter list.
                if (index + 1 < end && tokens.get(index + 1).kind() == Kind.LEFT_PAREN) {
                    return callablePoint(tokens, index + 1, end);
                }
            } else if (node instanceof Parameter parameter && parameter.defaultArgument().isPresent()) {
                // The name is no longer the last token of the whole parameter.
                // A directly written '=' proves its preceding declarator end.
                final var expression = parameter.defaultArgument().orElseThrow().fragment().orElse(null);
                if (expression != null && expression.source() == source && index + 1 < end
                    && tokens.get(index + 1).kind() == Kind.ASSIGN
                    && tokens.get(index + 1).fragment().end().offset() <= expression.begin().offset()) {
                    return Optional.of(token.fragment().end().offset());
                }
            } else if (!(node instanceof Parameter) || index + 1 == end) {
                // In this grammar variable declarators end at their names, before initialization.
                return Optional.of(token.fragment().end().offset());
            }
        }
        return Optional.empty();
    }

    /** The actual directly written object name, or its real expanded range. */
    static Fragment objectNameFragment(final Graph graph, final Declarator declarator) {
        final Fragment range = declarator.fragment().orElse(null);
        if (range == null || !(range.source() instanceof StringSource source)) return range;
        final Integer end = graph.property(declarator, Properties.DECLARATION_OFFSET).orElse(null);
        if (end == null) return range;
        final var tokens = CppLexer.lex(source).tokens();
        final int start = firstToken(tokens, range.begin().offset());
        final int limit = firstToken(tokens, range.end().offset());
        for (int index = start; index < limit; index++) {
            final CppToken token = tokens.get(index);
            if (token.kind() == Kind.IDENTIFIER && token.nameSpelling().equals(declarator.name())
                && token.fragment().end().offset() == end && end <= range.end().offset()) return token.fragment();
        }
        // A macro can replace the physical name. Do not invent a token
        // position from the length of the generated spelling.
        return range;
    }

    private static Optional<Integer> callablePoint(final List<CppToken> tokens, final int start, final int end) {
        int depth = 0;
        for (int index = start; index < end; index++) {
            final CppToken token = tokens.get(index);
            if (token.kind() == Kind.LEFT_PAREN) {
                depth++;
            } else if (token.kind() == Kind.RIGHT_PAREN && --depth == 0) {
                final CppToken last = index + 1 < end && tokens.get(index + 1).kind() == Kind.CONST
                    ? tokens.get(index + 1) : token;
                return Optional.of(last.fragment().end().offset());
            }
        }
        return Optional.empty();
    }

    private static int firstToken(final List<CppToken> tokens, final int offset) {
        int low = 0;
        int high = tokens.size();
        while (low < high) {
            final int middle = (low + high) >>> 1;
            if (tokens.get(middle).fragment().begin().offset() < offset) {
                low = middle + 1;
            } else {
                high = middle;
            }
        }
        return low;
    }
}
