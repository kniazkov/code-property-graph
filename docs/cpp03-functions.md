# C++03 function types, parameters and redeclarations

## Written parameter clauses (#605)

At #605, a simple function or constructor owned one direct `FunctionSuffix` node. The newer #607 model below retains this historical JSON.
The old `parameters()` API remains an immutable projection of its ordered ordinary
parameters; each parameter actually belongs to the suffix, not to both owners.
Historical JSON with direct parameter children remains readable and round-trips
without synthesizing a suffix whose original spelling cannot be known.

```cpp
int f();
int g(void);
int h(int,...);
int i(...);
int j(int...);
int run(){return f();}
class C{C(void){} int m(int x,const int* p)const{return x;}};
```

Parse with `new Parser(Language.CPP03)` or use
`java -jar target/cpg-0.0.1.jar --language cpp03 example.cpp --json example.json --svg example.svg`.
`f` and `g` take no ordinary parameters, but only `g` contains
`VoidParameterClause` at the actual `void` token. `h`, `i`, and `j` contain
an `Ellipsis` node at the actual three dots; only `h` has
`precededByComma=true`. The suffix includes its parentheses when every token
can be represented in one physical source envelope. A mixed-source clause
has no invented physical envelope. Method `const` remains separate, as before.

Direct named/qualified/non-sole void parameters are diagnosed with
`syntax.invalidVoidParameter`; `void*` is permitted. An extra token after
ellipsis receives `syntax.invalidParameterEllipsis`. A complete simple
function definition inside a block receives `syntax.blockFunctionDefinition`
at its opening body brace, recovering only the actual balanced body when
available. An independent subsequent declaration or statement is kept.

The graph retains prototype versus definition scopes, ordinary parameter
types and the existing result-type interpretation. No canonical function
type, default arguments, or variadic overload/argument processing is inferred.
A visible potentially viable variadic call competitor prevents an arbitrary
fixed target. Interprocedural call dataflow and default-constructor field
initialization do not pretend a variadic constructor/function is a fixed
signature. A typedef of void, additional parameter restrictions and argument
processing remain #376/#380/#382/#384; canonical signatures remain #373.
Common function declarators/definitions are #607; namespace/qualified definitions #395/#415, function-try-block #431.

A sole unnamed bare named type with unknown or proven void type blocks a guessed arity; a known non-void alias keeps its ordinary parameter behavior. GCC 14.2 and Clang 19.1 with `-std=c++03 -pedantic-errors -fsyntax-only` accepted the example and sole `typedef void V; int alias(V);`, and rejected named/non-sole/qualified direct void, extra tokens after ellipsis and a function definition in a block. These are syntax controls, not evidence that the project implements the remaining semantics.


## Recursive written declarators (#606)

```cpp
int (*fp)(int);
int (*a[2])(int);
extern int (&r)(int);
typedef int F(int);
void f(int g(int), int (*p)(int));
int (*good())[3];
void probe() { sizeof(int (*)(int)); }
```

Parse with the same CLI above. The recursive declarator has one declared
name; the grouping and each direct suffix own their own source fragment.
At every level, `suffixes()` is the written-order list (array or function).
`arrays()` remains an immutable array-only projection. A level with only
arrays retains the historical JSON `arraySpecifier` child role; a level with
a function uses one ordered `declaratorSuffix` child role, never both.
Old JSON remains readable; cloning and immutable node replacement preserve
the sequence. `modifiers()` gives the base-to-name construction order:
for `a` it is function, pointer, array; for `good` it is array, pointer,
function. The latter became a common callable occurrence in #607 below; at #606 plain function and constructor headers retained their earlier model.

A function suffix inside a declarator or type-id has its own prototype
scope. Its named parameters do not become declarations of the surrounding
function or translation unit; an earlier parameter can shadow a name
within subsequent parameters of the same clause. Empty clauses, the literal
`void` clause, and all three written ellipsis forms retain the same nodes
as simple headers. The supported abstract cases include `int (*)(int)`,
`int ()` and `int (void)`. A lone parenthesized identifier in an ordinary
parameter still follows the legacy grouped-name interpretation; contextual
named-type ambiguity, remaining qualifiers and common callable
declaration/definition integration remain #607/#375.

Function-containing chains do not publish a guessed canonical type or
`HAS_TYPE`, even for pointers or arrays around a function. A simple nested
parameter may still have a proved type. An invalid written array of
functions, such as `int bad[2](int);`, or a function returning an array,
such as `int bad(int)[2];`, is retained structurally without a premature
semantic error. Canonical function type and derived-type legality remain
#373/#375/#376. Pointer-to-member #412, reference binding #448/#449 and
abstract class restrictions #563 are unchanged. Missing delimiters and
invalid clauses retain the diagnostic and recover at the next independent
declaration.

With `-std=c++03 -pedantic-errors -fsyntax-only`, GCC and Clang accept the
example above, and reject each invalid form just listed and malformed
parameter clauses. These are independent compiler controls, not evidence
of the project's deferred semantics.

## Common callable declarations and definitions (#607)

Ordinary function and member headers use the same recursive modifier sequence as
object declarators. A function owns one name-free `ParameterDeclarator` under
the `declarator` role, and its own name remains the only declaration occurrence.
The last modifier in base-to-name order must be a functional suffix for the
name to denote a function. The earlier clauses denote derived result types.

```cpp
typedef int T;
int *g(int);
int (*good())[3];
int (*fp)(int);
typedef int F(int);
T f(int);
int run(){int local(int);return f();}
```

Use the same CLI above. The call in this exact issue example has no argument,
so it must not be linked to `f(int)`. Replace it by `f(1)` for an independent
valid GCC/Clang control. `g`, `good`, `f` and `local` are functions; `fp`
is an object and `F` a type alias. `parameters()` and `suffix()` project only
the name-adjacent clause without adding another structural child. The exact
named base token, e.g. `T`, is retained; an ordinary scalar or pointer result
continues to use the old written/normalized result API and a proved result
type. A complex result such as `good` has no simple return-type property or
`HAS_TYPE`; use its written base and modifier sequence instead. A returned
function's named parameters have an independent prototype scope, not the
definition's parameter scope. A method's existing trailing `const` belongs
only to the named method level. Both historical direct parameter JSON and
the historical direct `functionSuffix` role remain readable.

A complete recursive function definition in a block is rejected at its body
brace; its balanced body is skipped without consuming the next declaration.
A local prototype is a real callable declaration and does not execute its
parameter clause. Where the same physical tokens admit both a declaration
and an expression statement, the graph retains two distinct alternatives.
Only proved name-category evidence commits one branch; an unknown candidate
can hide an outer name but never becomes a speculative call target.

Function-type identity, general qualifiers, derived-type legality, overload
and additional contextual rules remain #373/#375/#376/#377/#378/#464.
Mixed declaration lists remain #551, qualified names #409 and friend/function
specifiers #432/#462. No function type is inferred from the structural chain.

## Canonical fixed function types and result compatibility (#373)

```cpp
int inc(int x) { return x + 1; } int f() { return inc(2); }
```

Run `java -jar target/cpg-0.0.1.jar --language cpp03 example.cpp --json example.json --svg example.svg`.
A function declaration with a proved fixed signature retains its historical
`HAS_TYPE` edge to the result type. Its separate `HAS_FUNCTION_TYPE` edge
leads to a detached `ComputedType` of kind `FUNCTION`. The latter has a
`TYPE_RESULT` edge to the same canonical result type and a
`functionParameterCount` property. Every `TYPE_PARAMETER` edge leads to a
detached `FunctionTypeParameter` with an explicit zero-based
`functionParameterPosition`; its `TYPE_ELEMENT` points to the canonical
parameter type. Thus `int(int,int)` contains two distinct positions even when
both refer to the very same int node. Relation iteration order is irrelevant.

```java
ComputedType type = graph.functionType(inc).orElseThrow();
FunctionSignature signature = graph.functionSignature(type).orElseThrow();
ComputedType result = signature.result();
List<ComputedType> parameters = signature.parameters();
```

These methods reject missing, inconsistent, or duplicate signature facts
rather than treating an incomplete list as empty. In particular the function's
legacy result must agree with its new result edge. Old JSON without a signature
still supports the original `HAS_TYPE` access; no extra signature is guessed.
A newly parsed literal `void` clause and empty `()` share a zero-position
signature. Parameter names, definition bodies and occurrence ranges never
participate in canonical identity. Interning uses the actual component
identities, in a thread-safe pool belonging to one analysis run; type-equivalent
prototypes and definitions share a signature without merging their separate
declaration occurrences. A differently ordered parameter list, different
result type or incompatible component representation has a different type.

The written `NamedCall inc(2)` points to `inc` via `CALLS`, whereas its
`HAS_TYPE` is the result int, never the FUNCTION node. The graph records the
supported data-flow origins of the return (argument 2 and literal 1), not
a proof that the program evaluates the expression to 3. Equal signatures
alone do not select between multiple declaration occurrences.

No fixed signature is published for a missing component, unproved grouped
parameter interpretation, variadic clause, method const clause or a result
requiring recursive function/array/reference construction. Direct
array/function/reference parameters and removal of top-level cv qualification
are not guessed; their adjustments are #374/#375. A proved pointer-to-const
parameter remains different from a pointer to mutable int. Canonical
nested function and pointer types, additional qualifiers, illegal results
and parameters, alias-void normalization, and overload/redeclaration
resolution remain separate tasks #374–#378/#380. The existing written
syntax and independently proved result and parameter types survive.

## Parameter adjustment and signature qualification (#374)

```cpp
int f(int a[3], const int b); int f(int *a, int b);
```

Run the same JAR CLI above. Both declarations have the same
`HAS_FUNCTION_TYPE` and remain distinct declaration occurrences. A parameter
variable of written array or function type has an actual `HAS_TYPE` pointer.
Its additional `HAS_WRITTEN_TYPE` edge retains the canonical type before
adjustment, including the exact written array bound or the written function
type. `graph.parameterWrittenType(parameter)` reads that edge (validating the
actual pointer and element), or returns the unchanged `HAS_TYPE` for ordinary
parameters and historical JSON.

For `int a[3][4]`, the written type is array 3 of array 4 of int. The actual
parameter type is pointer to array 4 of int; only the outer dimension is
adjusted. `int a[][4]` and an equivalent array alias have the same adjusted
type, and an omitted bound remains explicit in the written type. A proved
qualifier on an array alias is transferred to its elements, not to the
new pointer. A written function parameter such as `int cb(int)` becomes a
pointer to its canonical function type, identical to `int (*cb)(int)`.
The recursive function suffix within a parameter is constructed from the
already-adjusted, normalized nested parameters, not by guessing a name.

The parameter object's `HAS_TYPE` retains its top-level cv, for example
`const int b` or `int *const p`. The function type's ordered positions use
the unqualified version of that level only. `const int *p` is distinct
from `int *p` because the const qualifies the pointee, not the pointer.
A written register specifier remains on the variable without changing its
canonical signature. The syntax tree always retains original parameter names,
qualifiers, modifiers, clause structure and source ranges.

The actual pointer parameter participates in the existing variable lookup,
`sizeof` (target pointer size, not written array size) and supported
data-flow reads. Exact call matching may use the proved normalized signature;
the call still has its own result type and actual `CALLS` target. For example,
a scalar int argument may exactly match a const int by-value parameter, but
equal signatures of repeated declarations do not yet merge those occurrences.
Array-argument decay and call-through-pointer resolution are not invented by
this parameter adjustment.

The general construction of function-pointer objects, function typedefs and
standalone function type-ids, remaining function cv/exception and variadic
identity, reference parameter contexts, and invalid derived combinations
remain #375–#378/#380/#381. A nonconstant/invalid array bound is not treated
as omitted; a bad header does not erase the next independent function.
The exact corpus example's braced initializer remains unsupported; the
function parameter type and written call syntax are retained without
claiming a target or evaluated value for that unproved call. This section
extends the conservative #373 profile above only for proved parameter types.

## Function-pointer object and type-id construction (#623)

```cpp
int f(int x); int (*fp)(int); int *g(int); int (*arr[2])(int);
int (*const volatile cv)();
```

Use the same CLI with JSON and SVG output. The object `fp` has a pointer
`HAS_TYPE`; following its `TYPE_ELEMENT` reaches the same canonical
FUNCTION that `graph.functionType(f)` returns. The named function `g`
instead has a pointer **result** (its legacy HAS_TYPE remains a result
type). The array `arr` has bound two and the pointer-to-function element.
The const and volatile qualifiers of `cv` apply to the pointer, not the
zero-parameter function reachable through it.

The fixed-signature type-id `int (*)(int)` and pointer typedef
`typedef int (*P)(int);` use the same type identity as the equivalent
object declaration. Nested parameter clauses, visible aliases and repeated
equivalent typedefs are evaluated before their dependent type, in an
explicit stack of dependencies; an unresolved dependency cannot be
mistaken for an already resolved different shape. The same evaluator
privately compares aliases in REFERS_TO-only analysis, without publishing
type edges or diagnostics. Each declaration retains its own source range,
identifier, modifier sequence and declaration occurrence. Independent
declarators do not share a pointer or array layer merely because their
base type-specifiers occur in the same declaration.

A direct array of functions, an unknown parameter type, an unsupported
variadic clause or a bad array bound do not acquire a fabricated type.
The existing invalid-array-bound diagnostic keeps the actual bound's
range; generalized invalid-function diagnostics are #376. Qualified
function results, complex returned types and function-reference layers
remain #624/#376; function typedefs (not typedefs of pointers) are #377.
This step neither proves the address of a function nor an indirect CALLS
target, and it does not implement function-to-pointer conversion; those
are subsequent tasks #621/#381. It does not reconcile repeated function
declarations or select overloaded functions (#379/#380).

The exact written example intentionally exercises type structure even without
an initializer on `cv`. GCC and Clang in strict C++03 mode reject that
uninitialized const pointer; adding `= 0` makes the compiler control valid.
This stage does not claim to diagnose missing object initialization.

## Complex results and function references (#624)

```cpp
int (&ref)(int); int &returns(int); int (*factory())(int);
```

Use the same CLI with JSON and Graphviz output. The declaration `ref`
is an object declaration with a REFERENCE type whose TYPE_ELEMENT is
the fixed FUNCTION returning int and accepting int. The named function
`returns` has a REFERENCE result whose TYPE_ELEMENT is int instead.
The named function `factory` has a POINTER result whose TYPE_ELEMENT is
the same fixed FUNCTION as the referent of `ref`. Its own signature has
no parameters. For a recursive header the last base-to-name function
suffix is the named callable, while any earlier function suffix belongs
to the result type; the independent prototype scopes and indexed
TYPE_PARAMETER positions are retained.

HAS_TYPE on a named callable remains the computed **result**, and
HAS_FUNCTION_TYPE denotes the entire function. The old simple written
result accessor remains null when the recursive header has no simple
spelling; it is not replaced by a fabricated type name. The base CV
flags of a complex header are explicitly preserved from expanded tokens,
including those supplied by a macro. Historical recursive JSON lacking
those flags still reads and round-trips, but reanalysis does not guess
new complex result facts from possibly macro-obscured spelling.
Existing simple-header JSON remains compatible.

Equal complex results and parameters produce one canonical signature
for separately retained prototypes and definitions. References to functions,
pointers to functions, functions returning references or pointers, and
the corresponding pointer-to-array result forms have different
structural identities. A bare alias of a proved reference can be a
function result. A direct function-shaped reference parameter is a
structural signature component, but no reference binding is inferred
from that type. Reference-returning calls do not acquire a reference
expression HAS_TYPE, and a reference parameter does not become an
exact overload/argument match based only on its type identity.

A direct array or function result, unknown signature component,
unproved cv-qualified function result or variadic function identity
is withheld. Existing diagnostics retain exact spans for invalid
reference-to-void and array-of-reference forms; general derived-form
legality remains #376. Address-taking and function-to-pointer conversion
are separate (#621/#381), as are reference binding and its data-flow
semantics (#448/#449), function typedef declaration semantics (#377),
and repeated declarations/overload selection (#379/#380).
The exact input intentionally contains an uninitialized reference object;
GCC/Clang reject it without an initializer. The external positive control
uses `extern int (&ref)(int);`. The CPG result is a type-structure claim,
not proof of successful object initialization.

## Explicit function address and fixed pointer initialization (#621)

```cpp
int f(int x); int (*fp)(int) = &f; int *g(int);
```

Run the same CLI with JSON and SVG. The operand of the explicit address
expression has REFERS_TO to the unique visible function occurrence and
HAS_TYPE equal to its HAS_FUNCTION_TYPE, not its legacy result. The
address's HAS_TYPE is a canonical pointer whose TYPE_ELEMENT is that
function type, identical to the type of fp. Grouping around the address
or its operand retains the same identity. A named function's result
and its address remain different types; the address of a variable uses
its actual object type as before.

When two proved fixed signatures differ in arity, result, ordered
parameters, nested pointer/reference/array structure or qualification,
the initializer retains its original expression and the existing
type.invalidAddressConversion diagnostic identifies the address range
with DIFFERENT_POINTEE. Object and function pointers are distinct;
identity initialization does not create an implicit conversion.
A missing type or an unresolved or incomplete signature is not proof
of incompatibility. Distinct type-node identities from an imported
graph do not by themselves establish a mismatch; actual components
must provide the evidence.

Name lookup must establish one declaration occurrence, not merely
equivalent prototypes. Overloaded and repeated visible function
declarations, unavailable names, member-function addresses and
function-reference expressions remain deferred. A bare function name
does not acquire an implicit pointer conversion. The written calls
`fp(1)` and `(*fp)(1)` do not imply a CALLS edge or result type;
ordinary proved direct calls retain their own target and result.
Overloads/redeclarations and indirect calls remain #379/#380/#381.

A local object with a proved function-pointer type and a type-compatible
initializer can have ordinary scalar DFG_INITIALIZES and DFG_READ
edges. Selecting the function address is not a read of function storage.
An unknown or incompatible initializer does not establish a reaching
definition, and an unproved write cannot preserve a stale definition.
This is storage/value-flow information, not evidence that an indirect
call targets the function or that a reference has been bound.

## Corpus acceptance and boundary of task #375 (#622)

The original address example and both C++03 corpus sources are checked
on the same graph implementation. The exact main input files are
[7/5 Typedef and Object Declarations](../specifications/cpp/03/tests/7-5/t_7_5_001.cpp)
and [3.9.2/1 Compound Types](../specifications/cpp/03/tests/3.9.2-1/t_3_9_2_1_001.cpp).
For CPG, supply a controlled header named `cassert` containing
`void assert(bool);` using the source provider or include directory.
The original source and include directive remain unchanged. This only
makes preprocessing reproducible: it does not model the standard assert
macro or evaluate its operands. GCC and Clang controls use the original
files with their real standard headers, separately from CPG.

- **7/5 T1:** MyInt is a type alias for the canonical int, and the type
  name of `MyInt x = 2` resolves to that alias. **T2:** the original
  `int (*fp)() = f;` is an object declaration with pointer-to-function
  type, whose element is the canonical type of the named function f.
  The bare initializer retains REFERS_TO to f but no expression type,
  conversion or DFG_INITIALIZES proving an implicit decay. The written
  `fp()` has no fabricated CALLS target or result type. The separate
  explicit-address example establishes identity for `&f`.
- **3.9.2/1:** since #700 the [exact original struct Point file](../specifications/cpp/03/tests/3.9.2-1/t_3_9_2_1_001.cpp)
  has the written struct, class type identity, an int field, the typed object
  and pointer declaration, and their actual receiver/operand name references.
  The two member accesses and address-of expression still have no proved
  result type, and no invented call target is selected. Independent witnesses
  for arrays, class/pointer types and references remain separate; they are
  not substitutes for the original. Named union syntax is now recognized,
  while enumeration and pointer-to-member recovery controls preserve the
  following independent class and int declarations.

The eight original acceptance criteria are traceable to the following
regressions. All are run on the same final revision, including their
JSON round trips and precision of type identities rather than strings.

| #375 criterion | Accepted implementation and regression evidence |
|---|---|
| 1. Original input, array of two, zero-parameter function, incompatible initialization | [#623 / PR 625](https://github.com/kniazkov/code-property-graph/pull/625), [#621 / PR 627](https://github.com/kniazkov/code-property-graph/pull/627): `CppFunctionPointerObjectTest.exactIssueDistinguishesFunctionObjectArrayAndQualifiedPointer`, `CppFunctionAddressTest.exactIssueAddressRefersToFunctionAndHasCanonicalPointerType`, `fixedMismatchHasPreciseDiagnosticsButUnknownAndAmbiguousAreNotMismatch`. |
| 2. Prototype/definition types and actual versus written calls | [PR 626](https://github.com/kniazkov/code-property-graph/pull/626): `CppComplexFunctionResultTest.aliasesNestedParametersComplexPrototypesAndIndependentModifiersStayCanonical`; PR 627: `CppFunctionAddressTest.groupedAddressOtherPointersAndDirectCallRemainDistinctFromIndirectSyntax`. |
| 3. JSON/ranges, diagnostics and continued independent syntax | PR 625–627: all original graph regressions round-trip; `CppComplexFunctionResultTest.historicalRecursiveJsonWithoutExpandedBaseMetadataRemainsReadableButDoesNotGuessCv`, `CppFunctionAddressTest.fixedMismatchHasPreciseDiagnosticsButUnknownAndAmbiguousAreNotMismatch`, and this task's exact compound recovery. |
| 4. #340, 7/4 and 8/1 recursive declarations, one declarator-id | PR 625: `CppFunctionPointerObjectTest.aliasesAndNestedParametersShareCanonicalTypesEvenInReferencesOnlyMode`, existing `CppInitDeclaratorIdsStatementTest` and `CppDeclaratorsStatementTest`; mixed lists remain #551. |
| 5. #344, 8/2, 8/3, 8.3/3, 7/4, 8.3/2 and 8/6 independent types | PR 625/626: the previous alias and recursive-result regressions cover independent declarators, their existing statement groups retain separate evidence. |
| 6. #346, 8.3.1/1 pointer CV and element direction | PR 625/627: exact pointer object and grouped explicit-address tests distinguish const/volatile at the pointer layer, preserve function type identity and leave its qualifiers unchanged. |
| 7. #351, 8.3/6 and 8.3.2/1 grouped reference/pointer and result topology | PR 626: `CppComplexFunctionResultTest.exactIssueSeparatesReferenceObjectReferenceResultAndNestedFunctionPointer` and alias/parameter/result test; existing parenthesized/reference groups check the structural distinctions without reference binding. |
| 8. #352, 8/4 and 8.3.4/1 valid pointer array versus invalid function array | PR 625: `CppFunctionPointerObjectTest.incompleteSignaturesInvalidArrayAndBadBoundDoNotInventTypes`; PR 626: `CppComplexFunctionResultTest.invalidDirectFunctionArrayOrReferenceToVoidLeavesFollowingResultAvailable`; existing declaration/array groups and the separate 3.9.2/1 T1 vector. |

The two new statement groups are intentionally PARTIAL. Remaining work
has existing tasks: [function typedefs #377](https://github.com/kniazkov/code-property-graph/issues/377),
[decay #444](https://github.com/kniazkov/code-property-graph/issues/444),
[indirect calls #381](https://github.com/kniazkov/code-property-graph/issues/381),
[redeclarations #379](https://github.com/kniazkov/code-property-graph/issues/379)
and [overloads #380](https://github.com/kniazkov/code-property-graph/issues/380),
[mixed lists #551](https://github.com/kniazkov/code-property-graph/issues/551),
[struct/union #385](https://github.com/kniazkov/code-property-graph/issues/385),
[union initialization #479](https://github.com/kniazkov/code-property-graph/issues/479),
[field access #392](https://github.com/kniazkov/code-property-graph/issues/392),
[class scope #388](https://github.com/kniazkov/code-property-graph/issues/388),
[class member access #421](https://github.com/kniazkov/code-property-graph/issues/421),
[enumerations #422](https://github.com/kniazkov/code-property-graph/issues/422)
and [enum representation #424](https://github.com/kniazkov/code-property-graph/issues/424),
[member pointers #412](https://github.com/kniazkov/code-property-graph/issues/412),
[qualified member declarations #409](https://github.com/kniazkov/code-property-graph/issues/409),
[static member definitions #419](https://github.com/kniazkov/code-property-graph/issues/419),
[language linkage #482](https://github.com/kniazkov/code-property-graph/issues/482),
[reference binding #448](https://github.com/kniazkov/code-property-graph/issues/448),
[derived-type legality #376](https://github.com/kniazkov/code-property-graph/issues/376)
and [function qualification #414](https://github.com/kniazkov/code-property-graph/issues/414).
Successful external execution is not a claim of equivalent CPG program
evaluation. No issue criterion requires declaring the remaining normative
rules FULL before these dependencies are proved.

## Invalid recursive function results and function arrays (#629)

```cpp
int (*good())[3]; int bad()[3]; int tail();
```

Use the same CLI with JSON and SVG. The computed result of good is a
POINTER to an ARRAY of three int objects, and its HAS_FUNCTION_TYPE
has that result. A function cannot return an ARRAY or FUNCTION directly:
bad retains its written recursive header, but no HAS_TYPE or
HAS_FUNCTION_TYPE is invented. Its semantic diagnostic is
`type.invalidFunctionResult [ARRAY_RESULT]` at the exact result
suffix `[3]`. The next independent function tail still has a proved
int result. Direct function results use `FUNCTION_RESULT` at the
offending returned clause. A nested function suffix returning a proved
array/function is checked before wrapping that invalid type in a pointer.

A typedef denoting an array (even of omitted bound) cannot be a direct
result; the diagnostic addresses its type identifier. A pointer or
reference to that same array is a valid result, with canonical element
identity, as is a pointer or reference to a function. Prototypes and
definitions with equal wrapped results share their functional type while
remaining separate declaration occurrences. An array of proved function
elements reports `type.invalidArrayElement [FUNCTION_ELEMENT]` at its
array suffix; an array of function pointers remains valid.
An explicit ellipsis can establish the forbidden function layer without
constructing a fabricated fixed variadic signature. Unproved component
types or nonconstant, unresolved bound expressions do not establish a
new diagnosis or type, unlike a written omitted array bound.

Positive proof of an invalid callable type sets the graph property
`invalidFunctionType` even with diagnostics OFF. A reachable written
call to that declaration has no CALLS target or result type; a valid
direct call retains them. Absence of result evidence alone is not
the same as positive invalidity, so historical unknown-name/result
handling and other calls are not reinterpreted. JSON preserves the
diagnostic, its range and the invalidity property. This is not overload
selection or a claim about reference binding.

Parameter restrictions on pointers/references to arrays of unknown
bound and type definitions in a function header remain
[#630](https://github.com/kniazkov/code-property-graph/issues/630)
and [#631](https://github.com/kniazkov/code-property-graph/issues/631);
function typedefs [#377](https://github.com/kniazkov/code-property-graph/issues/377)
and class completeness [#385](https://github.com/kniazkov/code-property-graph/issues/385),
[#386](https://github.com/kniazkov/code-property-graph/issues/386),
[#387](https://github.com/kniazkov/code-property-graph/issues/387)
are separate. The final exact 8.3.5/6 corpus group belongs to #631.

## Array parameter restrictions (#630)

```cpp
void ok(int a[]); void bad(int (*p)[]); void ref(int (&r)[]); void known(int (&r)[3]); int tail();
```

Run the same C++03 CLI with JSON and SVG. The written array of unknown
bound in ok is adjusted to pointer-to-int, retaining HAS_WRITTEN_TYPE.
The immediate pointer or reference to an array of unknown bound in bad
and ref instead receives `type.invalidArrayParameter` with reason
`POINTER_TO_UNKNOWN_BOUND` or `REFERENCE_TO_UNKNOWN_BOUND` at the omitted
bound `[]`; an equivalent typedef use identifies the alias token.
Neither the invalid parameter nor its callable signature is created.
The independently proved return type is retained, but the
`invalidFunctionType` property prevents CALLS/result inference even
when diagnostics are disabled. The following declaration tail is intact.
Known-bound pointers and references to arrays have canonical structural
types; a reference parameter is not proof of binding or local scalar
storage. Prototypes and definitions compare adjusted canonical types
without merging declaration occurrences or guessing overloads.

The deliberately narrow check follows the immediate referent boundary
of #630: pointer-to-pointer to an unknown-bound array is not rejected;
an unproved expression in a written bound is not an omitted bound.
Compiler controls are version-sensitive: GCC 14.2 in strict C++03 mode
rejects these direct pointer/reference forms and also rejects the deeper
pointer case; Clang 19.1 accepts them (later defect-resolution behavior).
The graph implements the stated C++03 task boundary, not a claim of
agreement between compilers. General reference binding, decay,
redeclaration reconciliation, overload selection and the final
8.3.5/6 corpus acceptance remain separate.

## Type definitions in function headers and 8.3.5/6 acceptance (#631)

```cpp
void bad(class Local {} x); int tail();
```

Run the C++03 CLI with JSON and SVG as above. The class-specifier
`class Local {}` is a positive written definition, not an elaborated
type name. It is rejected with `syntax.typeDefinitionInFunctionHeader
[PARAMETER, CLASS]` at that complete specifier. The surrounding
declaration is retained as one ErrorDeclaration (or ErrorStatement for
a block prototype), without publishing a class, a callable or a
signature. The following declaration tail has its canonical int result.
The same diagnostic uses RETURN when a complete recursive named
function declarator proves the result position, and STRUCT or UNION
for those class keys. Standalone class definitions, use of an already
defined class by its name, elaborated types without bodies, and
unproved object declarators are not reclassified by this check.
Balanced class bodies are recognized without adding general class-body
or inheritance semantics; malformed or unproved specifiers retain the
existing recovery policy. A recovered member or block declaration does
not consume its following sibling.

The final group 8.3.5/6, Function Type Restrictions, keeps distinct
evidence:

- T1 is the unchanged corpus file
  `specifications/cpp/03/tests/8.3.5-6/t_8_3_5_6_001.cpp`.
  It proves the pointer-to-array[3] result, the original direct f()
  call and supported subscript type. The controlled cassert source
  supplies only a named declaration. The static braced initialization
  remains unimplemented ([#475](https://github.com/kniazkov/code-property-graph/issues/475),
  [#477](https://github.com/kniazkov/code-property-graph/issues/477));
  the exact diagnostics and recovered later code are checked without
  claiming that CPG evaluates the original runtime assertion.
- T2 is the forbidden direct array-result vector in the corpus Markdown
  table (there is no separate T2 .cpp file). The exact #376 fixture
  `int (*good())[3]; int bad()[3]; int tail();` is the independent
  witness used in [PR #632](https://github.com/kniazkov/code-property-graph/pull/632).
  Direct array/function results and arrays of functions stay invalid;
  valid pointer/reference wrappers and arrays of pointers are distinct.
- [PR #633](https://github.com/kniazkov/code-property-graph/pull/633)
  proves the parameter adjustment and immediate unknown-bound referent
  restrictions, alias identity, diagnostics, preservation of unknown
  bounds, distinct prototype and definition nodes, and no speculative
  CALLS/result or reference binding.

The group remains PARTIAL. Class completeness in definitions versus
prototypes, including the nested member-specification exception, belongs
to [#385](https://github.com/kniazkov/code-property-graph/issues/385),
[#386](https://github.com/kniazkov/code-property-graph/issues/386) and
[#387](https://github.com/kniazkov/code-property-graph/issues/387).
Unproved recursive forms and function typedefs
([#375](https://github.com/kniazkov/code-property-graph/issues/375),
[#377](https://github.com/kniazkov/code-property-graph/issues/377)),
enum syntax and representation
([#422](https://github.com/kniazkov/code-property-graph/issues/422),
[#424](https://github.com/kniazkov/code-property-graph/issues/424)),
function qualification [#414](https://github.com/kniazkov/code-property-graph/issues/414)
and reference binding [#448](https://github.com/kniazkov/code-property-graph/issues/448)
remain separate. Real GCC/Clang compilation and execution of T1 with
the actual standard header are independent control evidence, not CPG
interpreter execution.

## Canonical fixed function typedefs (#635)

```cpp
typedef int F(int); typedef F G; typedef int G(int); G *p; G &r = *p;
```

Use the same C++03 CLI with JSON and SVG. The written typedef declarator
with a name-adjacent function suffix is a type alias, not a callable.
F and both G declarations have the same canonical FUNCTION type:
int result and one int parameter slot. The chain's actual type name
and both later G use tokens have REFERS_TO edges. The repeated
equivalent aliases resolve through the shared type dependency evaluator
to the earliest G; a conflicting parameter type does not resolve by
equal size or written name. In REFERS_TO-only mode this comparison
does not materialize any public HAS_TYPE edges.

The pointer p and reference r have distinct wrapper kinds around that
same function identity. A parameter written with a bare fixed function
typedef adjusts to the canonical pointer; HAS_WRITTEN_TYPE preserves
the original functional type. A written pointer or reference wrapper
keeps its structural identity, without claiming reference binding.
An array of pointers stays valid, but an array of known function alias
elements, or a direct function result alias, receives the previous
precise derived-type diagnostics. Unknown/variadic components and
unsupported function cv contexts ([#414](https://github.com/kniazkov/code-property-graph/issues/414))
do not materialize a guessed fixed type.

At this intermediate stage `F f;` remains a written declaration
without HAS_TYPE or HAS_FUNCTION_TYPE on f, and it is not a Function
node or a proved call target. Its type identifier can refer to F.
Classification is specifically [#636](https://github.com/kniazkov/code-property-graph/issues/636);
invalid alias definitions/initializers are [#637](https://github.com/kniazkov/code-property-graph/issues/637),
and alias-call/address acceptance and final 8.3.5/7 coverage belong to
[#638](https://github.com/kniazkov/code-property-graph/issues/638).
The exact original T1 corpus file is also tested here: its typedef
and explicitly written function definition share a canonical type,
but the still-unclassified bare prototype and duplicate-name call
remain unproved until those stages and normal redeclaration handling
[#379](https://github.com/kniazkov/code-property-graph/issues/379),
[#380](https://github.com/kniazkov/code-property-graph/issues/380).
No runtime evaluation or indirect CALLS is added by this stage.

## Function declarations through a proved alias (#636)

```cpp
typedef int F(int); F f; void outer(){ F local; } struct C { F member; }; F *p;
```

This exact issue input is retained. In the supported unit and block
contexts f and local are Function declaration occurrences with no body
and no written parameter or result syntax. Their written alias identifier
has REFERS_TO to the typedef; the separate `aliasDeclarator` child
records the actual name-token fragment and ordinal. It is not another
declaration. HAS_FUNCTION_TYPE refers to the canonical functional type
of F and HAS_TYPE to its result, without copying the typedef's syntax,
parameter names, source ranges or creating a synthetic empty parameter
clause. The legacy result spelling is absent. p is still a pointer
object. Since #700 the [original struct C fixture](../src/test/resources/fixtures/cpp/03/functions/function-alias-declaration.cpp)
has its actual public-default member occurrence and the same proved
alias-backed declaration, without copied parameters. The independent class
witness remains tested. #701 establishes compatible same-scope redeclaration
identity and unique visible definitions; broader member scope rules remain separate.

Classification is a private semantic syntax selection: after ordinary
alternatives are resolved, the same lexical scope/declaration passes
and shared canonical alias resolver prove the current named type.
No temporary facts or duplicate nodes are exposed. Only a single,
unqualified, modifier-free declarator with no initializer in the
supported unit/block/class context is reclassified; ordinary aliases
of scalar/pointer types, shadowed or conflicting names, unproved types,
mixed lists ([#551](https://github.com/kniazkov/code-property-graph/issues/551)),
and unsupported storage/qualifier/grouped forms retain their written
boundary. Syntax-only mode is unchanged. REFERS_TO-only mode can commit
the proved syntax without publishing the private HAS_TYPE evidence.
Actual macro name fragments and per-unit target models are retained
across the tree replacement and JSON round-trip.

Even though the canonical signature exists, no CALLS or address type
is inferred from a function alias declaration in this stage. In
particular, absence of written parameters does not mean zero arity,
and a potential competing alias declaration must not be removed from
overload candidates. [#637](https://github.com/kniazkov/code-property-graph/issues/637)
covers invalid definitions/initializers and
[#638](https://github.com/kniazkov/code-property-graph/issues/638) covers
computed-signature addresses/calls and the final 8.3.5/7 corpus.
The exact T1 source now has two distinct Function occurrences with
one canonical signature, an alias prototype and a written definition;
the repeated-name call remains unproved until those and
[#379](https://github.com/kniazkov/code-property-graph/issues/379) /
[#380](https://github.com/kniazkov/code-property-graph/issues/380).

## Rejected definitions and initializers through a function alias (#637)

```cpp
typedef int F(int); F bad {} int tail();
```

Run the C++03 CLI with JSON and SVG as before. The parser retains a balanced
bare two-name header as an ErrorDeclaration (or ErrorStatement in a block).
Its `rejectedAliasHeader` child records the actual type and declarator name
tokens and the complete braced span. There is no body AST, declaration of
bad, or copied typedef parameter list. Before semantic proof the diagnostic
is the generic expected-token error on the opening brace.

After the ordinary lexical and canonical alias proof, a proved FUNCTION
alias changes that error to `syntax.functionAliasDefinition [F, bad]`
on the whole braced span. The error still occupies the original header/body,
and tail remains an independent function declaration. The same proof works
for a supported class member, a direct block declaration and a typedef
chain. Unknown, later, conflicting and shadowed names retain the generic
syntax error, not a function-alias diagnosis. Actual token ordinals and
physical ranges survive JSON round-trip. A balanced range is required;
qualified, grouped, mixed or unbalanced headers keep the prior recovery
boundary.

`typedef int F(int); F bad=1;` is instead rejected with
`syntax.functionAliasInitializer [F, bad]` on the written initializer,
only after the same type proof. This invalid declaration is replaced by
an error, not a function, typed object or executable initializer. Ordinary
object and function-pointer initializers remain intact; unresolved bases
receive no new error. Already damaged or unresolved initializer syntax
keeps its old recovery, rather than hiding an earlier diagnostic. The precise source range of the rejected declaration
is preserved. No CALLS for the rejected name or implicit function decay is
introduced.

The original [8.3.5/7](../specifications/cpp/03/statements/8.3.5-7.md) T2
is the literal Markdown vector `F f { }`, tested without changing it
(only the typedef context is supplied). There is no separate T2 .cpp file.
GCC and Clang in strict C++03 mode independently reject that vector and the
exact issue fixture; the unchanged original T1 source is a positive
compile/run control. The sole corpus group and addresses/calls through
proved alias declarations remain [#638](https://github.com/kniazkov/code-property-graph/issues/638).
The class-key, mixed declarator and function-cv residuals of the previous
stage are unchanged.

## Direct calls and addresses through functional typedefs (#638)

```cpp
typedef int F(int); F f; F *p = &f; int use(){ return f(1); }
```

This is the exact #638 issue input; the original #377 input is the same
declaration and address without use. Run the C++03 CLI with JSON and SVG
as above. F denotes a canonical FUNCTION type whose result and sole
ordered parameter are int. f remains an alias-backed Function declaration,
with the actual alias identifier referring to F and the actual name token
as `aliasDeclarator`. It has no copied parameter or result syntax and
no body. Its HAS_FUNCTION_TYPE is F's type and HAS_TYPE is the result type.
The explicitly formed address &f has a pointer to that same function
type, and p has precisely the same pointer type.

The NamedCall f(1) retains the actual argument and source range. Its one
CALLS target is f, and HAS_TYPE is int. The resolver compares the validated
canonical parameter slots, not the empty written parameter projection.
A zero-parameter alias has genuinely zero canonical slots; repeated and
ordered types are compared by position. As elsewhere in the exact-call
subset, different arities or known nonmatching argument types are not
exact matches. Unknown arguments/signatures, reference binding and
unproved qualifications/conversions do not establish a target. Multiple
equally exact occurrences do not establish a target, including an alias
prototype plus its explicitly written definition with identical types.
A distinct exact candidate can be selected under the existing narrow
policy; this is not general C++ overload resolution.

The address proof requires a unique lexical REFERS_TO target in the
supported unit/block context and a complete canonical signature.
The prior pointer initializer compatibility check now also works for
these explicit addresses. Incompatible proved signatures are diagnosed
without erasing the actual address type. Structural reference wrappers
keep their canonical referent identity, not a proof of reference binding.
Bare function designators do not gain implicit decay; calls through
pointer variables or expression calls remain unresolved ([#381](https://github.com/kniazkov/code-property-graph/issues/381)). Supported
direct member lookups still obey the existing receiver/access checks;
pointer-to-member types and cv-function typedefs remain separate.
An unevaluated call can have a result type without a runtime CALLS edge.
There is no parameter/body AST to use for fictitious interprocedural flow.

### Acceptance of the four parts of #377

- [PR #639](https://github.com/kniazkov/code-property-graph/pull/639):
  canonical fixed function typedefs, chains and wrappers; parameter
  adjustment preserves written type identity and unsupported components.
- [PR #640](https://github.com/kniazkov/code-property-graph/pull/640):
  an alias-backed Function declaration with the real source tokens and
  no invented result or parameter syntax, distinct from pointer objects.
- [PR #641](https://github.com/kniazkov/code-property-graph/pull/641):
  independent exact recovery and diagnosis of the forbidden definition
  and initializer only after type proof, with later declarations retained.
- #638: exact original #377 and #638 inputs, canonical signature, unique
  direct call/address evidence, duplicate and negative controls, JSON
  round-trip and the single corpus group.

[8.3.5/7 Function Typedefs](../specifications/cpp/03/statements/8.3.5-7.md)
is PARTIAL. T1 is the actual
[t_8_3_5_7_001.cpp](../specifications/cpp/03/tests/8.3.5-7/t_8_3_5_7_001.cpp),
unchanged including its include; CPG uses a controlled analysis stub for
cassert, while GCC and Clang compile and execute the original with the
real standard header. The two separate f occurrences have the same type;
the original f(2) call syntax originally survived without choosing
either occurrence in #638; the accepted entity index #379 and exact
visible selection #651 now establish the visible definition (see below).
T2 is the literal Markdown vector `F f { }` (there is no second .cpp);
it is independently rejected with `syntax.functionAliasDefinition`
after proof of the supplied typedef context. Both external compilers
reject it in strict C++03 mode, without requiring identical diagnostics.
Separate positive and negative controls also prove explicit address
behavior and the remaining unsupported indirect/decay boundaries.

The statement also restricts cv-qualified functional typedef contexts.
These remain missing for non-static member types and further cv aliases
([#414](https://github.com/kniazkov/code-property-graph/issues/414)),
pointer-to-member target types
([#412](https://github.com/kniazkov/code-property-graph/issues/412)),
reference binding [#448](https://github.com/kniazkov/code-property-graph/issues/448),
broader member scope [#388](https://github.com/kniazkov/code-property-graph/issues/388) and [#409](https://github.com/kniazkov/code-property-graph/issues/409)
and mixed declarations [#551](https://github.com/kniazkov/code-property-graph/issues/551).
The coverage group describes these limitations in English rather than
marking the entire statement FULL.

## Parenthesized type-name in parameters (#378)

```cpp
typedef int C; void take(int(C)); int make(C); void g() { take(make); }
```

Run the C++03 CLI with JSON and SVG as above. The lexical category of the
actual parenthesized token is decided before computing or adjusting the
parameter type. A syntax-only snapshot has a positional
`cpp.ambiguousParameter` with independent `typeAlternative` and
`nameAlternative` Parameter trees. Both have the same written range;
the first parses C as a nested unnamed parameter's type identifier,
the second as a declarator-id inside redundant grouping. Neither
alternative introduces a semantic declaration or a type by itself.

In the ordered modern unit, C is a typedef at this position, so
the type alternative is committed and the name alternative discarded.
The actual inner identifier has REFERS_TO to C and its source fragment
and ordinal; the outer parameter is unnamed. Its HAS_WRITTEN_TYPE
is FUNCTION int(int), and its adjusted HAS_TYPE is a pointer to
that same canonical type as make's HAS_FUNCTION_TYPE. The signature
of take has that pointer as its one parameter. The actual call
`take(make)` retains its NamedCall, argument and lexical REFERS_TO to make.
It does **not** receive CALLS or a result type just because the written
parameter is now known: implicit function-to-pointer conversion has
not been proved. A separate exact call through an explicitly formed
`&make` can be resolved by the established call policy.

A visible value name or absence of a type-name in a known ordered
unit selects the grouped named parameter. Additional redundant
parentheses, such as `int((C))`, do not suppress the type-name rule:
they preserve the actual nested grouping rather than creating a new
name. Leading result pointer operators also stay in their real
position, e.g. `int *(C)` with C a type. Earlier parameters can hide
a typedef for later parameters; a duplicated parameter name receives
the existing precise diagnostic. A later alias does not retroactively
change the earlier parameter. Conflicting type/value categories and
legacy unknown declaration order do not prove either alternative.
The possible name shadows later lookup without a fabricated
DECLARES edge, HAS_TYPE, signature or CALLS. The selected grouped
name is marked `parenthesizedNameProved` in JSON; an old snapshot
which only recorded the grouped shape without proof cannot establish
a type or exact call on reanalysis.

The same written syntax in abstract type-ids does not declare a
parameter name: `sizeof(int (*)(C))` retains a canonical pointer to
function with the actual named type parameter, and `typeid(int(C))`
retains the actual functional type-id and inner type binding, without
claiming the previously unsupported standalone function type-id
computation. A missing type-name cannot become a declarator-id in an
abstract type-id. More complex grouped or suffixed declarators are
not reinterpreted by the bare-name rule.

The sole [8.2/7 Parenthesized Type-Name in Parameters](../specifications/cpp/03/statements/8.2-7.md)
group is PARTIAL. T1 and T2 both use the unchanged original
[t_8_2_7_001.cpp](../specifications/cpp/03/tests/8.2-7/t_8_2_7_001.cpp):
T1 checks the class C and the actual pointer/function type of f's
parameter, T2 separately checks the written f(g) and g(C()) calls.
The original include is retained with a controlled analysis stub;
GCC and Clang independently compile and execute it with the actual
standard header. The CPG does not evaluate the assertion or invent
CALLS for the bare designator or temporary construction. Implicit
conversion/indirect-call typing ([#381](https://github.com/kniazkov/code-property-graph/issues/381),
[#468](https://github.com/kniazkov/code-property-graph/issues/468)),
function-style construction and temporary semantics
([#464](https://github.com/kniazkov/code-property-graph/issues/464),
[#451](https://github.com/kniazkov/code-property-graph/issues/451)),
remaining contextual forms and function type-id qualification
([#414](https://github.com/kniazkov/code-property-graph/issues/414),
[#551](https://github.com/kniazkov/code-property-graph/issues/551))
are recorded as missing. Independent explicit pointer/address,
grouping, name-shadow and prototype/definition controls do not
replace either original vector.

## Same-region function entities (#644, first part of #379)

```cpp
int f(int); int f(int x); int f(int y) { return y; }
```

The exact issue input has three separate written Function nodes. Run the
C++03 CLI with JSON and SVG as above. Their source spans, parameter names,
lexical DECLARES edges, declaration/definition classification and canonical
function types remain separate occurrence facts. The entity index adds
a detached `declarationEntity` (kind FUNCTION, name f). Each proved
occurrence has HAS_ENTITY to that same vertex. ENTITY_SCOPE refers to
the actual declaration scope of the translation unit, not the function's
own parameter scope; ENTITY_TYPE refers to the complete canonical
functional type; ENTITY_DEFINITION refers to the single actual
definition, the third occurrence. The entity has no source fragment
or syntax children.

The public parser configuration can request
`AnalysisResult.DECLARATION_ENTITIES` in isolation. It requires scope,
declaration and canonical declaration-type products; it does not request
name references, expression types, CALLS, CFG or DFG. FULL includes it;
existing selected CALLS/HAS_TYPE configurations keep their previous
contracts. The graph exposes `declarationEntity(occurrence)`,
`entityOccurrences(entity)` (written token order),
`entityScope(entity)`, `entityType(entity)` and
`entityDefinition(entity)`. The latter is absent if the definition
is unknown, nonunique or imported membership facts disagree. JSON keeps
all original syntax nodes and these detached facts independently.

The current entity proof indexes only direct unqualified declarations
in one known-order translation-unit scope, with no explicit storage or
with extern. It uses the actual ordered canonical parameter types after
function/array adjustment and removal of top-level parameter cv.
Parameter names do not enter the signature. A functional typedef
prototype and a written definition can belong to the same entity;
array versus pointer and function versus pointer parameter spellings
also preserve one normalized signature. Different arity or ordered
parameter types create distinct proved overload entities. Each
compatible group, including a singleton, has its own vertex.

Return type is not an overload discriminator. If the same ordered
parameter signature has two different known result types, the later
conflicting declaration receives `type.conflictingFunctionResult [name]`
on its actual declaration range. No entity is created for that
conflicting group, even with diagnostics disabled; distinct proved
overload groups are not discarded. A group with multiple compatible
definition occurrences can identify their common entity without
publishing a unique ENTITY_DEFINITION; checking the ODR is separate.
A name bucket with an unknown or damaged candidate is not a complete
identity proof, so it is left unindexed rather than manufacturing a
unique definition from the remaining occurrences. The same applies
to unproved signatures, variadic/cv forms, unsupported storage and
mixed name categories. An unnamed error recovery without a known
declaration name does not invent a blocker for an unrelated name.

Separate units, block and class scopes are not merged. Block/class
declaration and linkage rules, static/extern reconciliation, same-region
object entities and cross-unit identity are separate work
([#645](https://github.com/kniazkov/code-property-graph/issues/645),
[#455](https://github.com/kniazkov/code-property-graph/issues/455),
[#456](https://github.com/kniazkov/code-property-graph/issues/456),
[#486](https://github.com/kniazkov/code-property-graph/issues/486)).
Occurrence-level REFERS_TO and CALLS are unchanged: a call with multiple
compatible declarations is still written syntax without a guessed
target, even when a unique definition is available through the entity
index. Entity-aware callable lookup is
[#380](https://github.com/kniazkov/code-property-graph/issues/380).
The complete original 3.3/4 corpus and residual 3.1/1 T2 are accepted
in [#646](https://github.com/kniazkov/code-property-graph/issues/646);
this part does not add a corpus group.

## Same-region ordinary object entities (#645, second part of #379)

```cpp
extern int n; int n;
extern int m; double m;
```

Run the same C++03 CLI with JSON and SVG. The two written declarators
named n retain their individual source ranges, structural Declaration
parents, DECLARES, HAS_TYPE and DECLARATION_KIND facts. Both have HAS_ENTITY
edges to one detached OBJECT entity with ENTITY_SCOPE at their actual
translation-unit scope, ENTITY_TYPE at the common canonical int, and
ENTITY_DEFINITION at the second declarator. No structure is merged.
The Graph entity queries, including JSON readback, use these same
independent occurrence facts. An extern declarator with a written
initializer is a definition; without one it is only a declaration.
Multiple compatible extern declarations without a definition get an
entity but no definition edge.

Objects do not overload on type. The known int/double conflict on the
second m gets `type.conflictingObjectType [m]` anchored to its actual
declarator, not the whole declaration group. No entity is published
for the conflicting bucket, even with diagnostics disabled. For
multiple compatible definitions, the common entity may be established
but no unique definition edge is published. Each later definition
gets `scope.duplicateObjectDefinition [name]` at its declarator.
The exact original 3.3/4 T1 (definition followed by extern) and T2
(incompatible definitions) are tested separately; the corpus status
will be updated only by #646.

This restricted proof requires at least two direct ordinary object
declarators in one modern translation-unit scope, no explicit storage
or extern, proved declaration roles and canonical complete types:
scalars, pointers to supported scalar/void or complete array shapes,
and known-bound arrays. Pointee qualifiers remain part of type identity.
Top-level const (including array element const), incomplete arrays and
their later completion, reference/class/function shapes (including
function-pointer objects), static or other storage, typedef or mixed
name categories, unknown/damaged declarations and inconsistent imported
types are conservatively withheld. The absent class/member, linkage
and storage rules remain [#455](https://github.com/kniazkov/code-property-graph/issues/455),
[#456](https://github.com/kniazkov/code-property-graph/issues/456),
[#461](https://github.com/kniazkov/code-property-graph/issues/461),
[#486](https://github.com/kniazkov/code-property-graph/issues/486),
and class/name hiding remains [#390](https://github.com/kniazkov/code-property-graph/issues/390).
Separate blocks/classes and different translation units are not
unified, even if their types are identical. REFERS_TO and CALLS are
still the original occurrence-level results; entity-aware callable
selection is #380, not part of this change.

## Corpus acceptance of declaration entities (#646, final part of #379)

The original 3.3/4 statement, "Declarations of the Same Unqualified
Name", is separate from the original implementation issue and each
test vector. T1 is the actual `3.3-4/t_3_3_4_001.cpp`: the two object
occurrences `int value;` and `extern int value;` share one OBJECT
entity with the first declarator as the unique definition. T2 is
the actual `3.3-4/t_3_3_4_002.fail.cpp`: the later `double value;`
has a proved conflicting type, precisely anchored at its own declarator;
there is no entity for either occurrence, and main remains available.
Run the CLI on both files independently with JSON and SVG output.
The exact original T1 executable succeeds and T2 is rejected by both
independent C++03 compilers.

T3 is textual in the corpus, not a third .cpp file. The independent
legal witness is `class Hidden {}; int Hidden; int main(){return 0;}`.
The graph retains the class and object with distinct roles, ranges
and types, no invented conflict or common entity. This demonstrates
coexistence only; it does not prove the hidden-name lookup rule.
An independent compiler control uses `class Hidden item;` and
the object name in an expression to demonstrate the actual language
rule, while the elaborated-name/hiding graph implementation remains
[#389](https://github.com/kniazkov/code-property-graph/issues/389) and
[#390](https://github.com/kniazkov/code-property-graph/issues/390).
Enum and enumerator cases remain [#422](https://github.com/kniazkov/code-property-graph/issues/422)
and [#424](https://github.com/kniazkov/code-property-graph/issues/424);
narrow template syntax is [#550](https://github.com/kniazkov/code-property-graph/issues/550),
not full template semantic analysis. Linkage, storage, type compatibility
and array completion, cross-unit identity and entity-aware callable selection
remain #455/#456/#461/#486 and #380. Thus 3.3/4 is **PARTIAL**,
not FULL.

The existing 3.1/1 Declarations group uses its own actual
`3.1-1/t_3_1_1_001.cpp`, even though its contents equal the 3.3/4 T1
file. T2 demonstrates that the compatible repeated declaration
and definition now have one entity, separate AST and declaration
classification, exact source file/ranges and type identity after JSON.
An independent damaged declarator control has no entity, while a
subsequent compatible pair still establishes its own definition.
Unresolved or other unsupported same-region declarations and cross-unit
identity are not promoted. 3.1/1 remains **PARTIAL** with narrowed
missing requirements (#455/#456/#461/#486).

The original #379 fixture, normalized array/function/typedef parameter
controls, separate arities and scopes, return-only conflict, exact
object type conflict, prototype/definition and malformed membership
controls remain verified. A syntactic call and its CALLS target count
are separate: this stage does not choose an arbitrary occurrence even
if its entity has a unique known definition. No previous name-reference,
call or data-flow semantics are replaced by the new entity index.

## Ordinary called-name lookup (#650, first part of #380)

```cpp
int f(int); int f(double); int f(int); int g() { return f(1); }
```

Request `AnalysisResult.CALL_LOOKUP` on the C++03 parser, or
run the full C++03 CLI with JSON and SVG. The written NamedCall
`f(1)` has three CALL_CANDIDATE relations to the three actual
visible function occurrences, not just the two distinct signatures.
CALL_LOOKUP_SCOPE refers to the first matching lexical scope.
The graph properties `callLookupStatus` and `callCandidateCount`
record the outcome and completeness of the candidate edges.
`Graph.callLookup(NamedCall)` projects the immutable status, optional
scope and ordered actual occurrences. Modern declarations are ordered
by their preprocessed name token ordinals, not physical offsets.
The original AST, source fragments and DECLARES relations are
unchanged. JSON readback preserves this result. Inconsistent count,
scope, status, candidate edges, later declarations or an omitted visible
declaration cannot serve as a new candidate proof.

The statuses are FOUND (all visible function occurrences), HIDDEN
(a nonfunction declaration prevents further ordinary lookup),
UNPROVEN (incomparable order, a possible unresolved declaration or
other incomplete proof), and NOT_FOUND (ordinary lookup found no
visible name). Only FOUND has candidates. A known hiding scope or
an incomplete scope is retained when known; NOT_FOUND has no chosen
scope. A later declaration cannot be a candidate at an earlier use.
Complete-class ordinary lookup retains its previous visibility rule.
The result does not depend on the type of the argument: an untyped
argument may still accompany FOUND; it cannot establish CALLS.

The standalone product requires lexical scopes and declarations
only, does not emit HAS_TYPE, REFERS_TO, CALLS, CFG or DFG, and
does not unify entities. Direct named-call selection consumes the
product; the old CALLS and result-type behavior on the exact example
remains unchanged until #651 (two compatible written occurrences still
prevent a unique exact target). Member/receiver selection is unchanged.
An unevaluated call in sizeof may consume lookup for a result type
without publishing executed CALLS. Historical low-level expression
pass invocations on snapshots with no lookup facts use the same
lexical routine; a partially present or inconsistent result is never
a reason to bypass the product.

The candidate set concerns ordinary lookup, not ADL (#435–#437),
operator()/callable objects (#385/#440), templates (#550), imported
entities across translation units (#486), or overload conversions.
No target is inferred for these unproved semantic cases. The exact
3.4.1/3 corpus is assessed only in #652; #650 changes no statement
coverage group.

## Exact selection by visible function entity (#651, second part of #380)

```cpp
int f(int); int f(double); int f(int); int g() { return f(1); }
```

The ordinary CALL_LOOKUP result still has all three written occurrences,
their ranges and declaration order. The two int declarations have one
proved FUNCTION entity and the double declaration has another. Exact
selection uses the two distinct proved entities, not three competing
occurrences. The call resolves to a single CALLS edge to the earliest
visible `f(int)` declaration; its computed result is int. There is
no data-flow boundary to a missing definition, no new REFERS_TO
edge, no copied syntax and no change to CALL_CANDIDATE.

For a compatible prototype and definition, selection chooses the
unique **visible** definition if present, otherwise the earliest
visible declaration. A definition written later in the same
translation unit is not a candidate at an earlier call; the early
call has its proved result type but no body-dependent DFG. A later
call may use the now-visible actual definition and the existing DFG
mechanism. Multiple visible definitions are competing occurrences:
selection never invents one body. A single visible definition can
be selected before a later duplicate; the global unique-definition
fact remains absent for that ill-formed program. This is not a claim
of whole-program ODR validity.

Entity deduplication requires the validated FUNCTION membership and
consistent definition facts. Unsupported or unknown declarations without
a proved entity keep the existing exact occurrence-level comparison,
including possible competitors. Malformed membership or missing or
contradictory imported definition facts do not enable a speculative
target. Return-only conflicts, damaged/unknown competing occurrences,
unknown argument types, local nonfunction hiding, later overloads,
ambiguous conversion and variadic candidates retain their previous
boundaries. Block/class and cross-unit identities are not invented;
member/receiver selection is unchanged.

Selected CALLS (and DFG through CALLS) now requests the independent
declaration-entity and lookup products before expression typing.
A type-only unevaluated sizeof call may also use these products
without an executed CALLS edge. Standalone CALL_LOOKUP still emits
no computed types, entities, references, call targets or flow;
standalone DECLARATION_ENTITIES still emits no lookup or call
targets. Historical low-level graphs without lookup facts retain
their old exact occurrence-level behavior.

In the exact original 8.3.5/7 T1, the alias prototype and written
definition now share a proved entity, the original `f(2)` has one
CALLS target (the visible definition), and its result type is int.
The real original program executes in GCC and Clang independently;
CPG does not evaluate it. Explicit address-of of a repeated name
still has no new REFERS_TO or type evidence because this task
only selects direct calls. Function decay, indirect calls (#381),
reference binding, ADL (#435–#437), language linkage (#455/#456/#486),
member-pointer/qualified forms and the general conversion order of
§13 remain outside this exact subset. The 3.4.1/3 corpus is accepted
only by #652. Previous 8.3.5/7 and 3.3/4 remain PARTIAL with
narrowed missing text, not new coverage.

## Called-name lookup corpus acceptance (#652, final part of #380)

The exact issue fixture `src/test/resources/fixtures/cpp/03/functions/call-lookup.cpp`
retains three visible occurrences, two canonical function entities and precisely
one CALLS target. The independent lookup product retains all candidates even
when no selection is requested. The integration checks compare prototype and
visible definition types, source ranges, JSON readback, local hiding, late
candidates, unknown arguments, malformed/competing definitions, diagnostic
ranges and recovery of later valid calls. The original fixture requires no Goat
runtime; it is the literal text printed by the issue's Goat example.

The original §3.4.1/3 T1 file `t_3_4_1_3_001.cpp` is parsed unchanged with a
controlled `cassert` declaration. Since #700 CPG reports
`syntax.reservedIdentifier(operator)` at the unsupported operator keyword,
discards the damaged struct and retains `f(3)` as syntax with HIDDEN lookup, no selected target,
result type or call flow, and recovers the final `return 0`. Both real C++03
compilers separately compile and execute the original with their genuine
standard headers. This is a tested recovery boundary, not support for
callable objects or `operator()` (#440).

T2 has only a textual vector, not a separate corpus file. Independent
`int f; int main(){return f(1);}` is rejected by GCC/Clang, and CPG retains the
written call shape but has HIDDEN lookup and no CALLS or result/flow evidence.
`int f; int main(){return f;}` independently proves ordinary variable reference
with no call syntax. Full semantic parse reclassification is not established.
A separate legal namespace/associated-argument witness is accepted by both
compilers; CPG preserves its written `f(x)` but recovers unsupported namespace
syntax with NOT_FOUND lookup, no guessed target. ADL and qualified lookup
(#435–#437), templates (#550), and general overload order (§13) remain separate.

Only §3.4.1/3 becomes PARTIAL; four corpus acceptance tests document the exact
supported subset and explicit missing requirements, not FULL coverage.

## Fixed indirect expression-call typing (#656, first part of #381)

```cpp
int apply(int (*p)(int), int x) { return (*p)(x); }
```

The exact issue fixture preserves ExpressionCall, grouping, dereference, the
written variable `p` and its REFERS_TO parameter, and the argument `x`. The
computed pointer element has a complete canonical function signature, so an
exact ordered argument match proves the `int` result without proving the
pointer value. `(p)(x)` and `slots[i](x)` use the same rule with their existing
operand types. No CALLS target or interprocedural argument/return flow is
manufactured, even for a pointer with a known written initializer. Ordinary
named `p(x)` is intentionally unchanged until #657. Type-only analysis and
unevaluated sizeof can consume this result without requesting direct targets.

The fixed signature supplies arity proof independently of argument types.
A known noncallable scalar or nonfunction pointer has `type.nonCallableExpression`
at the callee; wrong arity has `type.invalidCallArity` at the complete call;
provably impossible argument conversion (e.g. double to pointer, pointer to
int) has `type.incompatibleCallArgument` at the actual argument. Remaining
syntax is retained, later valid calls still type. Unknown or malformed types,
missing or cyclic signature facts, class and reference semantics, variadic
signatures and nonidentity conversions are not guessed. In particular integer
zero to pointer, pointer to bool, numeric conversions and general qualification
conversions are not falsely rejected; their call-result typing remains deferred.
Diagnostics OFF suppresses reports, not the proof requirement. Existing
coverage metadata remains unchanged until the final corpus acceptance #658.

## Ungrouped named pointer calls (#657, second part of #381)

```cpp
int apply(int (*p)(int), int x) { return p(x); }
```

The exact fixture remains a NamedCall, not a new ExpressionCall or a
synthetic variable child. REFERS_TO independently links the written name to
its unique ordinary object or parameter declaration; even a scalar or
unknown type does not invalidate that lexical identity. Ordinary call lookup
still reports HIDDEN with zero function candidates in that declaration's
scope. Direct function lookup, overload selection and occurrence identity
are unchanged. A fixed pointer signature and exact ordered argument types
prove the same result as `(*p)(x)` in #656, using the same conservative
argument/arity checks. Neither a CALLS edge nor body-dependent DFG is inferred.

REFERS_TO-only publishes no type or lookup facts; CALL_LOOKUP-only publishes
no object binding or computed type. HAS_TYPE consumes the independent
lexical proof without demanding CALL_LOOKUP, and full CALLS additionally
requires a consistent HIDDEN lookup scope. Imported contradictory bindings,
multiple or missing lookup facts, non-visible and repeated declarations,
unresolved declaration alternatives and invalid paired-scope redeclarations
cannot supply a guessed binding or target. Typedefs and functions are not
ordinary object bindings. Class-member/inheritance lookup and callable class
semantics remain unproved; a unique ordinary class-valued or unknown-typed
object can still have a name reference without a call result.

For a proved scalar noncallable operand, `type.nonCallableExpression` is
anchored to the entire written NamedCall, because that syntax does not store
a separate callee child. Wrong arity is anchored to the whole call and a
proved incompatible argument to its actual range, just as in #656. Numeric
and null-pointer conversions, pointer-to-bool, reference and variadic
semantics are not falsely rejected. In the exact earlier 7/5 T2 corpus,
`fp()` now has its declared result type and no CALLS target, while the bare
function-name initializer still has no proved decay. Therefore the enclosing
`assert(fp() == 1)` may have its ordinary direct target when the stub is used;
this does not evaluate the original assertion. Existing corpus coverage
metadata will be narrowed only in final acceptance #658.

## Fixed indirect calls: final corpus acceptance (#658, final part of #381)

The two exact issue fixtures `indirect-call.cpp` and `named-indirect-call.cpp`
under `src/test/resources/fixtures/cpp/03/functions` contain the original
`(*p)(x)` and the comparison `p(x)` respectively. Their actual expression
and named-call syntax, canonical function signatures, ordered arguments,
source ranges, REFERS_TO and absent CALLS are checked separately. The
integration witnesses also cover `(p)(x)`, an array of function pointers,
compatible prototypes/definitions, local hiding, invalid arity, proven
noncallable operands and incompatible arguments, subsequent valid calls,
selected products, JSON readback and unevaluated sizeof. Structural proof is
not proof of the run-time pointer value; no indirect target or interprocedural
flow is inferred. Unknown or nonidentity conversions, reference binding,
class callability and variadic signatures remain out of scope.

The five existing corpus groups remain PARTIAL:

- **5.2.2/1**: the original T1 source is parsed unchanged with a controlled
  `cassert` declaration; `add(2, 3)` has exact target, `int` result, ordered
  arguments and body-dependent flow, not the evaluated value 5. T2 has no
  distinct corpus file: the original issue fixtures and independent witnesses
  prove the fixed indirect forms. Textual T3 describes undefined behavior
  when language linkages mismatch. A separate witness with `extern "C"`
  recovers an `expectedToken(type name, STRING_LITERAL)` diagnostic on `"C"`;
  the retained `p(1)` has structural `int` type but no indirect CALLS. Its
  undefined execution is deliberately not attempted; language linkage
  (#455/#456), virtual dispatch, member pointers and general overloads remain
  deferred. Two additional existing-group tests record these boundaries.
- **7/5 T2**: the exact source's `fp()` proves the declared pointer result
  without a target; the enclosing `assert(fp() == 1)` has its direct stub
  target. The bare-name initializer still lacks proved decay (#444).
- **8.2/7 T2**: the exact source's `f(g)` retains lexical `g` but has no
  proved converted argument or selected result; `g(C())` still needs class
  construction/conversion support (#444/#464/#468). The fixed pointer subset
  does not generalize these forms.
- **8.3.5/7**: the exact T1 alias prototype and actual definition still
  select the visible direct function; independent pointer alias witnesses
  now type both fixed indirect forms without CALLS. T2, linkage, reference
  and cv/member/decay restrictions remain unchanged.
- **3.4.1/3**: the textual nonfunction T2 witness retains its NamedCall,
  lexical object reference and precise `type.nonCallableExpression` with
  no target. Full semantic parse reclassification is not proved; exact
  T1 still requires `operator()` support (#440), and ADL is separate.

The adjusted callback `cb(2)` belongs to existing **8.3.5/3** and proves
its actual parameter pointer's result while preserving the written function
parameter and sizeof controls. Its metadata is unchanged: the exact braced
initializer/array conversion and general forms are still unproved. Genuine
C++03 headers and real independent GCC/Clang compilation/execution are used
for the valid corpus controls; CPG itself does not execute them. The T3
linkage-mismatch witness is syntax-only. Only the five listed report rows
change; earlier 48 FULL groups, all 3561 keys, and other 3556 rows remain exact.

## Written parameter defaults (#662, first part of #382)

```cpp
int f(int, int = 3); int f(int = 1, int);
```

Each Parameter now optionally owns one `defaultArgument` expression child.
The exact issue fixture preserves the two different written occurrences:
only parameter 2 has the default `3` in the first declaration and only
parameter 1 has `1` in the second. This is syntax, not accumulated availability.
Both declarations retain their two-parameter canonical function type and
proved declaration identity. No default expression is duplicated at a call
site or inserted into the signature. A named or unnamed parameter, a recursive
function-pointer/typedef suffix and a selected parenthesized-name alternative
retain the actual written child; both unresolved syntax alternatives have their
own independent children rather than a shared structural parent.

The full parameter range contains the default, while its direct declarator,
type-only spelling, and logical declaration boundary stop before its own `=`.
Nested defaults remain actual syntax in their own suffix and are not part of
the enclosing type spelling. A physically provable named declaration offset
uses the pre-default name/declarator end. Cross-source or unknown ranges are
not synthesized from an expression's different origin. Existing parameters
without defaults and older JSON remain unchanged; new JSON roundtrips the
written child, range and occurrence independently. A missing expression retains
its existing `missingExpression` recovery child and later declarations survive.

The default expression is not evaluated at declaration time. No CALL_LOOKUP,
REFERS_TO or CALLS is inferred inside its subtree yet, and it creates no
execution CFG/DFG at the declaration. Parser category classification remains
syntax-only, and literal expression facts may still be present. Real explicit
body calls retain their existing semantics. Placement of defaults (including
invalid nested pointer/typedef clauses) is checked in #663; same-scope
availability and repeated defaults in #664; declaration-context binding and
conversions in #383; effective omitted arguments and execution in #384.
The earlier corpus report remains exact until the concluding #665 acceptance.

## Default argument placement (#663)

In a committed function or constructor declaration, its own name-adjacent
parameter clause may contain defaults. A recursive function-type clause is
different: `int (*p)(int = 4)`, `typedef int F(int = 5)`,
`void nested(int (*cb)(int n = 6))`, and
`int (*returned(int a = 7))(int z = 8)` retain their written expressions but
diagnose the concrete defaults 4, 5, 6 and 8, respectively. The outer default
7 is legal. The same structural rule handles an abstract function-type
declarator in a supported type-id.

The diagnostic product publishes `syntax.invalidDefaultArgumentPlacement`
on the committed parameter, using the expression's exact physical fragment
when available. A missing-expression recovery node retains its original
syntax report; no additional placement report is fabricated for it. Unresolved
alternative branches are not committed syntax. No type computation, declaration
offset/order, default availability, or CALLS is changed by this diagnostic.
The independently selectable DIAGNOSTICS product and diagnostic threshold
govern publication; syntax-only graphs and other selected products retain
their previous contracts. JSON retains the written expression and diagnostic
without duplication. Unsupported template (#550) and other unsupported
qualified/member forms are not inferred. Same-scope availability (#664),
default expression binding (#383), invocation (#384), and corpus acceptance
(#665) remain separate.

## Persisted default availability model (#668)

`AVAILABLE_DEFAULT` links a particular Function declaration occurrence to
the original Parameter that owns the expression. This is not a structural
child, a copy of the expression, or a call argument. The persisted properties
`defaultArgumentStatus` and `defaultArgumentCount` distinguish an absent
result from `UNPROVEN` (no asserted availability) and `COMPLETE` (including an
empty set). `Graph.defaultArguments(Function)` reads an immutable list of
signature-indexed slots in ascending order, preserving both parameter and
expression identity. `Graph.hasDefaultArgumentFacts(Function)` also detects
partial or malformed imported facts instead of treating them like old JSON
with no product.

A COMPLETE marker alone is not evidence. The projection cross-checks the
actual declaration prefix in a known direct translation-unit lexical scope,
canonical fixed signature, written owner and parameters, and the contiguous
default suffix. It rejects a forged count, missing or conflicting slots,
foreign/late occurrences, invalid nested defaults, damaged syntax and
unproved name categories. A later declaration is not a source for an earlier
point. This step provides only the model and read-only validation; the
parser does not publish availability facts yet. The selected producer and
its diagnostics follow in #669; block scopes follow in #670. No CALLS, DFG,
default-expression binding or substitution are introduced.

## Availability in translation-unit declaration prefixes (#669)

The independently selectable `DEFAULT_ARGUMENTS` analysis uses lexical
scopes, direct declarations, and canonical declaration types, but not global
declaration entities or call lookup. Its shared pure history index records
the actual unit order once; subsequent points examine only the matching
name prefix. A compatible earlier declaration may supply a slot, but a
proved overload is a separate signature. Later declarations (including
unproved types) do not retroactively affect a previous result. An alias-backed
declaration can inherit an earlier written parameter without inventing a
parameter clause of its own.

For `int f(int, int = 3); int f(int = 1, int);` the first result contains
slot 1 (zero-based), the second slots 0 and 1. The second's slot 1 remains
the first written parameter. A repeated default, even the same expression,
reports `scope.duplicateDefaultArgument` on the second expression.
A trailing parameter with no accumulated default after an earlier default
reports `scope.missingDefaultArgument` on that written parameter. Both
report the one-based parameter number. A damaged or incompatible prefix,
a duplicate or a gap yields UNPROVEN with no availability edges; later
points cannot repair an earlier violation. Unknown forms are not guessed.
The ordinary diagnostic threshold governs publication, not completeness.

Full analysis publishes the new product; explicit type or call analysis
alone still does not. Imported claimed facts are not overwritten, and the
reader checks their exact written prefix independently. Block scope is not
indexed yet (#670); unsupported class/template contexts remain outside
this step. Neither expression binding/conversion (#383) nor omitted
argument selection/evaluation (#384) changes: a complete default set is not
a CALLS edge or an effective argument list.

## Separate local default scopes (#670)

The same prefix evaluator now indexes supported ordinary prototypes that
are direct statements of an explicit Block under a direct translation-unit
function body, including nested, sibling and controlled compound statements.
The actual lexical scope owner and each parent-scope link must be proved.
The block's ordered statements form a separate declaration history:
`int f(int = 9); void body(){int f(int); int f(int = 1);}` has an empty
local result at the first prototype, then a local default of 1. The outer
default of 9 is never inherited; sibling and nested scopes start their own
history regardless of the function's canonical type identity.

The outermost body cannot redeclare a parameter; a block immediately
controlled by a declaration header cannot silently redeclare that header
name. A nested block may shadow those names. A conflicting object, an
unproved same-name declaration or an earlier unsupported labeled declaration
prevents a complete local result. A proved later statement does not poison
an earlier point. Duplicate and gap diagnostics retain the actual current
expression/parameter ranges. Even if a later damaged statement affects the
enclosing definition's classification, its earlier lexical scope remains
provable from the actual owner chain.

Unbraced synthetic substatement scopes, direct member declarations,
local prototypes inside unsupported member/constructor bodies, and
uncommitted alternatives are not indexed. The reader rejects forged
outer/sibling/later sources and inconsistent scope chains. Both full and
selected availability analysis use this same proof. The default product
still does not add arguments, select an omitted call, bind its expression,
or change CALLS/DFG. This completes the availability work in #664; original
corpus acceptance remains #665, with expression binding/conversion and
effective invocation deferred to #383/#384.

## Original default-placement and addition corpus acceptance (#665, #382)

The original §8.3.6/3 T1 file
`specifications/cpp/03/tests/8.3.6-3/t_8_3_6_3_001.cpp` retains
`int f(int a = 2)`: its own parameter and expression have their written
ranges, the canonical signature contains one int slot, and COMPLETE
availability points to that parameter at slot 0. The original §8.3.6/4
T1 file `specifications/cpp/03/tests/8.3.6-4/t_8_3_6_4_001.cpp`
retains all three same-signature declarations. The first has an empty
complete set; the second and the definition both refer to slot 1 of
the second declaration, the written `int = 7`. The actual calls
`f()` and `f(3)` respectively retain zero and one written argument.
Their ordinary lookup is proved, but there is no CALLS target, result
type, interprocedural argument/return flow or effective argument
substitution yet. CPG parses the unchanged files with a controlled
`void assert(bool);` header; independent GCC/Clang C++03 executions
use the real standard cassert and pass both original assertions.

Neither group's T2 has a separate corpus .cpp. Independent textual
witnesses preserve an invalid default inside a function pointer and a
repeated identical default, respectively, report the precise actual
expression, and preserve subsequent declarations. GCC and Clang reject
both. Other witnesses cover recursive pointer/typedef/abstract/returned
clauses, actual constructors, the exact Goat source (slot 1 only in the
first declaration, slots 0 and 1 in the second), middle/trailing gaps,
canonical prototypes and definitions, overload separation, selected
products, JSON import and independent outer, sibling and nested blocks.
No invalid or ambiguous prefix supplies invented availability.

Only §8.3.6/3 (Placement of Default Arguments) and §8.3.6/4 (Adding and
Redefining Default Arguments) become PARTIAL (three and four passing
statement tests). The remaining 3559 report rows and earlier 48 FULL
statements are unchanged. Declaration-context binding/conversion (#383),
omitted-call substitution/evaluation (#384), complete class/member
and qualified contexts (#386, #415), namespace scopes (#395), template
declarations (#550), and unsupported synthetic/labeled/ambiguous
scope histories remain outside the proved coverage. No FULL claim is made.

## Simple names in written defaults (#675)

For a committed ordinary function declaration at translation-unit scope or a
proved explicit block scope, simple name lookup visits the written default
in the declaration's lexical environment. It retains the ordinary exclusive
declaration boundary, including the parameter's own name. A later declaration
or a caller's local variable cannot substitute the lexical target. An
evaluated reference to a local variable or parameter keeps its actual
`REFERS_TO` edge and has the independent `invalidDefaultName` marker.
The semantic error `scope.invalidDefaultName` is anchored at that occurrence;
disabling diagnostics does not remove the marker or make its value type valid.
A proven `sizeof` operand is unevaluated; no such error is inferred there.
Evaluation in `typeid` is not decided by this pass.

This is a name-reference product, not argument execution or availability.
Name references alone do not produce expression types; a type analysis can
type a valid bound variable. Named calls in defaults, conversion to the
parameter type and omitted argument application remain #676, #677 and #384.
Unsupported callable placement, unresolved alternatives and recovery do not
provide new name-binding proof. No executed CALLS/DFG or replacement AST is
introduced. This change does not yet claim any new corpus statement coverage.

## Named calls in written defaults (#676)

A committed named call in a supported written default has ordinary
`CALL_LOOKUP` facts from the point where the default is declared. Candidate
occurrences are retained independently of selection, including an earlier
prototype rather than a definition that appears only later. A proved
single visible representative with a canonical fixed signature and exact
argument types can supply the distinct `DEFAULT_CALL_TARGET` relation and
its result `HAS_TYPE`. This is a static declaration-context fact, never a
`CALLS` or a data-flow edge. Written argument and source identities are
unchanged. Omitted call arguments still have no substituted syntax or
execution target (#384).

A supported written named call conditionally adds the ordinary lookup and
declaration-entity prerequisites to a type-only request, like `sizeof`;
without such a call the prior dependency contract is unchanged.
`CALL_LOOKUP` alone does not type the call or select its target, and
`REFERS_TO` alone still binds only simple argument names. Incompatible or
unknown types, another visible overload, unresolved lookup, malformed
imported facts, and illegal evaluated local names do not prove a target.
No argument conversion, member/indirect call proof, or overload ranking is
inferred. The ordinary executed call path is unchanged. Corpus statement
coverage is deferred to #678.

## Copy-initialization conversions at written defaults (#677)

The written expression remains the parameter's own syntax child and keeps its
native `HAS_TYPE`. The established unqualified int-to-double conversion and
direct address immediate-pointee qualification addition can now also be
recorded at a written parameter default. A detached `ImplicitConversion`
is linked by `HAS_CONVERSION` from that parameter (not from the expression or
an invocation); `CONVERSION_SOURCE` identifies the unchanged expression and
the conversion's `HAS_TYPE` is the proved converted type. The source's exact
physical range is retained, including through JSON.

The pass independently inspects the actual same-region declaration prefix
using the pure availability proof; it does not publish availability when
only types are requested. Duplicate/gapped/unknown headers, missing or
contradictory canonical types, recovery, invalid evaluated names even with
diagnostics off, and unproved default-context calls cannot prove a conversion.
Existing application facts are not duplicated or silently repaired.
Identity types, other numeric conversions, top-level cv/adjusted or reference
initialization, and pointer conversions outside the existing direct-address
qualification rule remain unresolved by this addition; no new diagnostic
claims are invented. Ordinary declaration initializers retain their former
behavior. No call-site substitution, execution, or data-flow relation is
introduced (#384), and corpus coverage is deferred to #678.

## Default-expression binding and conversion corpus acceptance (#678)

The four leaves #675–#678 implement the supported declaration-context subset
of #383. The exact original Goat-emitted source is preserved in
`src/test/resources/fixtures/cpp/03/functions/default-name-binding.cpp`:

```cpp
int x; int f(int a = x); int g() { int x = 2; return f(); }
```

The original default has exactly one reference to global `x`; the caller's
local declaration cannot change that target. The original parameter and
expression retain their physical ranges and native types in JSON. An
evaluated previous/self parameter or local name still refers to its actual
lexical declaration but is marked `invalidDefaultName`; the precise
`scope.invalidDefaultName` report can be suppressed without creating a
valid value type. Recovery retains later independently valid declarations.

The corpus tests use the unchanged original files
`8.3.6-5/t_8_3_6_5_001.cpp`, `8.3.6-7/t_8_3_6_7_001.cpp`, and
`3.4.1-11/t_3_4_1_11_001.cpp`. The CPG parser uses a controlled declaration
for the `cassert` include; the independent GCC and Clang C++03 programs
use the real standard header and are executed. The first original's
`f(a)` binds to the earlier prototype, not the later definition sharing its
canonical signature; the global `a` is the original expression target.
Its omitted `g()` and the second original's `f()` have no substituted
argument, selected execution target, or derived return flow in CPG.
Textual T2 witnesses independently check the narrow conversion
`int` to `double`, the separately valid direct-address qualification
addition, and the prohibition on evaluated local names. GCC and Clang
under C++03 accept the unevaluated `sizeof(local)` / `sizeof(parameter)`
controls (including later defect-resolution behavior); that observed
boundary is not a general claim about unevaluated expressions.

Since #700 the [third exact original](../specifications/cpp/03/tests/3.4.1-11/t_3_4_1_11_001.cpp)
has a parsed struct Widget, field and constructor. Its mem-initializer
identifier refers to the field and its argument refers to the actual
parameter. Direct object initialization `Widget w(5);` still recovers, with
no fabricated object, field-access type or call target. The independent
class witness and T2 shadowing test remain unchanged.

Only §8.3.6/5, §8.3.6/7 and §3.4.1/11 become PARTIAL (four, three and three
passing tests). No FULL status or other corpus row is changed. Remaining
boundaries include omitted-argument application (#384), class/struct
and complete-type/member cases (#385, #386), namespaces and qualified
constructors (#395, #415), reference and broader copy-initialization
semantics (#448), templates (#550), unresolved scopes, and general
overload/unevaluated-expression rules.

## Effective argument projection model (#683)

Written call arguments stay as the exact original syntax children of the
call. The new detached `DefaultApplication` describes a *single* application
at its zero-based signature position for one actual call. Its optional
fragment describes the original expression's physical range, not an
invented call-site token. `HAS_DEFAULT_APPLICATION` links the call to that
application, `APPLICATION_PARAMETER` and `APPLICATION_EXPRESSION` identify
the original declaration and its unchanged default child, and
`APPLICATION_CONVERSION` optionally identifies the original proved conversion.
The application's `HAS_TYPE` is its canonical effective slot type.
There is no second structural parent, copied expression, or execution edge.

`Graph.effectiveArguments(Call)` reads the persisted
`effectiveArgumentStatus`, `effectiveArgumentCount` and `EFFECTIVE_TARGET`
(nonexecuting selected-declaration provenance). Its immutable ordered slots
distinguish `Written` (actual written source) and `Defaulted` (separate
application plus source/parameter/conversion). Absent or malformed facts
produce an empty Optional; explicit UNPROVEN has no target or slots;
COMPLETE has a validated target and all positions, including the legitimate
zero-argument case. The proof checks the actual visible canonical group,
latest visible declaration prefix, contiguous trailing slots, exact source
identity, ownership, canonical type and existing conversion record, source
range, and invalid/recovered written defaults. Foreign, later, duplicated,
shared, contradictory or partial imported facts do not become an effective
argument list. This leaf only introduces the model and strict read projection:
the parser does not yet produce these facts or change CALLS, CFG, DFG or corpus
coverage. Selection, contextual evaluation and flow follow #685–#687.

## Declaration-context typing phases (#684)

When written defaults occur, the analysis plan first types the committed
default-expression subtrees (including recovery/invalid placement wherever
the former expression pass typed them). The same per-run canonical
`TypePool` is used for declarations, default expressions and ordinary
expressions. Proven `DEFAULT_CALL_TARGET` and native expression types are
published before parameter initializer conversions, and these conversions
before ordinary expression and call typing. Ordinary declarator and
assignment conversions still run afterwards, also for their occurrences
inside written defaults. The standalone pass constructors retain their
all-sites behavior.

The parameter-only conversion stage is selected only when the public
`HAS_TYPE` result requests initializer conversions: `CALLS`, `DFG` and
operand-dependent constants alone do not acquire these facts. Independently
requested lookup, availability or syntax products do not trigger the new
phases; the no-default plan remains unchanged. This is a phase separation,
not an application of defaults at calls: no new target, omitted argument,
evaluation, data-flow edge or diagnostic is inferred.

## Pure effective argument planning (#691)

The graph-side plan and persisted effective argument projection now share
the visible singleton canonical group, latest declaration-prefix, and
ordered slot proof. The plan retains the representative (a unique visible
definition or earliest visible occurrence) separately from the latest
visible declaration. Written arguments may use in-flight type identities;
published conflicting type facts are not overridden. An omitted slot
references its original Parameter, expression, canonical type and existing
unique conversion, without creating an application node. The immutable
plan distinguishes an affected default-bearing call from unrelated calls,
and COMPLETE from UNPROVEN (no target or slots).

The language proof also reconfirms the persisted lookup with the actual
lexical search, declaration-context bindings and existing narrow scalar
or direct-address conversion rules. Structural identity of a class value
does not establish its by-value copy construction. A separate risk predicate detects a
distinct longer visible overload that may accept the written arity using
trailing defaults. Inherited defaults and tainted/unproved prefixes are
conservative; later or hidden declarations do not enter the visible set.
A proved insufficient default set is not a competitor through omission.
This is not overload ranking or general conversion analysis. These are
pure prepared-graph proofs: no actual call selection, effective argument
application, execution, or coverage change is introduced by this task.

## Identity default applications at ordinary calls (#692)

When CALLS (or DFG through its CALLS dependency) is requested, the ordinary
expression-typing phase can use the pure visible-prefix proof before
publishing the direct target. Only committed ordinary named calls with
visible defaults participate. Suppressed contexts such as sizeof/typeid,
stored default expressions, member and pointer calls, and unproved
lexical/unsupported declaration contexts do not acquire new applications.
HAS_TYPE-only, lookup-only and availability-only contracts remain
independent; CALLS-only does not publish parameter initializer conversions.
Class-by-value arguments and results without copy semantics remain unproved.

For a complete singleton visible signature, identity-typed omissions
create one detached DefaultApplication per call and position. Each retains
the original parameter, expression, range and effective type; nothing is
inserted into the written argument list. The explicit call f(2) to a
default-bearing singleton also has a complete Written slot, without a
detached application. The ordinary CALLS target and native result type
are available before enclosing expression typing. A potentially competing
longer overload with visible defaults prevents the legacy exact-arity
choice. Affected but unproved attempts have UNPROVEN effective arguments;
an independently valid explicit target remains if no such competitor
exists. Default conversions were not yet applied at invocations in #692.
Existing imported claims are not repaired or duplicated.

The stored next() expression retains its declaration-context target, not
execution CALLS. No CFG or DFG execution is added for omitted arguments:
the current invocation data-flow boundary still requires equal written
arity. Independently supported ordinary downstream rules may now consume
the opaque proved result (for example the explicit outer(f()) call or an
ordinary scalar initializer conversion), without inventing a default
expression's value or contextual execution (#686, #687).


## Applying existing default conversions (#693)

A complete ordinary-call proof may now use a unique previously recorded
parameter initializer conversion of the narrow supported kinds (INT to
DOUBLE, or direct-address ADD_CV). The application references that exact
conversion with APPLICATION_CONVERSION; its HAS_TYPE is the effective type,
whereas the declaration's expression keeps its native type and written
range. Every invocation and omitted slot has its own application identity;
the original conversion and expression remain shared declaration facts.
No new conversion or contextual evaluation is inferred.

This extends FULL and CALLS + HAS_TYPE, where parameter conversions have
already been recorded. CALLS-only and DFG-only still lack a nonidentity
conversion proof and retain UNPROVEN for such omitted calls. HAS_TYPE-only
does not publish application or CALLS facts. Identity and written slots
retain #692 behavior; malformed, contradictory, unsupported or imported
unproved claims still cannot establish a new application. The ordinary
opaque result type can feed already supported enclosing rules, but no
omitted-arity data-flow or contextual default execution is added (#686,
#687).


## Contextual CFG for applied defaults (#686)

When CFG and ordinary call selection are requested together, each reachable,
fully proved omitted slot receives its own detached DefaultEvaluation.
CFG_DEFAULT_ORIGIN, CFG_DEFAULT_CALL and CFG_DEFAULT_APPLICATION reference
the original expression, actual ordinary call and existing application.
A root named call additionally copies only the confirmed declaration-context
target as CFG_DEFAULT_CALL_TARGET. These are provenance edges, not control
transitions or CALLS. Composite defaults remain opaque: their nested effects,
values and order are not inferred. A lone default precedes the actual call;
multiple or mixed arguments form an unordered evaluation group. No ordering
is introduced between independent operands. CFG alone remains independent;
CALLS without CFG does not add occurrences. Conversion availability remains
unchanged. Stored defaults are not executed, unsupported or unproved slots
do not acquire evaluations, and omitted-arity DFG remains deferred (#687).
The solver-only projection ignores opaque default effects and preserves
existing guaranteed written-operand transfers.

## Opaque effective argument sources in invocation data flow (#687)

A reachable ordinary named call with omitted arguments may now participate
in the existing direct-call flow summary when its actual selected target
itself has a body and a unique CFG entry. Each omitted slot must retain its
complete independently rechecked application proof and exact call-specific
contextual CFG occurrence. A default application is an opaque value at that
invocation: DFG_ARGUMENT connects it to the actual target's formal
occurrence; existing return summaries may use it as DFG_RETURN source.
The formal and return occurrences still carry their separate FLOW_ORIGIN
and FLOW_CALL provenance. Written argument occurrences and their normal
substitution rules are unchanged. A nested proved call can pass its opaque
application value through an outer return summary without modifying the
outer call's written argument.

There is no execution or value propagation from the stored expression,
no lookup in the caller's local state and no assumed effects of a default
call with unknown body. A declaration prototype does not inherit another
declaration's body for this rule; indirect, recursive, unproved and
contradictory imported contexts cannot establish this substitution.
The publisher accepts only the independently proved application as a
detached DFG_ARGUMENT or DFG_RETURN source, never as a consumer or an
arbitrary syntax endpoint. All provenance edges remain non-dataflow and
the existing unordered CFG is unchanged.

## Exact omitted-argument acceptance (#688)

The two unchanged corpus programs,
[8.3.6/1 T1/T2](../specifications/cpp/03/tests/8.3.6-1/t_8_3_6_1_001.cpp)
and [8.3.6/9 T1](../specifications/cpp/03/tests/8.3.6-9/t_8_3_6_9_001.cpp),
are exercised by
[CppDefaultArgumentsStatementTest](../src/test/java/com/kniazkov/cpg/parser/cpp/CppDefaultArgumentsStatementTest.java)
and
[CppDefaultArgumentEvaluationStatementTest](../src/test/java/com/kniazkov/cpg/parser/cpp/CppDefaultArgumentEvaluationStatementTest.java).
The same acceptance checks use the untouched
[exact Goat source](../src/test/resources/fixtures/cpp/03/functions/effective-default-arguments.cpp):
only the omitted call obtains an application and a contextual evaluation,
while the explicit call retains its written argument. The prototype never
acquires a body or invocation DFG from that application. The independently
executable [repeated and explicit control](../src/test/resources/fixtures/cpp/03/functions/effective-default-runtime.cpp)
uses a prototype and matching definition; its two omitted calls own
different evaluations and value contexts, without imposing operand order.
CPG checks the graph and separately retains the exact source ranges.
The actual counter and results are checked by real C++ executables, not
calculated by CPG.

For 8.3.6/9 T2 the corpus supplies a textual restriction, not a second
original program. The tested
[evaluated parameter-use witness](../src/test/resources/fixtures/cpp/03/functions/default-parameter-restrictions.cpp)
keeps the real lexical target, error marker, exact diagnostic and later
callable. The historical C++03 paragraph includes the restriction
“even if they are not evaluated”; the later
[WG21 CWG 2082 resolution](https://www.open-std.org/jtc1/sc22/wg21/docs/papers/2016/p0167r1.html)
distinguishes unevaluated operands. CPG follows the latter policy for
supported sizeof, not a proof of the literal historical restriction.
Both GCC 14.2.0 and Clang 19.1.7, run with
`-std=c++03 -pedantic-errors`, accepted the separate
[unevaluated operand control](../src/test/resources/fixtures/cpp/03/functions/default-unevaluated-parameter.cpp)
(exit 0), and rejected the evaluated witness (exit 1). Both also rejected
the [omission through a function pointer](../src/test/resources/fixtures/cpp/03/functions/default-pointer-omission.cpp)
(exit 1); the correct explicit pointer invocation remains typed without a
fabricated CALLS target or default substitution. Both original corpus
executables and the repeated/explicit control compiled and exited 0 with
the real standard header where used.

Only 8.3.6/1 (Default Arguments) and 8.3.6/9 (Default Argument Evaluation
and Type) become PARTIAL. This is not a claim of complete default-expression
execution, general overload ranking, member/qualified contexts,
user-defined conversions, references, namespace or template rules.
The exact missing conditions remain in the two statement groups;
follow-up work includes #385, #386, #395, #409, #412, #415, #416, #435,
#448 and #550. The new tests retain the prior stored-expression,
unordered CFG, actual invocation DFG and source/JSON boundaries.

### Outer array-bound refinement (#720)

```cpp
struct S; extern S data[2]; struct S { int v; };
extern int a[]; int a[3];
typedef int A[]; A* p; extern A b; int b[3]; A* q;
```

The public JSON graph retains both written array types for a (and for b).
Their single detached object entity has ENTITY_TYPE at the actual sized
member type and ENTITY_DEFINITION at the unique definition. An earlier
unknown-bound type is never rewritten. A and both pointers still refer
to the same unknown-bound array. The class leaf of data retains its
canonical identity; its completeness is still proved at each use.

The proof is restricted to an actual modern same-unit ordinary object
bucket with default/extern storage, an unknown outer bound in a
declaration-only occurrence, one exact known bound, identical canonical
element shape and supported qualifiers. Two conflicting known bounds
are rejected even if the first declaration lacks a bound. It does not
infer a bound from an initializer or an omitted-bound definition,
reconcile pointer/reference wrappers, infer top-level const linkage,
or extend ordinary use lookup. Malformed or incomplete imported
membership and type edges cannot establish this entity. Inspect the
written HAS_TYPE, HAS_ENTITY, ENTITY_TYPE and ENTITY_DEFINITION separately.
Coverage annotation remains unchanged in this implementation step.

### Optional elaborated-header wire metadata (#742)

The model can retain an optional `elaboratedClassKey` (`class`, `struct`, or
`union`) on a prepared direct `Function` result or an actual `Parameter`.
It retains the same single `typeIdentifier`, source range, token ordinal,
qualifiers and named/unnamed slot. A present key requires a compatible
written shape and actual token coordinates; legacy constructors and JSON
without the optional key are unchanged. This property is **syntax metadata
only**, not authority for name introduction, scope, lookup, type, or calls.
At #742 the public parser still recovered `void f(class P*);` by its previous grammar;
actual narrow direct global header parsing and semantic proof are separate
follow-up steps. Existing ordinary syntax and semantic products are unchanged.

### Strict direct global elaborated headers (#743)

```cpp
void f(class P*);
class R* result(struct Q* p, const union U*);
void g(class Q* p) { Q* inner; }
```

The public parser now retains actual direct global function prototypes and
strict definitions in this narrow form. The result and actual normal
name-adjacent parameter slots retain the written class-key and the same single
Identifier. A strict independent header/body candidate must reach its actual
terminator; nested elaborated suffixes, members, block prototypes, qualified,
enum, ambiguous and recovered forms retain the previous path. The original
namespace `geom` example remains outside this grammar. The metadata is not an
ordinary type-name lookup: marked header bases, including a previously declared
class or alias, deliberately remain unresolved until the separate scope proof.
No class declaration or complete callable signature is inferred from an
unresolved marked base. Ordinary actual function/parameter syntax, scopes and
independent body execution remain available; an unresolved statement alternative
is not an executed branch. GCC and Clang independently accept the direct
namespace/global prototype and definition scope examples and reject earlier
uses; this is not evidence that CPG already implements that scope rule.

### Proved existing elaborated global header types (#746)

The direct global header subset can now use an actual prior compatible class
(`class` and `struct` agree; `union` remains distinct), including an earlier
actual introduced object-declaration Identifier. The exact result and parameter
base tokens precede their corresponding written boundaries in the actual
name-adjacent clause. Earlier actual named parameter values are skipped only
for elaborated lookup; ordinary type/name lookup is unchanged. A prior typedef
or incompatible class-key reports its existing semantic diagnostic at the
written token. No header class name is introduced here. In particular, an
unresolved possible earlier marked introduction prevents a later marked
canonical binding or later object-declaration class introduction from guessing
that missing occurrence. Unknown contexts, prior header claims not yet
independently supported, and macro-hidden written keys remain unresolved.
Metadata-only source readback checks persisted spelling and coordinates, not
unavailable original bytes. Ordinary callable typing uses only the established
proof. Actual header registration, same-header introduced identities and
statement-category selection remain later steps.

### Verified imported elaborated header occurrences (#747)

An imported `TYPE_DECLARATION` claim on the actual written class-key
identifier of a supported direct translation-unit return or parameter slot
is independently replayed with the existing introduced-object claims.
It belongs to the translation-unit scope, not the parameter scope. Its
boundary is the actual identifier ordinal plus one; the function remains
the structural item. Replay uses only previously verified occurrences:
a missing or malformed possible earlier introduction cannot justify a
later claim, and a current claim cannot prove itself. The return precedes
the parameters; actual later slots and body uses may see the verified
name, never an earlier slot. The original syntax identifier is the
canonical type anchor and never refers to itself.

By-value function definitions involving a verified same-header introduced
class are checked at the actual header end, rather than the function name
ordinal. A proved incomplete class uses the existing precise result or
parameter diagnostic and has no complete callable signature. An unknown
proof cannot authorize a new signature. Incomplete prototypes and pointer
components retain their existing rules. No header introduction is
produced by the ordinary parser in this step; unsupported syntax and the
remaining ambiguous body choices remain deferred.

### Ordered public header introduction (#740)

The public declaration product now includes actual direct global return and
parameter elaborated class-key occurrences in its existing ordered class
introduction pass. An independently proved absent name is registered once,
on the original written identifier, in the translation-unit scope with
`TYPE_DECLARATION` and its ordinal plus one. The construction-local overlay
contains only earlier verified occurrences; existing types, alias errors,
incompatible keys and unknown contexts retain their lookup behavior. Repeated
slots refer to the first occurrence and a later explicit class body completes
that same canonical identity. Public downstream products consume the same
declaration facts; no types or execution relations are manufactured by the
producer itself.

The existing private syntax-category and function-alias classifiers still
use their object-only introduction pass. In particular, a bare ambiguous
statement in a function body does not become a declaration just because the
public header now introduces that type. Its syntax selection is deferred.
Nested, member, qualified, friend, template and namespace elaborated headers
outside the supported direct translation-unit profile remain unsupported.

### Actual header-introduced name categories in direct bodies (#741)

For a supported actual translation-unit function header, a written
elaborated class-key token now withholds an ordinary ambiguous statement
choice with that name in its own body and subsequent direct global callable
bodies, including their actual lexical blocks. The marker itself is not a
binding. The existing private B4 proof uses the independently verified
header-enabled ordered introduction overlay only for these affected choices;
other B4 choices keep their object-only proof. For a choice in the same
function as the introducing header, its shared written token supplies the
logical time, while the actual containing choice/block supplies the structural
body path. Neither rejected branch supplies semantic authority.

The exact original declaration or expression alternative is selected only
when its category is proved. Nearest actual parameter, local value or type
alias shadows retain their ordinary category; a same-scope value category
does not invent a unique reference. An unresolved marker or conflicting
prefix remains ambiguous instead of retrying an outer guess. The public
analysis is rebuilt from syntax after selection: no private declarations,
types or flow are carried over. Syntax-only output retains raw alternatives,
and CFG-only output gains only the real selected statement's control flow.
Member/nested callable, qualified and other unsupported grammar contexts,
and the private function-alias classifier, are unchanged.
