/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

/** Stable names of built-in tree types, child roles, and properties. */
public final class Identifiers {

    // These names are also used by JSON; keep their spellings stable.
    public static final String ACCESS = "access";
    public static final String ACCESS_SPECIFIER = "accessSpecifier";
    public static final String ADDITION = "addition";
    public static final String ADDITION_ASSIGNMENT = "additionAssignment";
    public static final String ARGUMENT = "argument";
    public static final String ASSIGNMENT = "assignment";
    public static final String BLOCK = "block";
    public static final String BODY = "body";
    public static final String BOOLEAN_LITERAL = "booleanLiteral";
    public static final String BOOLEAN_VALUE = "booleanValue";
    public static final String BOOLEAN_CONSTANT_VALUE = "booleanConstantValue";
    public static final String CALL = "call";
    public static final String CHARACTER_LITERAL = "characterLiteral";
    public static final String CHARACTER_TEXT = "characterText";
    public static final String CHARACTER_VALUE = "characterValue";
    public static final String CHARACTER_CODES = "characterCodes";
    public static final String CPP_NARROW_FALLBACK = "cppNarrowFallback";
    public static final String CPP_WIDE_FALLBACK = "cppWideFallback";
    public static final String WIDE = "wide";
    public static final String CALLEE = "callee";
    public static final String CONDITION = "condition";
    public static final String COMPUTED_TYPE = "computedType";
    public static final String TYPE_KIND = "typeKind";
    public static final String CONSTANT_VALUE = "constantValue";
    public static final String UNSIGNED_CONSTANT_VALUE = "unsignedConstantValue";
    public static final String CPP_CHAR_BITS = "cppCharBits";
    public static final String CPP_SHORT_BITS = "cppShortBits";
    public static final String CPP_INT_BITS = "cppIntBits";
    public static final String CPP_LONG_BITS = "cppLongBits";
    public static final String CPP_POINTER_BITS = "cppPointerBits";
    public static final String CPP_PLAIN_CHAR_SIGNED = "cppPlainCharSigned";
    public static final String CPP_NARROW_ENCODING = "cppNarrowEncoding";
    public static final String CPP_WIDE_ENCODING = "cppWideEncoding";
    public static final String CPP_WCHAR_UNDERLYING = "cppWcharUnderlying";
    public static final String CONDITIONAL = "conditional";
    public static final String CONST = "const";
    public static final String VOLATILE = "volatile";
    public static final String CONSTRUCTOR = "constructor";
    public static final String CONTINUE = "continue";
    public static final String CPP_ACCESS_LABEL = "cpp.accessLabel";
    public static final String CPP_AMBIGUOUS_STATEMENT = "cpp.ambiguousStatement";
    public static final String CPP_CLASS = "cpp.class";
    public static final String IDENTIFIER_RESERVATION = "identifierReservation";
    public static final String DECLARATION_KIND = "declarationKind";
    public static final String DECLARATION_OFFSET = "declarationOffset";
    public static final String TOKEN_ORDINAL = "tokenOrdinal";
    public static final String DECLARATION_ORDER = "declarationOrder";
    public static final String DATA_FLOW_OCCURRENCE = "dataFlowOccurrence";
    public static final String DECLARATION = "declaration";
    public static final String DECLARATION_OCCURRENCE = "declarationOccurrence";
    public static final String DECLARATION_SEQUENCE_KNOWN = "declarationSequenceKnown";
    public static final String DECLARATOR = "declarator";
    public static final String DECLARATOR_OPERATOR = "declaratorOperator";
    public static final String ARRAY_SPECIFIER = "arraySpecifier";
    public static final String ARRAY_BOUND_EXPRESSION = "arrayBoundExpression";
    public static final String ARRAY_BOUND = "arrayBound";
    public static final String REFERENCE_SPECIFIER = "referenceSpecifier";
    public static final String CPP_PARENTHESIZED_DECLARATOR = "cpp.parenthesizedDeclarator";
    public static final String DEREFERENCE = "dereference";
    public static final String ADDRESS_OF = "addressOf";
    public static final String DIAGNOSTIC = "diagnostic";
    public static final String DIAGNOSTIC_PHASE = "diagnosticPhase";
    public static final String DIAGNOSTIC_SEVERITY = "diagnosticSeverity";
    public static final String ELSE = "else";
    public static final String EQUAL_TO = "equalTo";
    public static final String ERROR_CODE = "errorCode";
    public static final String ERROR_EXPRESSION = "errorExpression";
    public static final String ERROR_DECLARATION = "errorDeclaration";
    public static final String ERROR_DECLARATOR = "errorDeclarator";
    public static final String INIT_DECLARATOR_OCCURRENCE = "initDeclaratorOccurrence";
    public static final String ERROR_LOCATION = "errorLocation";
    public static final String ERROR_PARAMETERS = "errorParameters";
    public static final String ERROR_STATEMENT = "errorStatement";
    public static final String EXPRESSION = "expression";
    public static final String EXPRESSION_CALL = "expressionCall";
    public static final String CPP_ASM_DECLARATION = "cpp.asmDeclaration";
    public static final String EXPRESSION_STATEMENT = "expressionStatement";
    public static final String FOR = "for";
    public static final String FLOATING_LITERAL = "floatingLiteral";
    public static final String FLOATING_MANTISSA = "floatingMantissa";
    public static final String FLOATING_EXPONENT = "floatingExponent";
    public static final String FLOATING_PRECISION = "floatingPrecision";
    public static final String FLOATING_CONSTANT_COEFFICIENT = "floatingConstantCoefficient";
    public static final String FLOATING_CONSTANT_EXPONENT = "floatingConstantExponent";
    public static final String CPP_FLOAT_FORMAT = "cppFloatFormat";
    public static final String CPP_DOUBLE_FORMAT = "cppDoubleFormat";
    public static final String CPP_LONG_DOUBLE_FORMAT = "cppLongDoubleFormat";
    public static final String FUNCTION = "function";
    public static final String GREATER_THAN = "greaterThan";
    public static final String GROUPING = "grouping";
    public static final String IDENTIFIER = "identifier";
    public static final String IF = "if";
    public static final String IMPLICIT_CONVERSION = "implicitConversion";
    public static final String INITIALIZER = "initializer";
    public static final String INTEGER = "integer";
    public static final String LEFT = "left";
    public static final String LESS_THAN = "lessThan";
    public static final String LESS_THAN_OR_EQUAL = "lessThanOrEqual";
    public static final String LOGICAL_AND = "logicalAnd";
    public static final String LOGICAL_OR = "logicalOr";
    public static final String MEMBER = "member";
    public static final String MEMBER_ACCESS = "memberAccess";
    public static final String MEMBER_CALL = "memberCall";
    public static final String MEMBER_INITIALIZER = "memberInitializer";
    public static final String METHOD_CONST = "methodConst";
    public static final String MULTIPLICATION = "multiplication";
    public static final String NAME = "name";
    public static final String NAMED_CALL = "namedCall";
    public static final String NEGATION = "negation";
    public static final String NODE = "node";
    public static final String OPERAND = "operand";
    public static final String PARAMETER = "parameter";
    public static final String POINTER = "pointer";
    public static final String PRE_INCREMENT = "preIncrement";
    public static final String PROJECT = "project";
    public static final String RECEIVER = "receiver";
    public static final String RETURN = "return";
    public static final String RETURN_TYPE = "returnType";
    public static final String RIGHT = "right";
    public static final String SCOPE = "scope";
    public static final String FUNCTION_ENTRY = "functionEntry";
    public static final String FUNCTION_EXIT = "functionExit";
    public static final String UNORDERED_EVALUATION = "unorderedEvaluation";
    public static final String STATEMENT = "statement";
    public static final String STEP = "step";
    public static final String SUBTRACTION = "subtraction";
    public static final String THEN = "then";
    public static final String TRANSLATION_UNIT = "translationUnit";
    public static final String TYPE = "type";
    public static final String TYPEDEF = "typedef";
    public static final String BASE_CONST = "baseConst";
    public static final String BASE_VOLATILE = "baseVolatile";
    public static final String STORAGE_CLASS = "storageClass";
    public static final String DECL_SPECIFIER_SPELLING = "declSpecifierSpelling";
    public static final String TYPE_SPELLING = "typeSpelling";
    public static final String NORMALIZED_TYPE_SPELLING = "normalizedTypeSpelling";
    public static final String RAW_SPELLING = "rawSpelling";
    public static final String VALUE = "value";
    public static final String EXACT_INTEGER_VALUE = "exactIntegerValue";
    public static final String VARIABLE = "variable";
    public static final String VISIBILITY = "visibility";
    public static final String WHEN_FALSE = "whenFalse";
    public static final String WHEN_TRUE = "whenTrue";

    private Identifiers() {
    }
}
