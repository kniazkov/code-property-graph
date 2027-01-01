/*
 * Copyright 2027 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.DeclarationKind;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.cpp.CppBaseTypeSpecifiers;
import com.kniazkov.cpg.parser.cpp.CppLexer;
import com.kniazkov.cpg.parser.cpp.CppToken;
import com.kniazkov.cpg.tree.AlternativeNode;
import com.kniazkov.cpg.tree.ElaboratedHeader;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.FunctionSuffix;
import com.kniazkov.cpg.tree.Identifier;
import com.kniazkov.cpg.tree.MetadataSource;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Parameter;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Scope;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.SyntaxError;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Actual direct global callable context and written header position; not a declaration claim. */
final class ElaboratedHeaderWitness {
    private ElaboratedHeaderWitness() { }

    /** Return precedes the function name; parameters have their actual suffix slot index. */
    record Site(TranslationUnit unit, Function function, Scope owner, int slot, Identifier token) { }

    /** Even malformed marked syntax must not fall back to ordinary lookup. */
    static Optional<String> key(final Graph graph, final Identifier token) {
        final Node parent = graph.parent(token).orElse(null);
        return switch (parent) {
            case Function function when function.typeIdentifier().orElse(null) == token -> function.elaboratedClassKey();
            case Parameter parameter when parameter.typeIdentifier().orElse(null) == token -> parameter.elaboratedClassKey();
            default -> Optional.empty();
        };
    }

    record Marked(Function function, int slot, Identifier token) { }

    /** Cheap syntactic enumeration, also used to detect a preceding malformed marked slot. */
    static List<Marked> marked(final Function function) {
        final var result = new ArrayList<Marked>();
        if (function.elaboratedClassKey().isPresent()) function.typeIdentifier().ifPresent(t -> result.add(new Marked(function,-1,t)));
        final var parameters = function.parameters();
        for (int i=0; i<parameters.size(); i++) {
            final Parameter p = parameters.get(i);
            if (p.elaboratedClassKey().isPresent() && p.typeIdentifier().isPresent()) {
                result.add(new Marked(function,i,p.typeIdentifier().orElseThrow()));
            }
        }
        return result;
    }

    static Site actual(final Graph graph, final Identifier token) {
        final String key = key(graph, token).orElse(null);
        if (!ElaboratedHeader.validKey(key)) return null;
        return position(graph, token);
    }

    /** Exact position for a written marked or ordinary base in the same direct header. */
    static Site position(final Graph graph, final Identifier token) {
        final String key = key(graph, token).orElse(null);
        if (!modern(graph, token, false)) return null;
        final Node holder = graph.parent(token).orElse(null);
        final Function function;
        final int slot;
        if (holder instanceof Function f) {
            function = f; slot = -1;
        } else if (holder instanceof Parameter p && ParameterScopeRules.callableOwner(graph, p) instanceof Function f) {
            function = f;
            slot = function.parameters().indexOf(p);
            if (slot < 0 || !ElaboratedHeader.directParameter(p.declarator().orElse(null))) return null;
        } else return null;
        if (!(graph.parent(function).orElse(null) instanceof TranslationUnit unit)
            || !unit.declarationSequenceKnown() || !unit.declarations().contains(function)
            || !ElaboratedHeader.directFunction(function.declarator().orElse(null), function.isMethodConst())
            || function.aliasDeclarator().isPresent() || !modern(graph, function, true)) return null;
        final Node scopeNode = ClassNameIndex.single(graph, unit, Relation.HAS_SCOPE);
        final Node functionNode = ClassNameIndex.single(graph, function, Relation.HAS_SCOPE);
        if (!(scopeNode instanceof Scope owner) || !(functionNode instanceof Scope parameterScope)
            || ClassNameIndex.scopeSyntax(graph, owner) != unit || ClassNameIndex.scopeSyntax(graph, parameterScope) != function
            || !graph.incoming(function, Relation.DECLARES).equals(Set.of(owner))
            || graph.declarationKind(function).orElse(null) != (function.bodyOptional().isPresent()
                ? DeclarationKind.DEFINITION : DeclarationKind.DECLARATION_ONLY)
            || ClassNameIndex.single(graph, parameterScope, Relation.PARENT_SCOPE) != owner
            || !graph.edges(owner).stream().filter(e -> e.relation() == Relation.PARENT_SCOPE).toList().isEmpty()
            || !ClassNameIndex.exactLocalPath(graph, token, owner)) return null;
        final FunctionSuffix suffix = function.suffix().orElse(null);
        if (suffix == null || graph.parent(suffix).orElse(null) != function.declarator().orElseThrow()
            || ParameterScopeRules.suffixOwner(graph, suffix) != function
            || !inside(function, suffix) || !inside(function.declarator().orElseThrow(),suffix)
            || !undamaged(function.declarator().orElseThrow(),true)
            || function.bodyOptional().filter(body -> !undamaged(body,false)).isPresent()) return null;
        if (holder instanceof Parameter p && graph.parent(p).orElse(null) != suffix) return null;

        final int name = function.property(Properties.TOKEN_ORDINAL).orElseThrow();
        final int end = function.property(Properties.DECLARATION_ORDER).orElseThrow();
        final Identifier result = function.typeIdentifier().orElse(null);
        if (result != null && (!modern(graph, result, false) || graph.parent(result).orElse(null) != function
            || !inside(function, result) || function.declarator().orElseThrow().fragment().isEmpty()
            || result.fragment().orElseThrow().end().offset() > function.declarator().orElseThrow().fragment().orElseThrow().begin().offset()
            || result.property(Properties.TOKEN_ORDINAL).orElseThrow() >= name)) return null;
        if (result == null && !fundamental(function.baseName().orElse(""))) return null;
        int previous = name;
        int previousEnd = suffix.fragment().orElseThrow().begin().offset();
        final Set<String> names = new HashSet<>();
        final Set<Node> named = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (final Parameter p : suffix.parameters()) {
            if (graph.parent(p).orElse(null) != suffix || ParameterScopeRules.callableOwner(graph, p) != function
                || !inside(suffix, p) || p.fragment().orElseThrow().begin().offset() < previousEnd) return null;
            previousEnd = p.fragment().orElseThrow().end().offset();
            final Identifier base = p.typeIdentifier().orElse(null);
            if (base != null) {
                if (!modern(graph, base, false) || graph.parent(base).orElse(null) != p || !inside(p, base)) return null;
                final int ordinal = base.property(Properties.TOKEN_ORDINAL).orElseThrow();
                if (ordinal <= previous || ordinal >= end) return null;
                previous = ordinal;
            } else if (!fundamental(p.typeName())) return null;
            if (p.name().isPresent()) {
                if (!modern(graph, p, true) || !names.add(p.name().orElseThrow())
                    || !graph.incoming(p, Relation.DECLARES).equals(Set.of(parameterScope))
                    || graph.declarationKind(p).orElse(null) != (function.bodyOptional().isPresent()
                        ? DeclarationKind.DEFINITION : DeclarationKind.DECLARATION_ONLY)) return null;
                final int ordinal = p.property(Properties.TOKEN_ORDINAL).orElseThrow();
                final int boundary = p.property(Properties.DECLARATION_ORDER).orElseThrow();
                if (ordinal <= previous || boundary >= end) return null;
                previous = boundary;
                named.add(p);
            } else if (p.property(Properties.TOKEN_ORDINAL).isPresent() || graph.property(p, Properties.TOKEN_ORDINAL).isPresent()
                || graph.property(p, Properties.DECLARATION_ORDER).isPresent() || !graph.incoming(p, Relation.DECLARES).isEmpty()
                || graph.declarationKind(p).isPresent()) return null;
        }
        // Only actual named parameter declarations can occupy this direct scope.
        if (!graph.edges(parameterScope).stream().filter(e -> e.relation() == Relation.DECLARES)
            .map(e -> e.node()).collect(java.util.stream.Collectors.toSet()).equals(named)) return null;
        final String spelling = holder instanceof Function f ? f.baseSpelling().orElse("") : ((Parameter) holder).typeSpelling();
        if (!inside(holder, token) || !written(spelling, key, token, holder)) return null;
        return new Site(unit, function, owner, slot, token);
    }

    private static boolean modern(final Graph graph, final Node node, final boolean declared) {
        final var ordinal = node.property(Properties.TOKEN_ORDINAL);
        return graph.treeNodes().contains(node) && ordinal.isPresent() && ordinal.get() >= 0
            && ordinal.get() < Integer.MAX_VALUE && graph.property(node, Properties.TOKEN_ORDINAL).equals(ordinal)
            && (!declared || node.property(Properties.DECLARATION_ORDER).filter(boundary -> boundary > ordinal.get()).isPresent()
                && graph.property(node, Properties.DECLARATION_ORDER).equals(node.property(Properties.DECLARATION_ORDER)));
    }

    private static boolean fundamental(final String name) {
        final var lex = CppLexer.lex(new StringSource(name));
        return lex.diagnostics().isEmpty() && CppBaseTypeSpecifiers.fundamentalName(lex.tokens().stream()
            .map(CppToken::kind).filter(k -> k != CppToken.Kind.EOF).toList()).filter(name::equals).isPresent();
    }

    private static boolean inside(final Node parent, final Node child) {
        final Fragment a = parent.fragment().orElse(null), b = child.fragment().orElse(null);
        return a != null && b != null && a.source() == b.source() && a.begin().offset() <= b.begin().offset()
            && b.begin().offset() < b.end().offset() && b.end().offset() <= a.end().offset();
    }

    private static boolean undamaged(final Node root, final boolean header) {
        final var pending = new ArrayDeque<Node>();pending.push(root);
        while (!pending.isEmpty()) {
            final Node node = pending.pop();
            if (node instanceof SyntaxError || header && node instanceof AlternativeNode) return false;
            for (final var role : node.type().children()) pending.addAll(node.children(role.tag()));
        }
        return true;
    }

    /** Stored physical spelling (not normalized type) must contain exactly the actual key/base token. */
    private static boolean written(final String spelling, final String key, final Identifier token, final Node holder) {
        final boolean result = holder instanceof Function;
        final var lex = CppLexer.lex(new StringSource(spelling));
        if (!lex.diagnostics().isEmpty()) return false;
        final var tokens = lex.tokens();int i = 0;
        while (qualifier(tokens.get(i).kind())) i++;
        if (key != null) {
            if (i+1>=tokens.size() || !tokens.get(i).kind().name().equalsIgnoreCase(key)) return false;
            i++;
        }
        if (tokens.get(i).kind() != CppToken.Kind.IDENTIFIER || !tokens.get(i).nameSpelling().equals(token.name())) return false;
        i++;
        while (qualifier(tokens.get(i).kind()) || !result && (tokens.get(i).kind() == CppToken.Kind.STAR
            || tokens.get(i).kind() == CppToken.Kind.AMPERSAND)) i++;
        if (tokens.get(i).kind() != CppToken.Kind.EOF) return false;
        final var range = token.fragment().orElseThrow();
        if (range.source() instanceof MetadataSource) return true;
        final CppLexer.Result actual;
        try {
            final var prefix = new Fragment(range.source(),holder.fragment().orElseThrow().begin(),range.end());
            actual = CppLexer.lex(new StringSource(range.source().text(prefix)));
        } catch (IllegalArgumentException | IndexOutOfBoundsException malformed) { return false; }
        final var physical = actual.tokens();
        if (!actual.diagnostics().isEmpty() || physical.size()<(key == null ? 2 : 3)) return false;
        final int k = physical.size()-(key == null ? 2 : 3);
        final int start=holder.fragment().orElseThrow().begin().offset();
        final var actualToken=physical.get(physical.size()-2);
        if (key != null && !physical.get(k).kind().name().equalsIgnoreCase(key) || actualToken.kind()!=CppToken.Kind.IDENTIFIER
            || !actualToken.nameSpelling().equals(token.name())
            || actualToken.fragment().begin().offset()!=range.begin().offset()-start
            || actualToken.fragment().end().offset()!=range.end().offset()-start) return false;
        for (int j=0;j<k;j++) {
            final var kind=physical.get(j).kind();
            if (!qualifier(kind) && kind!=CppToken.Kind.EXTERN && kind!=CppToken.Kind.STATIC
                && kind!=CppToken.Kind.INLINE && kind!=CppToken.Kind.REGISTER && kind!=CppToken.Kind.AUTO) return false;
        }
        return true;
    }

    private static boolean qualifier(final CppToken.Kind kind) {
        return kind == CppToken.Kind.CONST || kind == CppToken.Kind.VOLATILE;
    }
}
