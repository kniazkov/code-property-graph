/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.cpp.CppTargetDataModel;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.AlternativeNode;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Expression;
import com.kniazkov.cpg.tree.Identifier;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Parameter;
import com.kniazkov.cpg.tree.Variable;
import com.kniazkov.cpg.tree.cpp.Sizeof;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.math.BigInteger;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.function.Function;

/** A target size proof, independent of runtime evaluation or host object layout. */
final class SizeofProof {
    record Result(CppIntegralType resultType, BigInteger size, String error) { }
    private static final Result UNKNOWN = new Result(null, null, null);

    private final Graph graph;
    private NameLookupPass.Lookup lookup;

    SizeofProof(final Graph graph) {
        this.graph = graph;
    }

    Result inspect(final Sizeof expression, final Function<Expression, ComputedType> resolved) {
        return inspect(expression, resolved, type -> related(graph, type, Relation.TYPE_ELEMENT));
    }

    Result inspect(final Sizeof expression, final Function<Expression, ComputedType> resolved,
                   final Function<ComputedType, ComputedType> elements) {
        final CppTargetDataModel model = TypePool.model(graph, expression);
        // These are explicit project profiles, not an inference of size_t from
        // arbitrary pointer widths or from the JVM. Custom profiles have no
        // established size_t representation.
        // The independent string encoding changes the array bound, not the target size_t policy.
        final var layoutModel = model.withNarrowStringEncoding(com.kniazkov.cpg.parser.cpp.CppNarrowStringEncoding.SINGLE_CODE);
        final CppIntegralType resultType = layoutModel.equals(CppTargetDataModel.ILP32) ? CppIntegralType.UNSIGNED_INT
            : layoutModel.equals(CppTargetDataModel.LP64) ? CppIntegralType.UNSIGNED_LONG : null;
        ComputedType type = expression.typeId().map(operand -> nodeType(graph, operand))
            .orElseGet(() -> expression.expression().map(operand -> operandType(graph, operand, resolved)).orElse(null));
        if (type == null) {
            return UNKNOWN;
        }
        final ComputedType original = type;
        final int sizeBits = resultType == null ? 0 : resultType.layout(model).orElseThrow().bits();
        BigInteger count = BigInteger.ONE;
        boolean tooLarge = false;
        final Set<ComputedType> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        while (type.kind() == ComputedType.Kind.ARRAY) {
            if (!seen.add(type)) {
                return UNKNOWN;
            }
            if (type.arrayBound().isEmpty()) {
                return new Result(null, null, "INCOMPLETE_ARRAY");
            }
            final BigInteger dimension = type.arrayBound().orElseThrow();
            // Each valid element has nonzero size. Once a positive dimension
            // product exceeds size_t, no huge allocation or narrowing is needed.
            if (resultType != null && !tooLarge) {
                if (dimension.bitLength() > sizeBits) {
                    tooLarge = true;
                } else {
                    count = count.multiply(dimension);
                    tooLarge = count.bitLength() > sizeBits;
                }
            }
            type = elements.apply(type);
            if (type == null) {
                return UNKNOWN;
            }
        }
        if (type.kind() == ComputedType.Kind.VOID) {
            return new Result(null, null, "VOID");
        }
        if (resultType == null) {
            return UNKNOWN;
        }
        if (type.kind() == ComputedType.Kind.CLASS) {
            return classSize(expression, original, type, resultType);
        }
        final int bits = bits(type, model);
        if (bits == 0) {
            // These are known language types, but their storage size is not
            // given by the profile.
            return switch (type.kind()) {
                case BOOL, FLOAT, DOUBLE, LONG_DOUBLE -> new Result(resultType, null, null);
                default -> UNKNOWN;
            };
        }
        if (bits % model.charBits() != 0) {
            return UNKNOWN; // Inconsistent storage facts do not imply a byte count.
        }
        if (tooLarge) {
            return new Result(null, null, "UNREPRESENTABLE_SIZE");
        }
        final BigInteger size = count.multiply(BigInteger.valueOf(bits / model.charBits()));
        return size.bitLength() <= sizeBits ? new Result(resultType, size, null)
            : new Result(null, null, "UNREPRESENTABLE_SIZE");
    }

    /**
     * The known array dimensions do not establish a class's physical layout.
     * Prove its canonical leaf and actual lexical use, not the declaration's
     * own position or an arbitrary expression type from a malformed graph.
     */
    private Result classSize(final Sizeof expression, final ComputedType original,
                             final ComputedType leaf, final CppIntegralType resultType) {
        if (!committed(expression) || ArrayClassElement.leaf(graph, original) != leaf || classBase(leaf) == null) return UNKNOWN;
        final Node use = classUse(expression, original, leaf);
        if (use == null) return UNKNOWN;
        return switch (ClassNameIndex.completeness(graph, leaf, use)) {
            case INCOMPLETE -> new Result(null, null, "INCOMPLETE_CLASS");
            case COMPLETE -> new Result(resultType, null, null);
            case UNKNOWN -> UNKNOWN;
        };
    }

    private boolean committed(final Sizeof expression) {
        // A rejected parse alternative remains syntax in the imported tree.
        // Even attached type facts cannot make it the actual operand.
        for (Node node = expression; node != null; ) {
            final Node parent = graph.parent(node).orElse(null);
            if (parent instanceof AlternativeNode choice && choice.alternatives().contains(node)) return false;
            if (parent == null) return node == graph.root();
            node = parent;
        }
        return false;
    }

    private Node classUse(final Sizeof expression, final ComputedType original, final ComputedType leaf) {
        if (lookup == null) lookup = new NameLookupPass.Lookup(graph);
        try {
            if (expression.typeId().isPresent()) {
                final var typeId = expression.typeId().orElseThrow();
                final Identifier name = typeId.typeIdentifier().orElse(null);
                if (name == null || graph.parent(typeId).orElse(null) != expression
                    || graph.parent(name).orElse(null) != typeId) return null;
                return matchingNamedClass(name, classBase(leaf)) ? name : null;
            }
            final Expression operand = expression.expression().orElse(null);
            if (operand == null || !(AddressCompatibility.ungroup(operand) instanceof Variable variable)) return null;
            final Node target = only(graph, variable, Relation.REFERS_TO);
            if (target == null || nodeType(graph, target) != original
                || lookup.defaultVariable(variable).orElse(null) != target) return null;
            final Identifier declaredName = switch (target) {
                case Declarator declarator -> graph.parent(declarator).filter(Declaration.class::isInstance)
                    .map(Declaration.class::cast).flatMap(Declaration::typeIdentifier).orElse(null);
                case Parameter parameter -> parameter.typeIdentifier().orElse(null);
                case null, default -> null;
            };
            return declaredName != null && matchingNamedClass(declaredName, classBase(leaf)) ? variable : null;
        } catch (final IllegalStateException malformedScope) {
            return null;
        }
    }

    private boolean matchingNamedClass(Identifier name, final ComputedType expected) {
        final Set<Node> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        // The committed type can be cv-qualified or array-shaped. Follow
        // only actual named alias occurrences to its exact class anchor;
        // two consistently forged HAS_TYPE edges still are not proof.
        while (name != null && seen.add(name)) {
            final Node target = only(graph, name, Relation.REFERS_TO);
            if (target == null && ClassNameIndex.anchor(graph, name) == name) {
                return classBase(nodeType(graph, name)) == expected && only(graph, expected, Relation.TYPE_DECLARATION) == name;
            }
            if (target == null || lookup.identifier(name).orElse(null) != target) return false;
            final ComputedType referred = ArrayClassElement.leaf(graph, nodeType(graph, target));
            if (referred == null || classBase(referred) != expected) return false;
            if (target instanceof CppClass || target instanceof Identifier) {
                return ClassNameIndex.anchor(graph, target) == only(graph, expected, Relation.TYPE_DECLARATION);
            }
            if (!(target instanceof Declarator alias) || !TypeNameLookup.isAlias(graph, alias)) return false;
            name = graph.parent(alias).filter(Declaration.class::isInstance).map(Declaration.class::cast)
                .flatMap(Declaration::typeIdentifier).orElse(null);
        }
        return false;
    }

    private ComputedType classBase(final ComputedType type) {
        final ComputedType base = type == null ? null : AddressCompatibility.unqualified(graph, type);
        return base != null && base.kind() == ComputedType.Kind.CLASS
            && graph.edges(base).stream().noneMatch(edge -> edge.relation() == Relation.TYPE_UNQUALIFIED)
            && validAnchor(base)
            && only(graph, type, Relation.TYPE_DECLARATION) == only(graph, base, Relation.TYPE_DECLARATION) ? base : null;
    }

    private boolean validAnchor(final ComputedType type) {
        final Node anchor = only(graph, type, Relation.TYPE_DECLARATION);
        return anchor instanceof CppClass || anchor instanceof Identifier
            && ClassNameIndex.anchor(graph, anchor) == anchor && nodeType(graph, anchor) == type;
    }

    private static ComputedType operandType(final Graph graph, final Expression operand,
                                            final Function<Expression, ComputedType> resolved) {
        final ComputedType normal = resolved.apply(operand);
        if (normal != null) {
            return normal;
        }
        final Expression inner = AddressCompatibility.ungroup(operand);
        if (inner instanceof Variable variable) {
            final Node name = only(graph, variable, Relation.REFERS_TO);
            // Ordinary expression typing deliberately withholds array decay.
            // sizeof does not decay an array: its declared type is the operand type.
            if (name instanceof Declarator || name instanceof Parameter) {
                final ComputedType declared = nodeType(graph, name);
                if (declared != null && declared.kind() == ComputedType.Kind.ARRAY) {
                    return declared;
                }
            }
        }
        return null;
    }

    private static int bits(final ComputedType type, final CppTargetDataModel model) {
        return switch (type.kind()) {
            case CHAR, SIGNED_CHAR, UNSIGNED_CHAR -> model.charBits();
            case SHORT, UNSIGNED_SHORT -> model.shortBits();
            case INT, UNSIGNED_INT -> model.intBits();
            case LONG, UNSIGNED_LONG -> model.longBits();
            case WCHAR_T -> CppIntegralType.WCHAR_T.layout(model).orElseThrow().bits();
            case POINTER -> model.pointerBits();
            default -> 0;
        };
    }

    static ComputedType nodeType(final Graph graph, final Node node) {
        return related(graph, node, Relation.HAS_TYPE);
    }

    private static ComputedType related(final Graph graph, final Node node, final Relation relation) {
        return only(graph, node, relation) instanceof ComputedType type ? type : null;
    }

    private static Node only(final Graph graph, final Node node, final Relation relation) {
        final var edges = graph.edges(node).stream().filter(edge -> edge.relation() == relation).toList();
        return edges.size() == 1 ? edges.getFirst().node() : null;
    }
}
