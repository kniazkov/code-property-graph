/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import com.kniazkov.cpg.tree.cpp.AccessLabel;
import com.kniazkov.cpg.tree.cpp.AmbiguousStatement;
import com.kniazkov.cpg.tree.cpp.AsmDeclaration;
import com.kniazkov.cpg.tree.cpp.Sizeof;
import com.kniazkov.cpg.tree.cpp.AmbiguousSizeof;
import com.kniazkov.cpg.tree.cpp.Typeid;
import com.kniazkov.cpg.tree.cpp.AmbiguousTypeid;
import com.kniazkov.cpg.tree.cpp.DivergentSizeof;
import com.kniazkov.cpg.tree.cpp.StaticCast;
import com.kniazkov.cpg.tree.cpp.NewExpression;
import com.kniazkov.cpg.tree.cpp.NewInitializer;
import com.kniazkov.cpg.tree.cpp.AmbiguousNew;
import com.kniazkov.cpg.tree.cpp.PlacementNewCandidate;
import com.kniazkov.cpg.tree.cpp.OpaquePlacementNew;
import com.kniazkov.cpg.tree.cpp.PlacementGroup;
import com.kniazkov.cpg.tree.cpp.CppTypeId;
import com.kniazkov.cpg.tree.cpp.CppClass;
import com.kniazkov.cpg.tree.cpp.CppAnonymousUnion;
import com.kniazkov.cpg.tree.cpp.CppAnonymousClassSpecifier;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * A thread-safe singleton registry of node types keyed by their full names.
 *
 * <p>Common types use unqualified names (for example, {@code integer}).
 * Language-specific types use qualified names (for example, {@code cpp.sizeof}).
 * The same full name is used for registration, lookup, and JSON.</p>
 */
public final class TypeFactory {

    private static final TypeFactory INSTANCE = new TypeFactory();

    private final Map<String, AbstractType> types = new HashMap<>();

    private TypeFactory() {
        register(Addition.TYPE);
        register(Subscript.TYPE);
        register(Subtraction.TYPE);
        register(Multiplication.TYPE);
        register(Negation.TYPE);
        register(Dereference.TYPE);
        register(AddressOf.TYPE);
        register(PreIncrement.TYPE);
        register(RecoveredPostIncrement.TYPE);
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
        register(CharacterLiteral.TYPE);
        register(BooleanLiteral.TYPE);
        register(FloatingLiteral.TYPE);
        register(StringLiteral.TYPE);
        register(StringLiteralPart.TYPE);
        register(com.kniazkov.cpg.tree.cpp.ConditionOperand.TYPE);
        register(Variable.TYPE);
        register(PendingMacroExpression.TYPE);
        register(PointerSpecifier.TYPE);
        register(ReferenceSpecifier.TYPE);
        register(ArraySpecifier.TYPE);
        register(Declarator.TYPE);
        register(com.kniazkov.cpg.tree.cpp.ParenthesizedDeclarator.TYPE);
        register(Declaration.TYPE);
        register(TranslationUnit.TYPE);
        register(Project.TYPE);
        register(Parameter.TYPE);
        register(AmbiguousParameter.TYPE);
        register(ParameterDeclarator.TYPE);
        register(Function.TYPE);
        register(FunctionSuffix.TYPE);
        register(VoidParameterClause.TYPE);
        register(Ellipsis.TYPE);
        register(Block.TYPE);
        register(Return.TYPE);
        register(If.TYPE);
        register(For.TYPE);
        register(While.TYPE);
        register(Switch.TYPE);
        register(CaseLabel.TYPE);
        register(DefaultLabel.TYPE);
        register(Continue.TYPE);
        register(ExpressionStatement.TYPE);
        register(AsmDeclaration.TYPE);
        register(Sizeof.TYPE);
        register(AmbiguousSizeof.TYPE);
        register(Typeid.TYPE);
        register(AmbiguousTypeid.TYPE);
        register(DivergentSizeof.TYPE);
        register(StaticCast.TYPE);
        register(NewExpression.TYPE);
        register(NewInitializer.TYPE);
        register(AmbiguousNew.TYPE);
        register(PlacementNewCandidate.TYPE);
        register(OpaquePlacementNew.TYPE);
        register(PlacementGroup.TYPE);
        register(CppTypeId.TYPE);
        register(ErrorExpression.TYPE);
        register(ErrorStatement.TYPE);
        register(ErrorDeclaration.TYPE);
        register(RejectedAliasHeader.TYPE);
        register(ErrorDeclarator.TYPE);
        register(ErrorLocation.TYPE);
        register(Diagnostic.TYPE);
        register(com.kniazkov.cpg.tree.cpp.DirectiveOccurrence.TYPE);
        register(com.kniazkov.cpg.tree.cpp.InactiveCode.TYPE);
        register(com.kniazkov.cpg.tree.cpp.MacroInvocation.TYPE);
        register(com.kniazkov.cpg.tree.cpp.MacroOrigin.MacroDefinition.TYPE);
        register(com.kniazkov.cpg.tree.cpp.MacroOrigin.MacroExpansion.TYPE);
        register(com.kniazkov.cpg.tree.cpp.MacroOrigin.MacroToken.TYPE);
        register(Scope.TYPE);
        register(DeclarationEntity.TYPE);
        register(DataFlowOccurrence.TYPE);
        register(UnorderedEvaluation.TYPE);
        register(FunctionExit.TYPE);
        register(FunctionEntry.TYPE);
        register(ComputedType.TYPE);
        register(FunctionTypeParameter.TYPE);
        register(DefaultApplication.TYPE);
        register(DefaultEvaluation.TYPE);
        register(ImplicitConversion.TYPE);
        register(AmbiguousStatement.TYPE);
        register(AmbiguousCondition.TYPE);
        register(AccessLabel.TYPE);
        register(CppClass.TYPE);
        register(CppAnonymousUnion.TYPE);
        register(CppAnonymousClassSpecifier.TYPE);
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
        register((AbstractType) type);
    }

    /** Registers the whole hierarchy atomically, sharing already registered ancestors. */
    public synchronized void register(final AbstractType type) {
        final Map<String, AbstractType> additions = new HashMap<>();
        collect(type, additions, Collections.newSetFromMap(new IdentityHashMap<>()));
        types.putAll(additions);
    }

    private void collect(final AbstractType type, final Map<String, AbstractType> additions,
                         final Set<AbstractType> visiting) {
        final String name = Objects.requireNonNull(type.name(), "type name");
        if (visiting.contains(type)) {
            throw new IllegalStateException("Type hierarchy cycle at " + name);
        }
        final AbstractType existing = types.getOrDefault(name, additions.get(name));
        if (existing != null) {
            if (existing != type) {
                throw new IllegalStateException("Type name already registered: " + name);
            }
            return;
        }
        additions.put(name, type);
        visiting.add(type);
        for (final AbstractType parent : type.parents()) {
            collect(parent, additions, visiting);
        }
        visiting.remove(type);
    }

    /** Looks up either a concrete type or an abstract family by its exact full name. */
    public synchronized Optional<AbstractType> resolve(final String name) {
        return Optional.ofNullable(types.get(Objects.requireNonNull(name, "name")));
    }

    /** Looks up a concrete type that can build a node, including during JSON import. */
    public Optional<Type> byName(final String name) {
        return resolve(name).filter(Type.class::isInstance).map(Type.class::cast);
    }
}
