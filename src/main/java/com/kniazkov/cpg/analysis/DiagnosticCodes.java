/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

/** Stable message identifiers shared by semantic passes and their presentations. */
public final class DiagnosticCodes {

    public static final String NON_CALLABLE_EXPRESSION = "type.nonCallableExpression";

    public static final String INVALID_CALL_ARITY = "type.invalidCallArity";

    public static final String INCOMPATIBLE_CALL_ARGUMENT = "type.incompatibleCallArgument";

    public static final String INVALID_DEREFERENCE = "type.invalidDereference";

    public static final String INVALID_ADDRESS_OF = "type.invalidAddressOf";

    public static final String INVALID_ADDRESS_CONVERSION = "type.invalidAddressConversion";

    public static final String QUALIFIED_REFERENCE = "syntax.qualifiedReference";

    public static final String INVALID_REFERENCE_DECLARATOR = "type.invalidReferenceDeclarator";

    public static final String INVALID_ARRAY_BOUND = "type.invalidArrayBound";

    public static final String INVALID_SIZEOF = "type.invalidSizeof";

    public static final String UNSUPPORTED_NEW_AMBIGUITY = "syntax.unsupportedNewAmbiguity";

    public static final String UNSUPPORTED_PLACEMENT_NEW = com.kniazkov.cpg.tree.cpp.PlacementNewCandidate.UNSUPPORTED_CODE;

    public static final String INVALID_NEW_INITIALIZER = com.kniazkov.cpg.tree.cpp.AmbiguousNew.INVALID_INITIALIZER_CODE;

    public static final String NEW_TYPE_POSTFIX = com.kniazkov.cpg.tree.cpp.AmbiguousNew.TYPE_POSTFIX_CODE;

    public static final String SIZEOF_TYPE_POSTFIX = com.kniazkov.cpg.tree.cpp.DivergentSizeof.POSTFIX_ERROR_CODE;

    public static final String INVALID_STRING_LITERAL_WRITE = "type.invalidStringLiteralWrite";

    public static final String INVALID_SUBSCRIPT = "type.invalidSubscript";

    public static final String INVALID_ARRAY_ELEMENT = "type.invalidArrayElement";
    public static final String INVALID_ARRAY_PARAMETER = "type.invalidArrayParameter";

    public static final String INVALID_FUNCTION_RESULT = "type.invalidFunctionResult";
    public static final String INVALID_FUNCTION_PARAMETER = "type.invalidFunctionParameter";

    public static final String INCOMPLETE_ARRAY_DEFINITION = "type.incompleteArrayDefinition";
    public static final String INCOMPLETE_OBJECT_DEFINITION = "type.incompleteObjectDefinition";
    public static final String INVALID_OBJECT_TYPE = "type.invalidObjectType";

    public static final String UNREPRESENTABLE_INTEGER_LITERAL = "type.unrepresentableIntegerLiteral";
    public static final String UNREPRESENTABLE_FLOATING_LITERAL = "type.unrepresentableFloatingLiteral";

    public static final String DUPLICATE_DEFAULT_ARGUMENT = "scope.duplicateDefaultArgument";

    public static final String MISSING_DEFAULT_ARGUMENT = "scope.missingDefaultArgument";

    public static final String INVALID_DEFAULT_ARGUMENT_PLACEMENT = "syntax.invalidDefaultArgumentPlacement";
    public static final String INVALID_DEFAULT_NAME = "scope.invalidDefaultName";

    public static final String INVALID_VOID_PARAMETER = "syntax.invalidVoidParameter";
    public static final String INVALID_PARAMETER_ELLIPSIS = "syntax.invalidParameterEllipsis";
    public static final String FUNCTION_ALIAS_DEFINITION = "syntax.functionAliasDefinition";
    public static final String FUNCTION_ALIAS_INITIALIZER = "syntax.functionAliasInitializer";
    public static final String BLOCK_FUNCTION_DEFINITION = "syntax.blockFunctionDefinition";

    public static final String INVALID_DECLARATION_SPECIFIERS = "syntax.invalidDeclarationSpecifiers";
    public static final String INVALID_TYPE_SPECIFIERS = "syntax.invalidTypeSpecifiers";

    public static final String DUPLICATE_PARAMETER_NAME = "scope.duplicateParameterName";

    public static final String PARAMETER_REDECLARATION = "scope.parameterRedeclaration";

    public static final String CONDITION_REDECLARATION = "scope.conditionRedeclaration";

    public static final String CONTROLLED_REDECLARATION = "scope.controlledRedeclaration";

    public static final String LABEL_OUTSIDE_SWITCH = "syntax.labelOutsideSwitch";

    public static final String CLASS_TYPEDEF_REDECLARATION = "scope.classTypedefRedeclaration";

    public static final String CONFLICTING_CLASS_TYPEDEF = "type.conflictingClassTypedef";
    public static final String CONFLICTING_TYPEDEF = "type.conflictingTypedef";
    public static final String CONFLICTING_FUNCTION_RESULT = "type.conflictingFunctionResult";

    public static final String CONFLICTING_OBJECT_TYPE = "type.conflictingObjectType";
    public static final String DUPLICATE_OBJECT_DEFINITION = "scope.duplicateObjectDefinition";

    public static final String CONFLICTING_CLASS_KEY = "type.conflictingClassKey";
    public static final String CONFLICTING_ELABORATED_CLASS_KEY = "type.conflictingElaboratedClassKey";
    public static final String INVALID_ELABORATED_ALIAS = "type.invalidElaboratedAlias";
    public static final String MISSING_ELABORATED_ENUM = "type.missingElaboratedEnum";
    public static final String DUPLICATE_CLASS_DEFINITION = "scope.duplicateClassDefinition";

    private DiagnosticCodes() { }
}
