/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.graph;

/**
 * A directed relation produced by analysis, separate from the syntax tree's child roles.
 */
public enum Relation {

    /**
     * A lexical scope declares one syntax occurrence directly in that scope.
     */
    DECLARES,

    /** A function declaration occurrence to the original parameter supplying an available default. */
    AVAILABLE_DEFAULT,

    /** A nonexecuting effective-argument proof identifies the selected visible callable. */
    EFFECTIVE_TARGET,

    /** One actual written call to an independent application of a trailing default slot. */
    HAS_DEFAULT_APPLICATION,

    /** A detached default application to its original declaration parameter. */
    APPLICATION_PARAMETER,

    /** A detached default application to the unchanged written default expression. */
    APPLICATION_EXPRESSION,

    /** A detached default application to the original proved conversion, if required. */
    APPLICATION_CONVERSION,

    /** One written occurrence refers to its proved same-region semantic entity. */
    HAS_ENTITY,

    /** A semantic entity is indexed in this exact lexical declaration scope. */
    ENTITY_SCOPE,

    /** A semantic entity has this proved canonical type. */
    ENTITY_TYPE,

    /** The only proved definition occurrence of an entity, when unique. */
    ENTITY_DEFINITION,

    /**
     * A name use refers to the declaration resolved by name lookup.
     */
    REFERS_TO,

    /** A written named call to one ordinary visible function declaration occurrence, before overload selection. */
    CALL_CANDIDATE,

    /** The lexical scope at which ordinary called-name lookup found or stopped on a name. */
    CALL_LOOKUP_SCOPE,

    /**
     * A call site refers to the resolved callable declaration.
     */
    CALLS,

    /** A written default-expression call to its proved declaration-context target, not an executed call site. */
    DEFAULT_CALL_TARGET,

    /**
     * A node refers to its computed type.
     */
    HAS_TYPE,

    /** Parameter to its proved declared type before array/function adjustment, when different from HAS_TYPE. */
    HAS_WRITTEN_TYPE,

    /** Function occurrence to its proved complete fixed functional type; HAS_TYPE retains its result. */
    HAS_FUNCTION_TYPE,

    /** Function type to the canonical type of its returned value. */
    TYPE_RESULT,

    /** Function type to one explicitly indexed parameter slot. */
    TYPE_PARAMETER,

    /**
     * A problematic node refers to a separate diagnostic, not a syntax child.
     */
    HAS_DIAGNOSTIC,
    /** Translation unit to an occurrence of a preprocessing directive. */
    HAS_DIRECTIVE,
    HAS_LINE_MAPPING,
    /** Included syntax or preprocessing node to the directive that introduced its physical occurrence. */
    FROM_INCLUDE,
    /** A successful include directive to another include directive written in that occurrence. */
    HAS_NESTED_INCLUDE,

    /** Translation unit to an original non-selected conditional branch body. */
    HAS_INACTIVE_CODE,

    /** Translation unit or syntax node to an invocation responsible for its text. */
    HAS_MACRO_EXPANSION,
    /** Translation unit to a definition, or an expansion to its operative definition. */
    HAS_MACRO_DEFINITION,
    /** One rescan to another which it triggered. */
    NESTED_MACRO_EXPANSION,
    /** Definition to written token, or expansion to output token. */
    HAS_MACRO_TOKEN,
    /** Definition to its physically written name token. */
    HAS_MACRO_NAME,
    /** Definition to a written parameter, in token-index order. */
    HAS_MACRO_PARAMETER,
    /** Translation unit or pending expression to the collected invocation. */
    HAS_MACRO_INVOCATION,
    /** Invocation to a raw positional argument range. */
    HAS_MACRO_ARGUMENT,
    /** Invocation to its physically written closing parenthesis, if present. */
    HAS_MACRO_CLOSING,
    /** An emitted token to the original token written in a definition or argument. */
    MACRO_TOKEN_ORIGIN,
    /** A checked conditional directive to an individually decoded operand. */
    HAS_CONDITION_OPERAND,
    /** A string token constituent to its exact emitted preprocessing token. */
    STRING_PART_ORIGIN,
    /** An emitted token or syntax occurrence to the single written argument. */
    MACRO_ARGUMENT_ORIGIN,

    /** A construction opens this lexical scope. */
    HAS_SCOPE,

    /** A lexical scope is immediately enclosed by another scope. */
    PARENT_SCOPE,

    /** A derived type or function parameter slot points at its canonical component type. */
    TYPE_ELEMENT,

    /** A cv-qualified type points to the unqualified type of the same level and representation. */
    TYPE_UNQUALIFIED,

    /** A class type points at the declaration that identifies it. */
    TYPE_DECLARATION,

    /** An actual unnamed class-specifier to its first directly denoting typedef, for linkage only. */
    LINKAGE_TYPEDEF,

    /** An application site points to the conversion used there. */
    HAS_CONVERSION,

    /** An implicit conversion points to the unchanged source expression. */
    CONVERSION_SOURCE,

    /** Callable definition to its detached entry; not a control-flow transition. */
    HAS_ENTRY,

    /** Callable definition to its detached normal exit; not a control-flow transition. */
    HAS_EXIT,

    /** Guaranteed intraprocedural control-flow transition. */
    CFG_NEXT,

    /** Unordered evaluation group to a required member's entry; not sequencing. */
    CFG_EVALUATES,

    /** Contextual default evaluation to its original written expression; not a transition. */
    CFG_DEFAULT_ORIGIN,

    /** Contextual default evaluation to its actual ordinary call. */
    CFG_DEFAULT_CALL,

    /** Contextual default evaluation to its independently proved argument application. */
    CFG_DEFAULT_APPLICATION,

    /** Contextual root named-call evaluation to its declaration-context proved target. */
    CFG_DEFAULT_CALL_TARGET,

    /** Control continues here when the evaluated predicate is true. */
    CFG_TRUE,

    /** Control continues here when the evaluated predicate is false. */
    CFG_FALSE,

    /** Initializer value to initialized storage occurrence. */
    DFG_INITIALIZES,
    /** Reaching value or definition to the read that consumes it. */
    DFG_READ,
    /** Value contributing to a write, directed to the write occurrence. */
    DFG_WRITE,
    /** Actual argument to its formal parameter occurrence. */
    DFG_ARGUMENT,
    /** Returned value or return occurrence to its caller's result. */
    DFG_RETURN,

    /** Contextual occurrence to its original syntax; not a data flow. */
    FLOW_ORIGIN,
    /** Contextual occurrence to its call site; not a data flow. */
    FLOW_CALL,
    /** Contextual occurrence to its receiver declaration; not a data flow. */
    FLOW_RECEIVER;

    /** Whether following this edge propagates values, rather than describing provenance. */
    public boolean isDataFlow() {
        return switch (this) {
            case DFG_INITIALIZES, DFG_READ, DFG_WRITE, DFG_ARGUMENT, DFG_RETURN -> true;
            default -> false;
        };
    }
}
