/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.cpp.CppLexer;
import com.kniazkov.cpg.parser.cpp.CppToken;
import com.kniazkov.cpg.parser.cpp.CppTargetDataModel;
import com.kniazkov.cpg.tree.AlternativeNode;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.ComputedType.Kind;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Parameter;
import com.kniazkov.cpg.tree.PointerSpecifier;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Scope;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;

/** Computes declaration, parameter and function-result types on a prepared scope graph. */
public final class DeclarationTypePass implements Pass {

    private final TypePool pool;
    private final Node subtree;

    /** Creates an isolated run over the entire input graph. */
    public DeclarationTypePass() {
        this(null, null);
    }

    DeclarationTypePass(final TypePool pool, final Node subtree) {
        this.pool = pool;
        this.subtree = subtree;
    }

    @Override
    public void run(final Graph graph, final Writer writer) {
        final var pending = new ArrayDeque<Node>();
        final TypePool types = subtree == null ? new TypePool() : pool;
        pending.push(subtree == null ? graph.root() : subtree);
        while (!pending.isEmpty()) {
            final Node node = pending.pop();
            final ComputedType type = switch (node) {
                case Declarator declarator -> declaratorType(graph, writer, types, declarator);
                case Parameter parameter -> written(graph, writer, types, parameter, parameter.typeSpelling());
                case Function function -> written(graph, writer, types, function, function.returnTypeName());
                case CppClass clazz -> classType(graph, writer, types, clazz);
                default -> null;
            };
            if (type != null) {
                writer.addEdge(node, type, Relation.HAS_TYPE);
            }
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

    private static ComputedType declaratorType(final Graph graph, final Writer writer, final TypePool types,
                                              final Declarator declarator) {
        if (!(graph.parent(declarator).orElse(null) instanceof Declaration declaration)
            || declaration.isConst() || declarator.pointers().stream().anyMatch(PointerSpecifier::isConst)) {
            return null;
        }
        final var model = TypePool.model(graph, declaration);
        return lift(writer, types, base(graph, writer, types, declaration, declaration.typeName(), model),
            declarator.pointers().size(), model);
    }

    private static ComputedType written(final Graph graph, final Writer writer, final TypePool types,
                                         final Node anchor, final String spelling) {
        // Reuse the lexer for written headers so trivia and physical line splices do not change a type.
        final var tokens = CppLexer.lex(new StringSource(spelling)).tokens();
        final CppToken first = tokens.getFirst();
        int pointers = 0;
        for (int index = 1; index < tokens.size() - 1; index++) {
            if (tokens.get(index).kind() != CppToken.Kind.STAR) {
                return null;
            }
            pointers++;
        }
        final var model = TypePool.model(graph, anchor);
        return lift(writer, types, base(graph, writer, types, anchor, first.nameSpelling(), model), pointers, model);
    }

    private static ComputedType lift(final Writer writer, final TypePool types,
                                     final ComputedType base, final int levels, final CppTargetDataModel model) {
        ComputedType type = base;
        for (int level = 0; type != null && level < levels; level++) {
            final ComputedType pointer = types.pointer(type, model);
            writer.addEdge(pointer, type, Relation.TYPE_ELEMENT);
            type = pointer;
        }
        return type;
    }

    private static ComputedType base(final Graph graph, final Writer writer, final TypePool types,
                                     final Node anchor, final String name, final CppTargetDataModel model) {
        return switch (name) {
            case "int" -> types.builtin(Kind.INT, model);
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
                                          final CppClass clazz) {
        final ComputedType type = types.clazz(clazz, TypePool.model(graph, clazz));
        writer.addEdge(type, clazz, Relation.TYPE_DECLARATION);
        return type;
    }

    private static CppClass lookupClass(final Graph graph, final Node anchor, final String name) {
        // The written type appears before the name being declared, even for a multi-declarator group.
        final var range = anchor.fragment().orElse(null);
        if (range == null) {
            return null;
        }
        final var seen = Collections.newSetFromMap(new IdentityHashMap<Scope, Boolean>());
        for (Scope scope = graph.parent(anchor).flatMap(graph::scope).orElse(null);
             scope != null && seen.add(scope); scope = enclosing(graph, scope)) {
            Node found = null;
            for (final var edge : graph.edges(scope)) {
                final Node declaration = edge.node();
                if (edge.relation() != Relation.DECLARES
                    || !declaration.property(Properties.NAME).filter(name::equals).isPresent()) {
                    continue;
                }
                final var point = graph.property(declaration, Properties.DECLARATION_OFFSET);
                if (point.isEmpty()) {
                    return null;
                }
                if (point.orElseThrow() <= range.begin().offset()) {
                    if (found != null) {
                        return null;
                    }
                    found = declaration;
                }
            }
            if (found != null) {
                return found instanceof CppClass clazz ? clazz : null;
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
