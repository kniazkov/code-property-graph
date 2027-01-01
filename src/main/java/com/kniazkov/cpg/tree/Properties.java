/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.math.BigInteger;

/** Canonical typed property keys shared by the built-in tree nodes. */
public final class Properties {

    /** Whether the written ellipsis follows a parameter-separating comma. */
    public static final Property<Boolean> PRECEDED_BY_COMMA = new Property<>(Identifiers.PRECEDED_BY_COMMA, Boolean.class);

    /** The name written for a declaration, function, or reference. */
    /** A selected syntax occurrence may disappear if a skipped header becomes available. */
    public static final Property<Boolean> MAY_BE_ABSENT = new Property<>("mayBeAbsent", Boolean.class);

    public static final Property<String> NAME = new Property<>(Identifiers.NAME, String.class);
    /** False if a migrated translation unit has only deterministic legacy bucket order. */
    public static final Property<Boolean> DECLARATION_SEQUENCE_KNOWN =
        new Property<>(Identifiers.DECLARATION_SEQUENCE_KNOWN, Boolean.class);

    /** The type name written in a declaration. */
    public static final Property<String> TYPE_NAME = new Property<>(Identifiers.TYPE, String.class);
    /** The return type name as written, not the result of analysis. */
    public static final Property<String> RETURN_TYPE_NAME =
        new Property<>(Identifiers.RETURN_TYPE, String.class);
    /** The value of an integer literal representable in the historical signed int API. */
    public static final Property<Integer> VALUE = new Property<>(Identifiers.VALUE, Integer.class);

    /** The exact Boolean syntax value, independent of analysis. */
    public static final Property<Boolean> BOOLEAN_VALUE =
        new Property<>(Identifiers.BOOLEAN_VALUE, Boolean.class);
    /** A proven Boolean constant; absence differs from false. */
    public static final Property<Boolean> BOOLEAN_CONSTANT_VALUE =
        new Property<>(Identifiers.BOOLEAN_CONSTANT_VALUE, Boolean.class);

    /** Exact nonnegative magnitude of an integer literal outside the historical int range. */
    public static final Property<BigInteger> ARRAY_BOUND = new Property<>(Identifiers.ARRAY_BOUND, BigInteger.class);
    public static final Property<BigInteger> EXACT_INTEGER_VALUE =
        new Property<>(Identifiers.EXACT_INTEGER_VALUE, BigInteger.class);

    /** Decoded characters before their execution codes are interpreted as a literal value. */
    public static final Property<Boolean> CHARACTER_TEXT_UNAVAILABLE = new Property<>(Identifiers.CHARACTER_TEXT_UNAVAILABLE, Boolean.class);
    public static final Property<String> CHARACTER_TEXT = new Property<>(Identifiers.CHARACTER_TEXT, String.class);
    /** Exact target-specific value of a character literal, not an integer-literal magnitude. */
    public static final Property<BigInteger> CHARACTER_VALUE = new Property<>(Identifiers.CHARACTER_VALUE, BigInteger.class);
    /** Exact ordered nonnegative execution codes before the character value is interpreted. */
    public static final Property<CharacterCodes> CHARACTER_CODES = new Property<>(Identifiers.CHARACTER_CODES, CharacterCodes.class);
    public static final Property<Boolean> STRING_TEXT_UNAVAILABLE = new Property<>(Identifiers.STRING_TEXT_UNAVAILABLE, Boolean.class);
    public static final Property<StringPartCodes> STRING_PART_CODES = new Property<>(Identifiers.STRING_PART_CODES, StringPartCodes.class);
    public static final Property<CharacterCodes> STRING_CODES = new Property<>(Identifiers.STRING_CODES, CharacterCodes.class);
    public static final Property<BigInteger> STRING_ELEMENT_CODE = new Property<>(Identifiers.STRING_ELEMENT_CODE, BigInteger.class);
    public static final Property<Boolean> WIDE = new Property<>(Identifiers.WIDE, Boolean.class);

    /** Exact written decimal floating mantissa and exponent, independent of target rounding. */
    public static final Property<String> FLOATING_MANTISSA = new Property<>(Identifiers.FLOATING_MANTISSA, String.class);
    public static final Property<BigInteger> FLOATING_EXPONENT = new Property<>(Identifiers.FLOATING_EXPONENT, BigInteger.class);
    public static final Property<String> FLOATING_PRECISION = new Property<>(Identifiers.FLOATING_PRECISION, String.class);
    /** Rounded finite binary value: coefficient times 2 to this exponent, not host double. */
    public static final Property<BigInteger> FLOATING_CONSTANT_COEFFICIENT =
        new Property<>(Identifiers.FLOATING_CONSTANT_COEFFICIENT, BigInteger.class);
    public static final Property<Integer> FLOATING_CONSTANT_EXPONENT =
        new Property<>(Identifiers.FLOATING_CONSTANT_EXPONENT, Integer.class);

    /** Whether a written base type or pointer level is const-qualified. */
    public static final Property<Boolean> CONST = new Property<>(Identifiers.CONST, Boolean.class);
    /** Whether a written base type is volatile-qualified. */
    public static final Property<Boolean> VOLATILE = new Property<>(Identifiers.VOLATILE, Boolean.class);
    /** Expanded canonical header type, distinct from its physical source spelling. */
    public static final Property<Boolean> PARENTHESIZED_NAME_PROVED =
        new Property<>(Identifiers.PARENTHESIZED_NAME_PROVED, Boolean.class);

    public static final Property<String> NORMALIZED_TYPE_SPELLING =
        new Property<>(Identifiers.NORMALIZED_TYPE_SPELLING, String.class);
    /** The original spelling of the declaration's base type specifiers. */
    public static final Property<String> TYPE_SPELLING =
        new Property<>(Identifiers.TYPE_SPELLING, String.class);

    /** The original token spelling, or written invocation name when it differs from the definition. */
    public static final Property<String> RAW_SPELLING =
        new Property<>(Identifiers.RAW_SPELLING, String.class);

    /** The written operator that selects a member. */
    public static final Property<String> ACCESS = new Property<>(Identifiers.ACCESS, String.class);

    /** The stable code of a syntax error. */
    public static final Property<String> ERROR_CODE = new Property<>(Identifiers.ERROR_CODE, String.class);
    /** The ordered message arguments of a syntax error. */
    public static final Property<ErrorParameters> ERROR_PARAMETERS =
        new Property<>(Identifiers.ERROR_PARAMETERS, ErrorParameters.class);

    /** The stable name of the phase that emitted a diagnostic. */
    public static final Property<String> DIAGNOSTIC_PHASE =
        new Property<>(Identifiers.DIAGNOSTIC_PHASE, String.class);

    /** The stable name of the severity of a diagnostic. */
    public static final Property<String> DIAGNOSTIC_SEVERITY =
        new Property<>(Identifiers.DIAGNOSTIC_SEVERITY, String.class);

    /** Whether a declaration uses the written typedef specifier. */
    public static final Property<Boolean> BASE_CONST = new Property<>(Identifiers.BASE_CONST, Boolean.class);
    public static final Property<Boolean> BASE_VOLATILE = new Property<>(Identifiers.BASE_VOLATILE, Boolean.class);
    public static final Property<String> STORAGE_CLASS = new Property<>(Identifiers.STORAGE_CLASS, String.class);
    public static final Property<String> DECL_SPECIFIER_SPELLING = new Property<>(Identifiers.DECL_SPECIFIER_SPELLING, String.class);

    public static final Property<Boolean> TYPEDEF = new Property<>(Identifiers.TYPEDEF, Boolean.class);

    /** Written class key, omitted for the legacy class definition encoding. */
    public static final Property<String> CLASS_KEY = new Property<>(Identifiers.CLASS_KEY, String.class);
    /** Explicit class key of a named base specifier on an ordinary declaration. */
    public static final Property<String> ELABORATED_CLASS_KEY =
        new Property<>(Identifiers.ELABORATED_CLASS_KEY, String.class);
    public static final Property<String> MEMBER_ELABORATED_TYPEDEF_KEY =
        new Property<>(Identifiers.MEMBER_ELABORATED_TYPEDEF_KEY, String.class);
    /** True for a named declaration without braces, distinct from an empty definition. */
    public static final Property<Boolean> FORWARD_DECLARATION =
        new Property<>(Identifiers.FORWARD_DECLARATION, Boolean.class);

    /** Whether a function header has a trailing method const qualifier. */
    public static final Property<Boolean> METHOD_CONST = new Property<>(Identifiers.METHOD_CONST, Boolean.class);

    /** The stable spelling of an explicitly written access level. */
    public static final Property<String> VISIBILITY = new Property<>(Identifiers.VISIBILITY, String.class);

    /** Absolute UTF-16 point of declaration in the declaring node's source. */
    public static final Property<String> IDENTIFIER_RESERVATION = new Property<>(Identifiers.IDENTIFIER_RESERVATION, String.class);

    public static final Property<String> DECLARATION_KIND = new Property<>(Identifiers.DECLARATION_KIND, String.class);
    public static final Property<String> ENTITY_KIND = new Property<>(Identifiers.ENTITY_KIND, String.class);
    /** Result of ordinary lexical lookup of a written unqualified called name. */
    public static final Property<String> DEFAULT_ARGUMENT_STATUS = new Property<>(Identifiers.DEFAULT_ARGUMENT_STATUS, String.class);

    public static final Property<Integer> DEFAULT_ARGUMENT_COUNT = new Property<>(Identifiers.DEFAULT_ARGUMENT_COUNT, Integer.class);
    public static final Property<String> EFFECTIVE_ARGUMENT_STATUS = new Property<>(Identifiers.EFFECTIVE_ARGUMENT_STATUS, String.class);
    public static final Property<Integer> EFFECTIVE_ARGUMENT_COUNT = new Property<>(Identifiers.EFFECTIVE_ARGUMENT_COUNT, Integer.class);

    public static final Property<String> CALL_LOOKUP_STATUS = new Property<>(Identifiers.CALL_LOOKUP_STATUS, String.class);
    /** Number of actual visible candidates; guards incomplete imported candidate sets. */
    public static final Property<Integer> CALL_CANDIDATE_COUNT = new Property<>(Identifiers.CALL_CANDIDATE_COUNT, Integer.class);

    public static final Property<Integer> DECLARATION_OFFSET =
        new Property<>(Identifiers.DECLARATION_OFFSET, Integer.class);

    /** Actual emitted macro-error placeholder position, not the ordinal of a discarded raw argument. */
    public static final Property<Integer> RECOVERY_ORDINAL = new Property<>(Identifiers.RECOVERY_ORDINAL, Integer.class);

    /** Zero-based ordinal of a name token in its preprocessed translation unit. */
    public static final Property<Integer> TOKEN_ORDINAL =
        new Property<>(Identifiers.TOKEN_ORDINAL, Integer.class);

    /** Exclusive token boundary of a declaration in the preprocessed translation unit. */
    public static final Property<Integer> DECLARATION_ORDER =
        new Property<>(Identifiers.DECLARATION_ORDER, Integer.class);

    /** The stable kind of a computed type, distinct from the node's syntax descriptor. */
    public static final Property<String> TYPE_KIND = new Property<>(Identifiers.TYPE_KIND, String.class);
    public static final Property<Integer> FUNCTION_PARAMETER_COUNT = new Property<>(Identifiers.FUNCTION_PARAMETER_COUNT, Integer.class);

    /** Positive semantic proof of an invalid callable type, independent of diagnostic visibility. */
    public static final Property<Boolean> INVALID_FUNCTION_TYPE = new Property<>(Identifiers.INVALID_FUNCTION_TYPE, Boolean.class);
    public static final Property<Boolean> INVALID_DEFAULT_NAME = new Property<>(Identifiers.INVALID_DEFAULT_NAME, Boolean.class);
    public static final Property<Integer> FUNCTION_PARAMETER_POSITION = new Property<>(Identifiers.FUNCTION_PARAMETER_POSITION, Integer.class);
    public static final Property<Integer> DEFAULT_APPLICATION_POSITION = new Property<>(Identifiers.DEFAULT_APPLICATION_POSITION, Integer.class);

    /** A signed 32-bit constant computed by analysis, separate from a literal's written value. */
    public static final Property<Integer> CONSTANT_VALUE = new Property<>(Identifiers.CONSTANT_VALUE, Integer.class);
    /** Exact nonnegative value of a proven unsigned integer expression. */
    public static final Property<BigInteger> UNSIGNED_CONSTANT_VALUE =
        new Property<>(Identifiers.UNSIGNED_CONSTANT_VALUE, BigInteger.class);

    /** The ordinary C++ target widths and plain-char sign, stored on a translation unit. */
    public static final Property<Integer> CPP_CHAR_BITS = new Property<>(Identifiers.CPP_CHAR_BITS, Integer.class);
    public static final Property<Integer> CPP_SHORT_BITS = new Property<>(Identifiers.CPP_SHORT_BITS, Integer.class);
    public static final Property<Integer> CPP_INT_BITS = new Property<>(Identifiers.CPP_INT_BITS, Integer.class);
    public static final Property<Integer> CPP_LONG_BITS = new Property<>(Identifiers.CPP_LONG_BITS, Integer.class);
    public static final Property<Integer> CPP_POINTER_BITS = new Property<>(Identifiers.CPP_POINTER_BITS, Integer.class);
    public static final Property<Boolean> CPP_PLAIN_CHAR_SIGNED = new Property<>(Identifiers.CPP_PLAIN_CHAR_SIGNED, Boolean.class);
    public static final Property<String> CPP_NARROW_STRING_ENCODING = new Property<>(Identifiers.CPP_NARROW_STRING_ENCODING, String.class);
    public static final Property<String> CPP_NARROW_ENCODING = new Property<>(Identifiers.CPP_NARROW_ENCODING, String.class);
    public static final Property<String> CPP_WIDE_ENCODING = new Property<>(Identifiers.CPP_WIDE_ENCODING, String.class);
    public static final Property<String> CPP_WCHAR_UNDERLYING = new Property<>(Identifiers.CPP_WCHAR_UNDERLYING, String.class);
    public static final Property<String> CPP_NARROW_FALLBACK = new Property<>(Identifiers.CPP_NARROW_FALLBACK, String.class);
    public static final Property<String> CPP_WIDE_FALLBACK = new Property<>(Identifiers.CPP_WIDE_FALLBACK, String.class);
    public static final Property<String> CPP_FLOAT_FORMAT = new Property<>(Identifiers.CPP_FLOAT_FORMAT, String.class);
    public static final Property<String> CPP_DOUBLE_FORMAT = new Property<>(Identifiers.CPP_DOUBLE_FORMAT, String.class);
    public static final Property<String> CPP_LONG_DOUBLE_FORMAT = new Property<>(Identifiers.CPP_LONG_DOUBLE_FORMAT, String.class);

    private Properties() {
    }
}
