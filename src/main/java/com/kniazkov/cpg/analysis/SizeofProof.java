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
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Expression;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Parameter;
import com.kniazkov.cpg.tree.Variable;
import com.kniazkov.cpg.tree.cpp.Sizeof;
import java.math.BigInteger;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.function.Function;

/** A target size proof, independent of runtime evaluation or host object layout. */
final class SizeofProof {
    record Result(CppIntegralType resultType, BigInteger size, String error) { }
    private static final Result UNKNOWN = new Result(null, null, null);

    private SizeofProof() { }

    static Result inspect(final Graph graph, final Sizeof expression, final Function<Expression, ComputedType> resolved) {
        return inspect(graph, expression, resolved, type -> related(graph, type, Relation.TYPE_ELEMENT));
    }

    static Result inspect(final Graph graph, final Sizeof expression, final Function<Expression, ComputedType> resolved,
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
        final int bits = bits(type, model);
        if (bits == 0) {
            // These are known language types, but their storage size is not
            // given by the profile. Class completeness is not yet established.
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
