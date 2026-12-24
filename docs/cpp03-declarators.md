# Recursive declarators, references and arrays

## Typedef names and reference qualification: historical research (#348)

The issue fixture is `typedef char *Pc; void f(const Pc p) { *p = 'a'; }`.
The longest self-consistent type-specifier sequence makes `Pc` a type name
and `p` the parameter name. The parameter is a const pointer to mutable
`char`, so the write through `p` is permitted but reassigning `p` is not.
`void f(const int Pc)` instead declares a parameter named `Pc` of type
`const int`. `static Pc;` lacks a declarator. These distinctions are found
in WG21 [N2356 §7.1/2](https://www.open-std.org/jtc1/sc22/open/n2356/dcl.html)
(1998) and [N1638 §7.1/2](https://www.open-std.org/jtc1/sc22/wg21/docs/papers/2004/n1638.pdf)
(11 April 2004, PDF page 105). The original §7.1/2 vector T1 wrongly
called `Pc` the declarator name. The original §8.3.2/1 T2 also confused
`const int&` (valid reference to const int) with `int& const` (invalid
direct qualification of the reference itself). The revised vectors keep
both original groups and titles, and the original corpus source files.

For `typedef int& RI;`, distinguish three forms:

| Form | Historical CWG 106 / N1638 expectation | Later CWG 540 / C++11 formulation |
|---|---|---|
| `const RI r = i;` | `int&` (ignore top-level cv) | `int&` |
| `RI& r = i;` | `int&` | `int&` |
| `const RI& r = i;` | `const int&` (union of pointee cv qualifiers) | `int&` |

[WG21 N1321, CWG 106](https://www.open-std.org/jtc1/sc22/wg21/docs/papers/2001/n1321.html)
contains the April 2001 proposal; the issue was moved to DR in October
2001. N1638 §7.1.3/7 (PDF page 109) has the same rule at the exact corpus
locator. [WG21 N2126, CWG 540](https://www.open-std.org/jtc1/sc22/wg21/docs/papers/2006/n2126.html)
records September 2005 objections, the October 2005 consensus to stop
propagating embedded qualification and the October 2006 working-paper
vote. This is evidence of a later change, not proof the later semantics
were the original ISO/IEC 14882:2003 wording. The exact published 2003
edition was not directly available; the 2003 WG21 DR documents N1434 and
N1505 link to an inaccessible protected archive. Thus the project retains
the historical corpus §7.1.3/7 union rule, supported by the nearby draft
and dated DR, and makes T2 unambiguous rather than replacing it with
current compiler semantics. Confirm the published edition if available
before claiming an edition-exact conformance result.

Reproduce compiler evidence from the repository root:

```sh
python3 .github/scripts/probe_cpp03_references.py --output /tmp/references.json
python3 specifications/cpp/03/tools/check_coverage.py --index-out /tmp/cpp03-index.json
python3 -m unittest discover -s specifications/cpp/03/tools -p test_check_coverage.py -v
```

The archived [observations](cpp03-reference-research.json) are observations,
not a normative test oracle: GCC 14.2.0 and Clang 19.1.7, targets x86_64-linux-gnu and x86_64-pc-linux-gnu, respectively,
C locale, `-std=c++03` and `-std=c++11`, each with `-pedantic` and
`-pedantic-errors`, `-fsyntax-only`, `-fdiagnostics-color=never`. No linking
or execution. All three original corpus examples are also compiled unchanged
and accepted by both compilers in every tested mode. The raw exit status, stdout/stderr and SHA-256 of each input
are recorded. Both accept the Pc example, the changed name grouping and
ordinary `const int&`; both reject `int& const`, writing
through `const int&` and reassigning const `Pc`. GCC rejects `static Pc;`
in both modes; Clang reports a warning under `-pedantic` (exit 0), escalated
to an error by `-pedantic-errors`. Both permit modifying the
referent of `const RI`. GCC rejects the additional reference layer in
C++03, but accepts it in C++11 and permits mutation. Clang accepts that
layer and permits mutation in both modes (warns about ignored `const`).
Neither observation overrides the historical rule. A zero exit code with
a warning is not a rejected program.

The public Parser (CPP03; syntax-only and analyzed) and packaged CLI JSON
have coverage of the current supported subset: `Pc` has the pointer
syntax, `p` has the written type `const Pc`, the assignment refers to `p`,
and the declared alias has a pointer-to-char `HAS_TYPE` chain. An explicit
`char *const p` and `const char *p` already have different qualified
pointer/element chains. The `const Pc` parameter does not yet have a
resolved computed type: #368 covers named parameter-base lookup and composition.
At the #348 research snapshot reference syntax was not parsed: even
`const int&` failed at `&`. #351 advances this baseline to actual direct
reference declaration types and rejects direct `int& const` at `const`.
The declaration `typedef int& RI;` now has a reference type. #365 resolves
plain `RI` in declaration bases to this same canonical reference type and
binds the written type identifier. #366 reconciles equivalent repeated
aliases. #367 now computes `const RI` and `RI&` as the same reference
and `const RI&` as a reference to const int under the explicit historical
union policy above. No later reference-collapse rule is inferred from
compiler acceptance; this is coverage of the selected historical corpus,
not verification of the unavailable published ISO 2003 edition. See #351 below for declared
types; actual binding and reference expression semantics remain #448/#449.
The #348 research itself did not claim any additional coverage.

## Parenthesized direct declarators (#349)

```cpp
int *(p); int (*q); int **r;
```

Use `Parser(Language.CPP03)` (or syntax-only configuration), or the packaged
CLI `--language cpp03 --json grouped.json grouped.cpp`. Each initialized
or uninitialized declaration has one `Declarator` per name. The optional
`cpp.parenthesizedDeclarator` structural child represents each written pair
of parentheses, with its complete physical fragment, own pointer-level
children and optional further grouping. `(p)` has no local pointer while
`(*q)` contains one; neither introduces another name or declaration.
`Declarator.localPointers()` exposes only the prefix outside all groups,
while `pointers()` is the compatible flattened immutable base-to-name
projection. The graph traverses only the true structural child roles:
there is never a second parent for an inner star or group. Historical JSON
without the optional group remains valid and unchanged; the new shape
round-trips, and NodeReplacer rebuilds just the affected ancestors.

`p` and `q` have one canonical pointer-to-int type; `r` has a pointer to
that type. In `static int *const (*volatile ((*deep))), (plain), *flat;`
three groups preserve distinct qualifier levels: `deep` points to a
volatile pointer to a const pointer to int; `plain` is int and `flat` a
plain pointer to int. The shared base/storage specifier applies independently
in each declarator, at file and block scope. `TOKEN_ORDINAL` and
`DECLARATION_ORDER` continue to identify the single name and its exclusive
boundary before any closing grouping parentheses or initializer.

Speculative local `a*(p)` may be a product or a declaration; parsing each
alternative uses an isolated cursor, so rejected alternatives do not leave
errors or group nodes on the committed tree. A missing direct-declarator
closing parenthesis before a semicolon or the next complete declaration
produces one exact `expectedToken RIGHT_PAREN` diagnostic and retains the
following declaration; no entity is created from the failed form. The
parser reads the grouping chain iteratively; a 64-level test checks every
physical pair, graph parent, JSON and the subsequent declaration. The
ordinary/strict parser and existing public JSON formats retain their
prior contracts. Only the grouping of pointer and plain object declarators
is implemented here; references, array and function suffixes are separate
work (#351/#352/#372/#375). The seven affected corpus groups remain Partial
with their other requirements unchanged.

The previously unsupported call/declaration ambiguity `T(p);` for a bare
local typedef name requires later name lookup; this task preserves the
existing product ambiguity without changing ordinary function calls.

## Built-in object address and pointer compatibility (#350)

```cpp
int f() { int a, b; int *p = &a; p = &b; return 0; }
```

Use `Parser(Language.CPP03)` and the packaged CLI
`--language cpp03 --json address.json address.cpp`. `AddressOf` is a unary
expression with its own operand and physical fragment; the position of
`&` (or its alternative spelling `bitand`) selects the prefix operation.
The binary operator and reference-declarator grammar are independent later
work. Syntax-only mode keeps both address nodes and the declarator without
computing any type. Full analysis binds `a` and `b` to their actual distinct
declarations by `REFERS_TO`, produces a canonical pointer to `int` with
`TYPE_ELEMENT`, and types `p=&b` as the same pointer. The initializer and
assignment keep their expression children, ranges, bindings, and JSON
links. The previously created pointer identity is also reused by the
standalone expression pass; a new pointer can be dereferenced in the same
pass before its type-element edge is committed.

The supported built-in addressing subset is an already bound object or
parameter (not a typedef) or a proven dereference, including parenthesized
operands. `&c` for `const int c` points to const int. Initializing `int
*const p=&i` is legal and cannot be confused with assigning to the const
pointer; `*p=2` has the mutable element type. With `const int* q=&i` the
immediate pointed-to object type gains const. The graph records a real
`HAS_CONVERSION` / `CONVERSION_SOURCE` / `HAS_TYPE` fact for that conversion
in initializer or valid assignment, retaining the original `AddressOf`
type and using the unqualified pointer value type (including when the
destination pointer is itself const). Identity initialization needs no
conversion edge. Definite cv removal, incompatible fundamental pointees,
and assignment to a const pointer are diagnosed without inventing a valid
assignment or conversion type. `int**` remains distinct from `const int**`;
no general multi-level qualification conversion, null pointer constant,
derived-to-base, void pointer, non-address RHS or other general initialization
rules are claimed (#445/#465/#466/#468/#469, base-path evidence #450/#438).
An unknown class/object-address overload or unproven value category is not
assigned a guessed pointer type; function/reference and class-overload
semantics are outside this subset.

`&true`, `&42` and other proven temporaries retain the original address
expression and operand, with a semantic `type.invalidAddressOf` diagnostic
at the address expression and no result type. The raw BooleanLiteral and
macro-origin tokens remain available; direct `&true`, macro operand `&T`
and generated `BAD` have their own physical ranges, and following statements
survive. Diagnostics filtering applies normally. Invalid known pointer
conversion uses `type.invalidAddressConversion` and a reason code.

Address-of selects storage, not the stored scalar value: it is not a
`DFG_READ` of the addressed object. The intraprocedural local lattice does
not yet model pointer aliases, so it withholds reaching-definition edges for
address-taken local/parameter storage (including potential object fields),
rather than falsely carrying the old `i` definition over a write `*p=2`.
Direct pointer assignment/initialization and unrelated local reads retain
their ordinary DFG facts; call-source summaries treat address as an opaque
source, and do not claim precise member effects for escaped storage. This
is deliberately conservative, not a new points-to analysis. The exact
selected entities remain available by `REFERS_TO`. Boolean-literal
statement §2.13.5/0 is now Full; §8.3.1/3 covers its T1/T2 in the supported
subset but remains Partial for the broader assignment/initialization rules.

## Reference prefix operators and declared types (#351)

```cpp
int x; int &r = x; int *p; int *(&s) = p;
```

Use the public `Parser(Language.CPP03)` or packaged CLI
`--language cpp03 --json reference.json reference.cpp`. A written `&` is a
`ReferenceSpecifier` with its own physical fragment in the declarator.
Pointer and reference prefixes are one ordered semantic projection from
base to name: `Declarator.operators()` includes nested groups and
`localOperators()` includes only the current level. `pointers()` remains
its compatible pointer-only projection. Levels containing only pointer
operators retain exactly the original structural `pointer` JSON role;
levels containing a reference use the ordered `declaratorOperator` role.
A level cannot contain both nonempty structural roles. Each occurrence can
be visited exactly once, and NodeReplacer and JSON preserve grouping and
order. A replacement converting the last reference to a pointer returns
to the old all-pointer representation. Macro and alternative spelling
references preserve physical provenance without changing the operator kind.

The declared type of `r` is `REFERENCE` with a `TYPE_ELEMENT` edge to the
canonical `int`; for `s`, that edge reaches the same `POINTER` type as `p`,
and then `int`. `int *&t` has the same type as `int *(&s)`; parentheses have
no separate semantic type. `const int&` is a reference to const int, and
`int*const&` is a reference to a const pointer. The reference type itself
cannot carry cv. Its identity is that of its canonical referent; no
storage requirement, width, alignment or pointer representation is
inferred. Equal int referents under ILP32/LP64 share the same reference
type; references to different pointer representations remain distinct.
Each name in a file/block init-declarator-list has its own ordered prefixes
and independent type.

Direct `int& const` fails at the written qualifier with
`syntax.qualifiedReference`. The grammar retains `void&`, `int &*p`,
`int &(*p)` and `int & &r` syntax, but type analysis rejects references to
void, pointers to references and direct reference-to-reference combinations
with one `type.invalidReferenceDeclarator` diagnostic at the offending
operator and no computed type for the invalid name. A malformed grouped
name recovers to the next independent declaration. Semantic diagnostics
honor the configured diagnostic threshold; syntax diagnostics retain their
existing recovery contract. The historical reference-to-reference rule for
an alias in #348 is not the direct `& &` grammar; #365 resolves a plain
reference alias but historical composition is unresolved until #367
and template contexts #547, not silently replaced by C++11 collapsing.

This task establishes declared reference types, not actual binding or
reference expression value categories. The initializer still has written
syntax and normal `REFERS_TO` for names (`x` and `p` in the example). A use
of `r` refers to its declaration but does not yet get a fabricated scalar
expression type or an address of the referent; `&r` is therefore unresolved.
A reference declaration is not tracked as independent scalar storage in
DFG. The direct variable initializer selects potential alias storage;
reaching-definition claims for that potential referent are withheld, and no
scalar DFG initialization edge is created for the reference itself. Other
unrelated scalar facts are preserved. Actual binding/initialization,
value categories, dereference/address-of referent and alias-aware dataflow
belong to #448/#449. The parameter and function-result recursive declarator
forms are separate (#372/#375). Both §8.3.2/1 and §8.3/6 remain Partial for
these and the other documented recursive forms; no claim of completed
historical conformance is made.

### Array suffixes and exact dimensions (#352)

A direct declarator keeps each `ArraySpecifier` at the level where its brackets
occur, in written order. Its optional expression is a syntax child; an omitted
bound (`[]`) is structurally different from an unsupported or damaged expression.
`modifiers()` constructs the type from the base outwards, applying array suffixes
in reverse order at each level before descending into a parenthesized group.
The existing pointer/reference projections and legacy JSON remain compatible.

A computed array has `TYPE_ELEMENT` and an optional positive BigInteger
`ARRAY_BOUND`, which are part of its canonical type identity. Thus `int a[3]`
and `int c[1+2]` share one type; `extern int b[]` has an incomplete array type.
The literal-only proof evaluates exact selected integral types, grouping and
same-type int/long signed or unsigned addition, subtraction, multiplication and
negation; intermediate signed overflow is rejected, unsigned arithmetic wraps at
the selected width. Direct character and boolean values are supported. Named
constants, mixed promotions, other operators and unsupported proofs remain
unknown, without fabricating a type or conflating them with omitted bounds.
Excessively large proof intermediates are conservatively left unknown.

Zero, negative, proven overflow and non-integral bounds have a semantic
diagnostic at the expression. Existing syntax/literal diagnostics are not
duplicated. A known void/reference/incomplete inner array element is rejected;
a lone definite definition without a bound or initializer is diagnosed while
retaining the incomplete type. Possible redeclarations and initializer deduction
are deferred. Direct cv qualification belongs to the element, not the array.
Class/function/abstract element validity, named integral constant expressions,
alias qualification, parameter adjustment, indexing/decay, initializer deduction
and object size/layout are distinct subsequent tasks. No scalar storage/dataflow
or guessed address-of-array semantics are emitted.

The declaration-order boundary of an array name follows its complete direct
declarator, before the initializer; the dimension may refer to an enclosing
name, not the declaration whose brackets are still being read. The numerical
proof of such named constants remains deferred.

### Recursive array/pointer/reference composition (#353)

The independent acceptance fixture is:

```cpp
int *a[3]; int (*b)[3]; int x[3]; int (&r)[3] = x;
```

Through `HAS_TYPE` and `TYPE_ELEMENT` the four names lead to
array → pointer → int, pointer → array → int, array → int, and reference →
array → int, respectively. Both `b` and `r` refer at the type level to the
same canonical array type as `x`; this is not a proof of runtime reference
binding. Syntax-only mode preserves brackets, prefix operators, nesting and
their exact ranges, without computed type edges. The same assertions are made
after JSON round-trip.

A direct array of references, pointer to reference and array of void each
produce a diagnostic at the offending modifier without a fabricated type.
An array of pointers to void is valid because the immediate element is a
pointer, not void. Both file and local recovery preserve later declarations.
Function element rules, member pointers, enum elements, reference binding and
array indexing/initialization remain separate dependent work; the corpus
records these unproven portions rather than claiming full conformance.

### CV qualification of arrays (#354)

For the acceptance fixture `extern const int a[2];`, the computed array has
no independent CV property. Its `TYPE_ELEMENT` refers to `const int`, and its
`TYPE_UNQUALIFIED` leads to the canonical array of two unqualified ints. The
unqualified shape has the same exact bound and its own element edge, and is
identical to the type computed for a written `extern int b[2];`.

Use `Graph.effectiveCvQualifiers(ComputedType)` to obtain the effective set
for a type. It follows array element edges until the first non-array type,
then returns that type's qualifier set. A missing, ambiguous or cyclic element
chain yields no result. Ordering follows `CvQualifiers.includes` (set
inclusion); all four sets and commuted const/volatile token orders retain
canonical identities. For multidimensional arrays, each unqualified counterpart
keeps its exact dimension, including absent (unknown) outer bounds.

An array of const pointers is effectively const; an array of pointers to const
ints is not. A const pointer to an array is not an array with const elements.
No extra qualifier property is written on an array, no independent mutable
array with the same qualified element is fabricated, and no size or alignment
is guessed. The graph representation and query survive JSON round-trip.
#365 applies this same canonical qualification to a written array typedef,
including unknown bounds and arrays of pointers. Repeated typedef
reconciliation (#366), aggregate initialization and indexing remain
dependent requirements where not yet proven.

### Named and abstract parameter declarators (#355)

```cpp
void f(int (*p)[3], int (*)[3]);
```

The same direct-declarator grammar parses the named and abstract forms.
A recursive parameter has an optional `ParameterDeclarator` structural child
with the ordinary prefix operators, array suffixes and grouping nodes.
Its name, when present, belongs to the enclosing `Parameter` only. The
abstract form has no invented identifier, name coordinates or `DECLARES` edge;
both parameters nevertheless have the same canonical pointer → array of
three → int type. A named recursive parameter becomes visible after the
complete declarator, not before its own dimension expression.

For a recursive type with an embedded name, a contiguous type-only physical
substring would be misleading. `typeSpelling()` therefore retains the ordered
preprocessed token spellings with only that name (and non-type specifiers)
removed; the full parameter and modifier fragments preserve the physical
source. The structural base CV set is recorded independently. Legacy simple
named/unnamed parameters and simple pointer types retain their historical
property and JSON representation.

The parser does not accept an omitted required base type or reinterpret an
empty pair of parentheses as an empty abstract declarator. Unadjusted direct
array parameters and reference-parameter semantics are not guessed; functional
suffixes and parameter adjustment belong to later tasks. Malformed recursive
headers retain the diagnostic range and recover later declarations.

### Unevaluated sizeof and target sizes (#356)

```cpp
int f(int x) { return sizeof(int*) + sizeof(++x); }
```

The expression tree contains two `cpp.sizeof` nodes, each with exactly one
operand: a `cpp.typeId` (using the same name-free declarator structure), or an
ordinary expression. Both operands are unevaluated. A name in an expression
operand can still be resolved and its type checked, but no executed CFG/DFG
edges, call relation or address-taken effect are produced inside that operand.
The sizeof result itself remains an expression. Grouped and ungrouped operands
follow ordinary unary binding power; only an unambiguous builtin/cv type prefix
selects the type-id form. Dependent typedef/class-name ambiguity is deferred.

The project explicitly defines the result's `size_t` representation for the
standard ILP32 profile as unsigned int, and for LP64 as unsigned long. This is
not a universal C++03 implementation assumption. Unmatched custom profiles
do not receive an invented size_t or value. Integer, character and pointer
sizes are measured in target char bytes, not host bytes. A complete array
size multiplies its exact bound by the recursively proven element size, with
no array-to-pointer conversion. The proof checks divisibility and size_t
representability and does not allocate an arbitrarily large product.
For the fixture, both sizeof operands have the same unsigned type; on ILP32
their values are 4 and 4, and on LP64 they are 8 and 4. The sum is 8 or 12,
respectively. The value is exposed through `UNSIGNED_CONSTANT_VALUE`.

A void type or an incomplete array is diagnosed at the operand; an
unrepresentable size is rejected before any narrowing. Unsupported
bool/floating/class layout, reference sizes and dependent type lookup stay
unknown (no guessed byte count), with broader representation work deferred.
Array-bound expression proof and parameter adjustment remain separate.
For a graph containing sizeof, selected constant analysis obtains the
necessary operand type evidence; literal-only programs retain their previous
independent constant-pass contract.

### Built-in subscripting and consumer-local array decay (#357)

```cpp
int a[2][3]; int f() { return a[1][2]; }
```

Each written bracket pair creates a `Subscript` expression, keeping the left
and right occurrences in their source order. For built-in indexing, either
operand can have array/pointer type and the other must have a proven integral
type. Thus `a[1]` and `1[a]` have the same row type. The array base retains
its own `HAS_TYPE`. An array-to-pointer conversion is a separate
`ImplicitConversion` owned by the consuming subscript (`HAS_CONVERSION`),
with `CONVERSION_SOURCE` to that operand and `HAS_TYPE` to the canonical
pointer to its element. A pointer operand does not require this conversion.

One subscript removes exactly the outer dimension: the first result in the
fixture is the existing array of three ints, the second is int. The second
consumer may convert that row to a pointer to int, but neither conversion
produces int** for the original multidimensional array. An array of unknown
bound still has an element type; its missing bound is not fabricated.
`sizeof(a[1])` proves the full row size without converting the row result,
and the type-only inner indexing conversion does not cause execution.

Known invalid integral/address combinations, a void element or a proven
incomplete pointer element have a diagnostic at the relevant operand.
Unresolved names, dependent types and possible class operator[] are not
guessed. Bounds violation is not a new mandatory diagnostic or a claim of
execution. A subscript retains the element type, including cv, without
inventing a modifiable-place or element-level alias/storage model. Indexed
writes remain deferred. General decay contexts, explicit pointer addition
equivalence, aggregate values and later lvalue semantics are separately tracked.

### String literal arrays

Ordinary parsed string literals retain their decoded Unicode text and individual
token spellings. A separate optional immutable `STRING_CODES` sequence records
target execution code units, including exactly one terminal zero after all
adjacent tokens are concatenated. Embedded zero units remain real elements.
When the selected single-code character profile proves the complete sequence,
the literal has a canonical ARRAY of const CHAR or const WCHAR_T; its bound
is the sequence length, not the UTF-16 length of the decoded text. The array
and its qualified element have canonical unqualified counterparts. Under the
standard LP64/ILP32 project profiles `sizeof("a\0b")` is 4 and
`sizeof(L"x")` is 8. A custom character profile can prove a bound without
selecting a custom size_t layout (see #514).

Numeric string escapes denote raw storage units and do not pass through
the ASCII/Latin-1 scalar encoding or a UCN fallback map. This corrects the
previous ASCII string policy: `"\xFF"` fits an eight-bit char storage unit.
The ordinary character decoder now uses the same raw storage policy (#576);
preprocessing retains its previous policy. Direct characters, simple escapes and UCN use the selected
execution mapping; an unmapped scalar preserves syntax but has no invented
sequence or array size. Multi-unit narrow encodings (#570) and fitting raw units with no lossless
Unicode projection (#571) are described below. Historical JSON without codes remains readable.

Direct string-literal subscripting with a proven in-range index exposes the
raw `STRING_ELEMENT_CODE`, including the terminator, not an invented promoted
integer, executed read or alias-storage fact. Static duration and general
pointer conversions remain separate.

### Explicit narrow UTF-8 string encoding

Select `CppNarrowStringEncoding.UTF8` on the translation unit's immutable
`CppTargetDataModel`, or pass `--cpp-narrow-string-encoding utf8` to the CLI.
The default is `SINGLE_CODE` (CLI `single-code`), preserving earlier
character mapping and historical JSON. The explicit UTF-8 profile requires
eight-bit char storage. It maps direct source scalars, UCNs and simple
escapes to exact UTF-8 bytes; it never silently substitutes unmapped or
invalid source scalars. It does not select UTF-8 for character literals,
wide strings, or preprocessing. The UTF-8 mapping supersedes the
single-code narrow string fallback table only for these scalar mappings.

For `sizeof("\u00E9") + sizeof("a\0" "b")`, UTF-8 produces [195,169,0]
and [97,0,98,0], so the sizes are 3 and 4; the single-code Latin-1 profile
produces [233,0] and the same second sequence, giving 2 and 4. The
numeric escape `"\xFF"` is still [255,0], not a UTF-8 encoding of U+00FF.
This independent setting changes the array bound, not the known LP64/ILP32
size_t policy or the identity of equal CHAR/array shapes; other custom layouts
remain under the previous conservative policy. Fitting raw-only codes that cannot be represented by the legacy Unicode
projection are described in the next section. No storage duration or pointer lifetime is implied.

Compiler controls: GCC 14.2.0, `-std=c++03 -pedantic-errors -fsyntax-only
-fexec-charset=UTF-8` and `-fexec-charset=ISO-8859-1` with array-bound
assertions for the literal sizes above.

### Numeric units without a decoded Unicode projection

The authoritative `STRING_CODES` sequence can include fitting numeric
escape values outside Unicode scalar space, e.g. raw surrogate 0xD800
and 0x110000 in the default 32-bit wchar_t profile. They do not denote
valid UCNs. The existing conservative wide numeric policy uses the
nonnegative range of its declared underlying integer (up to 0x7fffffff for
signed wchar32); explicit unsigned wchar32 permits up to 0xffffffff.
A greater magnitude reports `numericEscapeOutOfRange`; it is not truncated.
The magnitude check consumes every hexadecimal digit before constructing any
large integer, and does not allocate a BigInteger for an overflow.

`StringLiteral.decodedValue()` and `StringLiteralPart.decodedValue()`
return an optional projection. Existing `value()` accessors still return
the original text for every previously representable literal; they throw
`IllegalStateException` when there is no lossless text. No replacement or
surrogate string is invented. JSON explicitly writes
`stringTextUnavailable: true` in this case; old JSON without the marker
still requires its existing stringValue. Each constituent token may carry
its own exact unterminated `STRING_PART_CODES` (including an empty sequence);
only the complete aggregate has the automatically appended terminal zero.
An unmapped scalar in another token leaves the aggregate units unknown, while
known part units and all raw spellings remain accessible. No synthetic type
is assigned when aggregate evidence is absent.

The fixture `sizeof(L"\x110000") + sizeof(L"\xD800")` proves 8 + 8 = 16
for the project ILP32/LP64 profiles. Direct indexing of the former gives
raw 1114112 at index 0 and zero at index 1, not a promoted constant.
The UTF-8 string profile and preprocessor rules are unchanged. Matching raw
numeric semantics for character literals are implemented in #576 below. Static
duration/pointer semantics remain deferred.

Compiler controls: GCC 14.2 and Clang 19.1.7 accept both wide numeric escapes
with `-std=c++03 -pedantic-errors -fsyntax-only`. GCC also permits high-bit
numeric wchar32 escapes that our signed nonnegative policy conservatively
rejects; 0x100000000 is rejected by GCC. These observations are not a claim
that every C++03 implementation uses the project profile.

### Shared numeric character and string storage semantics

Ordinary character literals and string literals now use the same token-local
numeric escape collector. For an ASCII character profile, `'\xFF'`
contains raw 255 (signed plain char -1 or unsigned plain char 255), and
`"\xFF"` contains [255,0]. The scalar mapping or fallback does not
reinterpret the numeric unit. `L'\xD800'` and `L'\x110000'` have exact
wchar_t values 55296 and 1114112 under the default wchar32 profile;
`CharacterLiteral.decodedValue()` is empty and `decoded()` throws
`IllegalStateException` rather than manufacturing text. JSON records the
explicit `characterTextUnavailable` marker; older graphs and representable
literals retain decoded text and their existing exact values.

Character counts are based on the selected code units, or historical
decoded scalars when old graphs lack codes. The existing project
implementation-defined narrow multicharacter packing and wide final-unit
policy is unchanged. Explicit UTF-8 applies only to strings: a single
ordinary character still uses its chosen scalar mapping (including a
configured fallback), never a multibyte widening. UCNs retain scalar validity
checks and numeric raw escape overflow retains the exact diagnostic and
recovery. Preprocessing arithmetic, token-pasting, stringization and #line
remain unchanged.

Run the fixture `src/test/resources/fixtures/cpp/03/literals/raw-character-units.cpp`
with the public Parser or CLI `--cpp-character-profile ascii-wchar32`.
The task's example uses a cast; this fixture inspects the same three
literal values independently without requiring later cast grammar (#370).
GCC 14.2 in strict C++03 with `-fexec-charset=ASCII` and Clang 19.1.7
in strict C++03 with its default UTF-8 execution charset both produced
the expected raw values (Clang rejects the ASCII flag itself).
Both rejected narrow 0x100, wide 0x100000000 and UCN surrogate.
These are compiler controls, not a universal implementation claim.

### String literal identity and direct const writes

Two written string literals with equal decoded text or equal execution units
remain two syntax occurrences. They may share the same canonical computed
array type; this is not a shared storage or address identity. No value about
pointer equality is inferred from matching text or differing syntax nodes.
The C++03 choice whether equal literals share storage is implementation-defined.

The fixture `int f() { log("a","a"); "a"[0] = 'b'; return 1; }` retains both
call arguments, the separate literal in the subscript, its const CHAR element
type and the following return. In full analysis, a direct assignment,
supported compound addition assignment or prefix increment on a proven
const string-literal element produces `type.invalidStringLiteralWrite`
at the underlying subscript, including grouped and commuted index forms.
Its stable parameters are the operation (ASSIGNMENT, ADDITION_ASSIGNMENT
or PRE_INCREMENT) and element kind. No result type or write-flow evidence
is invented for the failed operation. Reads retain their type and any proven
literal unit. The same written array bound and mutable declaration
`char a[2] = "a"; a[0] = 'b';` is not the source literal: its element type
is unqualified and it receives no literal-write diagnostic. Actual copying
into a mutable array (#475) and general modifiable-place analysis (#445)
remain separate.

This is the direct const type error, not a mandatory diagnostic of
undefined behavior after qualification has been removed. Following a
proved string-literal origin through a cast and distinguishing the later
access is deferred to #370/#447. General array-to-pointer conversion and
pointer comparison (#444) must preserve the unresolved storage-sharing
choice.
