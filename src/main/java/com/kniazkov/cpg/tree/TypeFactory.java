/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import com.kniazkov.cpg.tree.cpp.AccessLabel;
import com.kniazkov.cpg.tree.cpp.AmbiguousStatement;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * A thread-safe singleton registry of node types keyed by their full names.
 *
 * <p>Common types use unqualified names (for example, {@code integer}).
 * Language-specific types use qualified names (for example, {@code cpp.sizeof}).
 * The same full name is used for registration, lookup, and JSON.</p>
 */
public final class TypeFactory {

    private static final TypeFactory INSTANCE = new TypeFactory();

    private final ConcurrentMap<String, Type> types = new ConcurrentHashMap<>();

    private TypeFactory() {
        register(Addition.TYPE);
        register(Subtraction.TYPE);
        register(Multiplication.TYPE);
        register(Negation.TYPE);
        register(Dereference.TYPE);
        register(PreIncrement.TYPE);
        register(Grouping.TYPE);
        register(NamedCall.TYPE);
        register(MemberCall.TYPE);
        register(ExpressionCall.TYPE);
        register(MemberAccess.TYPE);
        register(GreaterThan.TYPE);
        register(LessThan.TYPE);
        register(LessThanOrEqual.TYPE);
        register(EqualTo.TYPE);
        register(LogicalAnd.TYPE);
        register(LogicalOr.TYPE);
        register(Assignment.TYPE);
        register(AdditionAssignment.TYPE);
        register(Conditional.TYPE);
        register(IntegerLiteral.TYPE);
        register(Variable.TYPE);
        register(PointerSpecifier.TYPE);
        register(Declarator.TYPE);
        register(Declaration.TYPE);
        register(TranslationUnit.TYPE);
        register(Project.TYPE);
        register(Parameter.TYPE);
        register(Function.TYPE);
        register(Block.TYPE);
        register(Return.TYPE);
        register(If.TYPE);
        register(For.TYPE);
        register(Continue.TYPE);
        register(ExpressionStatement.TYPE);
        register(ErrorExpression.TYPE);
        register(ErrorStatement.TYPE);
        register(Diagnostic.TYPE);
        register(Scope.TYPE);
        register(DataFlowOccurrence.TYPE);
        register(UnorderedEvaluation.TYPE);
        register(FunctionExit.TYPE);
        register(FunctionEntry.TYPE);
        register(ComputedType.TYPE);
        register(ImplicitConversion.TYPE);
        register(AmbiguousStatement.TYPE);
        register(AccessLabel.TYPE);
        register(CppClass.TYPE);
        register(Constructor.TYPE);
        register(MemberInitializer.TYPE);
        register(Identifier.TYPE);
    }

    /**
     * Returns the singleton factory instance.
     *
     * @return the factory
     */
    public static TypeFactory instance() {
        return INSTANCE;
    }

    /**
     * Registers a type under its full, stable name. Registering the same
     * instance again has no effect; a different instance cannot replace it.
     *
     * @param type the type to register
     * @throws IllegalStateException if another instance already owns the name
     */
    public void register(final Type type) {
        Objects.requireNonNull(type, "type");
        final String name = Objects.requireNonNull(type.name(), "type name");
        final Type existing = types.putIfAbsent(name, type);
        if (existing != null && existing != type) {
            throw new IllegalStateException("Type name already registered: " + name);
        }
    }

    /**
     * Looks up a type by its name.
     *
     * @param name the exact full type name
     * @return the type, or an empty {@link Optional} if no type has this name
     */
    public Optional<Type> byName(final String name) {
        Objects.requireNonNull(name, "name");
        return Optional.ofNullable(types.get(name));
    }
}
