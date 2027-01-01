/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.AddressOf;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.ComputedType.Kind;
import com.kniazkov.cpg.tree.CvQualifiers;
import com.kniazkov.cpg.tree.Expression;
import com.kniazkov.cpg.tree.Grouping;
import com.kniazkov.cpg.tree.cpp.CppClass;
import com.kniazkov.cpg.tree.Identifier;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import java.util.function.Function;
import java.util.ArrayDeque;
import java.util.HashSet;

/** The proven subset of pointer compatibility for a directly formed address. */
final class AddressCompatibility {
    enum Result {
        SAME, ADD_CV, REMOVE_CV, DIFFERENT_POINTEE, UNKNOWN;

        boolean compatible() { return this == SAME || this == ADD_CV; }
        boolean rejected() { return this == REMOVE_CV || this == DIFFERENT_POINTEE; }
    }

    private AddressCompatibility() { }

    static Expression ungroup(final Expression expression) {
        Expression current = expression;
        while (current instanceof Grouping group) {
            current = group.expression();
        }
        return current;
    }

    static boolean address(final Expression expression) { return ungroup(expression) instanceof AddressOf; }

    static Result compare(final Graph graph, final ComputedType target, final ComputedType source,
                          final Function<ComputedType, ComputedType> element,
                          final Function<ComputedType, ComputedType> unqualified) {
        if (target == null || source == null || target.kind() != Kind.POINTER || source.kind() != Kind.POINTER) {
            return Result.UNKNOWN;
        }
        final ComputedType wanted = element.apply(target);
        final ComputedType actual = element.apply(source);
        if (wanted == null || actual == null) {
            return Result.UNKNOWN;
        }
        if (wanted.kind() == Kind.FUNCTION || actual.kind() == Kind.FUNCTION) {
            // Function pointers do not have the object-pointer void* or
            // qualification conversions. Distinct noncanonical function
            // nodes alone, however, are not proof of incompatible signatures.
            if (wanted.kind() == Kind.FUNCTION && graph.functionSignature(wanted).isEmpty()
                || actual.kind() == Kind.FUNCTION && graph.functionSignature(actual).isEmpty()) return Result.UNKNOWN;
            if (wanted.kind() != actual.kind()) return Result.DIFFERENT_POINTEE;
            if (wanted == actual) return Result.SAME;
            return differentSignatures(graph, wanted, actual) ? Result.DIFFERENT_POINTEE : Result.UNKNOWN;
        }
        if (wanted == actual) {
            return Result.SAME; // Top-level cv on the destination pointer is not pointee cv.
        }
        final ComputedType wantedBase = unqualified.apply(wanted);
        final ComputedType actualBase = unqualified.apply(actual);
        if (wantedBase != null && wantedBase == actualBase) {
            // Only immediate pointee qualification is changed. No nested type reconstruction.
            if (wanted.qualifiers() == actual.qualifiers()) {
                return Result.UNKNOWN; // Duplicate noncanonical type identities are not conversion evidence.
            }
            return wanted.qualifiers().includes(actual.qualifiers()) ? Result.ADD_CV : Result.REMOVE_CV;
        }
        if (wanted.kind() == Kind.CLASS || actual.kind() == Kind.CLASS || wanted.kind() == Kind.VOID
            || actual.kind() == Kind.VOID || wanted.kind() == Kind.POINTER || actual.kind() == Kind.POINTER) {
            // Base classes, void*, and general multi-level qualification conversions are later tasks.
            return Result.UNKNOWN;
        }
        return wanted.kind() != actual.kind() ? Result.DIFFERENT_POINTEE : Result.UNKNOWN;
    }

    private record TypePair(ComputedType left, ComputedType right) { }

    /** Positive mismatch evidence from ordered, complete fixed signatures. */
    private static boolean differentSignatures(final Graph graph, final ComputedType left, final ComputedType right) {
        final var pending = new ArrayDeque<TypePair>();
        final var visited = new HashSet<TypePair>();
        pending.push(new TypePair(left, right));
        while (!pending.isEmpty()) {
            final var pair = pending.pop();
            final var a = pair.left();
            final var b = pair.right();
            if (a == b || !visited.add(pair) || !knownShape(graph, a) || !knownShape(graph, b)) continue;
            if (a.kind() != b.kind() || a.qualifiers() != b.qualifiers()) return true;
            if (a.kind() == Kind.FUNCTION) {
                final var first = graph.functionSignature(a).orElse(null);
                final var second = graph.functionSignature(b).orElse(null);
                if (first == null || second == null) continue;
                if (first.parameters().size() != second.parameters().size()) return true;
                pending.push(new TypePair(first.result(), second.result()));
                for (int index = 0; index < first.parameters().size(); index++) {
                    pending.push(new TypePair(first.parameters().get(index), second.parameters().get(index)));
                }
            } else if (a.kind() == Kind.POINTER || a.kind() == Kind.REFERENCE || a.kind() == Kind.ARRAY) {
                final var first = related(graph, a, Relation.TYPE_ELEMENT);
                final var second = related(graph, b, Relation.TYPE_ELEMENT);
                if (first == null || second == null) continue;
                if (a.kind() == Kind.ARRAY && a.arrayBound().isPresent() && b.arrayBound().isPresent()
                    && !a.arrayBound().equals(b.arrayBound())) return true;
                pending.push(new TypePair(first, second));
            } else if (a.kind() == Kind.CLASS) {
                final var first = classDeclaration(graph, a);
                final var second = classDeclaration(graph, b);
                // Differently named proved classes cannot be one parameter
                // type even when a value-level inheritance conversion exists.
                if (first != null && second != null && !first.property(Properties.NAME).equals(second.property(Properties.NAME))) return true;
            }
            // Distinct same-kind leaves (especially imported or unresolved
            // same-name class declarations) are not mismatch evidence.
        }
        return false;
    }

    private static boolean knownShape(final Graph graph, final ComputedType type) {
        return switch (type.kind()) {
            case FUNCTION -> graph.functionSignature(type).isPresent();
            case POINTER, REFERENCE, ARRAY -> related(graph, type, Relation.TYPE_ELEMENT) != null;
            case CLASS -> classDeclaration(graph, type) != null;
            default -> true;
        };
    }

    private static Node classDeclaration(final Graph graph, final ComputedType type) {
        final var edges = graph.edges(type).stream().filter(edge -> edge.relation() == Relation.TYPE_DECLARATION).toList();
        if (edges.size() != 1) return null;
        final Node anchor = edges.getFirst().node();
        if (anchor instanceof CppClass clazz) return ClassNameIndex.canonicalExplicit(graph, clazz,
            ClassNameIndex.owner(graph, clazz)) ? anchor : null;
        if (!(anchor instanceof Identifier) || ClassNameIndex.anchor(graph, anchor) != anchor) return null;
        final ComputedType base = unqualified(graph, type);
        return base != null && ClassNameIndex.single(graph, base, Relation.TYPE_DECLARATION) == anchor
            && ClassNameIndex.single(graph, anchor, Relation.HAS_TYPE) == base ? anchor : null;
    }

    static ComputedType related(final Graph graph, final ComputedType type, final Relation relation) {
        final var edges = graph.edges(type).stream().filter(edge -> edge.relation() == relation).toList();
        return edges.size() == 1 && edges.getFirst().node() instanceof ComputedType value ? value : null;
    }

    static ComputedType unqualified(final Graph graph, final ComputedType type) {
        if (type.qualifiers() == CvQualifiers.NONE) {
            return type;
        }
        final ComputedType base = related(graph, type, Relation.TYPE_UNQUALIFIED);
        if (base == null || base.kind() != type.kind() || base.qualifiers() != CvQualifiers.NONE) {
            return null;
        }
        if (type.kind() == Kind.POINTER) {
            final ComputedType element = related(graph, type, Relation.TYPE_ELEMENT);
            if (element == null || related(graph, base, Relation.TYPE_ELEMENT) != element) {
                return null;
            }
        }
        return base;
    }
}
