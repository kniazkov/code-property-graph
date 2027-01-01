# C++03 declarations in source order

## Translation-unit sequence (#337)

```cpp
int a(); class C {}; int b() { return 1; }
```

Use the public `Parser` with `Language.CPP03`, or run the packaged CLI with
`--language cpp03 --json graph.json ordered.cpp`. Whether analysis is enabled
or the parser is in `syntaxOnly()` mode, the translation unit has one immutable
`declarations()` list: the prototype `a`, the class definition `C`, and the
function definition `b`. This is the order of preprocessed source occurrences,
not a sort by physical file offset. Included and macro-generated declarations
occupy the position at which they enter the translation unit.

The sole structural child descriptor is `declaration`, accepting declarations
of the common abstract type `declarationOccurrence`. The `functions()` and
`classes()` methods, and the old `children("function")` and
`children("cpp.class")` queries, are compatibility projections of the same
instances. They are not additional traversal roles, so each declaration has
one structural parent and appears once in serialization. The canonical
builder takes `setDeclarations` or the `declaration` child role.
`NodeReplacer` keeps unchanged siblings shared, their order intact, and the
previous immutable tree unchanged.

JSON now writes the canonical declaration array. Old JSON with separate
function/class arrays and the historical two-list constructor/builder are
still accepted. When both buckets are present, their interleaving is
recovered using distinct, increasing preprocessed token ordinals if all
are available and agree with each bucket's original order. Otherwise,
physical ranges can recover the sequence only if they all refer to the
same source occurrence, are nonempty/nonoverlapping, and do not contradict
any available token ordinals or bucket order. Equal source names alone do
not establish the same occurrence. Conflicting complete ordinals are not
overridden by physical offsets. If neither method proves the interleaving,
the deterministic fallback is the original function bucket followed by
the original class bucket. `declarationSequenceKnown()` then returns false
and JSON preserves `declarationSequenceKnown: false`, including through
replacement and subsequent serialization. A single-kind old bucket already
defines its own order. Mixed canonical and legacy child roles are rejected.

The initial ordered-occurrence model was introduced for functions and class
definitions; subsequent tasks extended its syntax. It stores declaration
occurrences and does not by itself merge redeclarations.

## Recovering a damaged top-level declaration (#338)

```cpp
int bad( ;
int next() { return 9; }
```

The public recovering `Parser` returns a partial translation unit rather than
abandoning the entire input. The packaged CLI writes that partial JSON graph
and exits with an error status. The strict low-level
`CppParser.parse(CppLexer.lex(source))` still throws its first
`SyntaxException`; it does not return a recovered tree.

The first item in the canonical declaration sequence is an
`errorDeclaration` with the complete consumed physical span `int bad( ;`.
Its stable error code is `expectedToken` with arguments `type name` and
`SEMICOLON`. The optional `errorLocation` child stores the precise failure
site at the semicolon, independently of the occupied span. It is a location,
not a second error or diagnostic. `SyntaxError.diagnosticFragment()` returns
that site, falling back to the ordinary error fragment for historical
error-expression and error-statement nodes. Collection and publication use
the same exact site, including lexical/reserved-word errors, so the report
is not duplicated by diagnostic analysis. The next item is the normal
function `next`; its return expression retains value 9 and its supported
type fact. Error declarations participate in the sole structural declaration
role, but not in the function/class projections.

Recovery consumes a unit-level semicolon even if a damaged parameter list
has no closing parenthesis. If it encounters an opened body, braces are
balanced and the body's own final delimiter is consumed before another
unit declaration can be parsed; members of a discarded class are never
promoted to unit scope. A new recognizable header after a damaged
declaration is left unconsumed. EOF is sticky and one incomplete declaration
produces one report, not a loop. A source occurrence boundary is not a
license to discard unrelated input: a recognizable next function/class
prefix in a different physical source is not parsed as a damaged
parameter. When the precise failure is discovered at a new source's first
token, the discarded span remains in the preceding source and the failure
site accurately identifies the next token. Truly cross-source ranges
remain absent rather than fabricated. An unterminated comment continues
to follow the existing physical preprocessing diagnostic contract.

This is bounded recovery for the currently supported grammar, not a
general reconstruction of arbitrarily malformed C++03 headers. The
parser preserves a subsequent recognizable declaration where a boundary
can be identified; it does not invent missing braces or guess the intent
of ambiguous incomplete nested declarations. JSON, typed builders and
`NodeReplacer` preserve both distinct ranges and the original immutable
tree. Earlier snapshots without an error-location child remain readable.

## Base type-specifier sequences (#339)

```cpp
int f() { unsigned long int n; int unsigned u; long double d; return 0; }
```

Parse this input using the public CPP03 `Parser`, or run the packaged CLI
with `--language cpp03 --json graph.json base-specifiers.cpp`. The function
body contains three separate declarations, each with exactly one declarator.
Their normalized `typeName` values are `unsigned long`, `unsigned int`
and `long double`; `typeSpelling` retains the written token order and
physical spelling. The declaration fragment covers the original declaration.
Full analysis attaches `UNSIGNED_LONG`, `UNSIGNED_INT` and `LONG_DOUBLE`
types to the declarators. The same finite C++03 table is used in local
declarations, function results and parameters.

The table accepts the permitted orders of fundamental type words. In
particular, `long` and `long int` are one type; `signed` and `signed int`
mean `int`. `short` and its unsigned partner, `signed char` and
`unsigned char`, plain `char`, `wchar_t`, `float`, `double`,
`long double`, `bool` and `void` remain separate kinds with the stated
target profile. The interning pool does not confuse equal-width ranks or
plain char with signed char, including when plain char is configured as
unsigned. Function `returnTypeName()` and parameter `typeSpelling()`
still expose their original written spelling; `normalizedReturnType()`
and `normalizedType()` additionally expose canonical expanded type
syntax (including pointer levels already supported). The optional
`normalizedTypeSpelling` property preserves a difference, including a
macro-expanded spelling, across tree replacements and JSON. Historical
nodes without it retain their original spelling. A local declaration's
`const` and `volatile` flags and header normalized spelling preserve
base qualifiers. Qualified semantic types and per-level volatile handling
were deferred in #339 and are now implemented in #345 below. No unqualified
HAS_TYPE is substituted for a qualified declaration.

Unrelated specifiers, duplicate fundamental words, direct duplicate CV
qualifiers, and later-standard `long long` are rejected by this C++03
profile. For example `unsigned double`, `int int`, `signed bool`,
`unsigned bool`, `short bool` and `long bool` each produce one
`syntax.invalidTypeSpecifiers` report with the written sequence and a
stable reason, without giving the invalid declaration a semantic type.
The recovery node retains the full damaged declaration/statement while
its error location identifies the specifier sequence; subsequent valid
statements or declarations remain available. `const x;` does not invent
a missing base/declarator. The strict parser still rejects malformed
inputs. Both GCC 14.2 and Clang 19.1 in strict `-std=c++03 -pedantic-errors`
accept the example and reject the invalid specifier sequences above.

The implemented fundamental-sequence order covers §8.3/4. Other groups
remain partial where broader class, enum, elaborated or typename
specifiers, alias-introduced qualifiers, destructor/conversion exceptions,
intermixed declaration specifiers or bit-fields are not yet supported.
The invalid bool modifiers are now checked, but integral promotion values
from bool to int remain for #465, so §3.9.1/6 stays partial. This task is
not general declaration grammar, name lookup, qualified type identity,
or integral promotion analysis.

The dependent residual checks are tracked separately: #389/#391/#422/#547
for broader specifiers, #365/#366/#547 for alias/template-qualified syntax,
#440/#441/#548 for conversion/destructor exceptions, #365/#368/#389/#422
for named types, and #341/#549 for interleaving other declaration
specifiers and bit-field signedness. None is treated as complete here.

## Unit-scope init-declarator lists (#340)

```cpp
int a = 1, b = 2; int f() { return b; }
```

Parse this with `Language.CPP03` or the packaged CLI
`--language cpp03 --json graph.json global-objects.cpp`. The translation
unit contains two structural children: one `Declaration` with the shared
base `int` and two ordered init-declarators `a = 1`, `b = 2`, and then
a separate function definition `f`. Each valid declarator has its own
name, physical range, token ordinal and initializer. Analysis declares
both names in the unit's scope; the return-use of `b` refers to the
second declarator and has the same computed type. No unit-scope
execution or local reaching-definition fact for global storage is
invented by this task. A prototype/definition prefix is recognized before
parsing a simple object list; existing function and local declaration
forms and the base-specifier normalization from #339 remain intact.

`Declaration.initDeclarators()` is the authoritative immutable list in
the single `declarator` child role. Valid entries are `Declarator`
instances; recoverable malformed or missing unit-scope entries are
`ErrorDeclarator` instances of the common abstract
`initDeclaratorOccurrence` type. The legacy `declarators()` query
projects only valid named declarators, in their original order, with
the same instances. It never invents a name for an error slot.
Old JSON containing only valid declarators still reads unchanged.
The typed builder accepts the ordered mixed list through
`setInitDeclarators`; `NodeReplacer` can replace one error slot while
retaining the valid siblings, the following function, and the old tree.

For `int *p, x=call(1,2), *q;` pointer levels belong to the particular
declarator, and the comma inside the call does not divide the list.
For `int a=1,, * , bad+2, b=3, ;` the two valid names remain in order;
the three other malformed/missing middle slots and trailing missing slot
carry their own diagnostics. A missing slot has an empty occupied range,
with the actual comma or semicolon retained as its error location.
Recovery consumes through the next list delimiter only when outside
nested parentheses/brackets/braces, and leaves the delimiter for the
surrounding list. An outer semicolon bounds a malformed unclosed
parenthesis; a recognizable following function or physical source
boundary is not swallowed. A missing initializer can remain an
`ErrorExpression` under a valid named declarator. If the sole element
cannot declare any name, the damaged unit declaration may instead be
the existing `ErrorDeclaration`; an unrecognizable declaration
terminator belongs to #338 recovery, not to a fabricated named slot.
The strict parser still rejects the malformed inputs.

These changes do not parse mixed object/function/alias declarators in
one group or complete recursive declarator and storage-specifier
semantics. Corpus §7/1 remains partial pending namespaces (#395),
linkage specifications (#483) and narrow template declaration/
specialization/instantiation syntax (#550, without semantic
instantiation). §7/4 remains partial pending recursive/qualified
declarators and complete type associations (#344/#349/#351/#352/#372/
#375/#409/#551). §8/1 remains partial pending shared declaration
specifiers and mixed or function/type declarator shapes
(#341/#365/#372/#375/#377/#551).

### Shared declaration specifiers

```cpp
static int a = 1, b; extern int c;
```

Parse with the public `Parser(Language.CPP03)`. The ordered unit declarations
contain two groups: `Declaration.storageClass()` is `STATIC` for the first and
`EXTERN` for the second. Only `a` has an initializer. The declarations analysis
writes the explicit `STORAGE_CLASS` property onto each valid declarator
(`graph.property(item, Properties.STORAGE_CLASS)`); recovered slots have no
such property. The same rule applies to written `TYPEDEF`, `BASE_CONST`, and
`BASE_VOLATILE` (the latter two describe the shared base, not an outer pointer).
The syntax-only tree stores those facts once on its containing declaration; the
ordered children are still distinct occurrences, never shared specifier nodes.

`unsigned static long int n` has canonical `typeName() == "unsigned long"`,
base-only `typeSpelling() == "unsigned long int"`, and full
`declSpecifierSpelling() == "unsigned static long int"`. When the base is
noncontiguous or macro ranges overlap, its spelling is reconstructed from
ordered base tokens; the full specifier spelling retains the original physical
slice when possible. A supported function or parameter also retains an optional
explicit storage class and its declaration-specifier spelling separately from
its return/parameter type. JSON preserves the new optional properties; older
JSON and old constructors still work, with no inferred storage class.

Multiple storage classes (including repeated identical ones), storage combined
with typedef, and duplicate typedef cause `syntax.invalidDeclarationSpecifiers`
with the written sequence and a stable reason. Recovered declarations/statements
retain the complete discarded span and a separate precise diagnostic location.
Storage requires a valid init-declarator in the supported object form.
No storage duration, linkage, context-specific storage restrictions, friend or
function-specifier rules, anonymous-union exception, or full recursive type semantics are inferred by this step. The CV subset is
implemented in #345 below; other aspects remain separate contract tasks.

### Declaration versus definition

```cpp
extern int count; int count; int f(); int f() { return count; }
```

The public `Parser(Language.CPP03)` preserves all four occurrences in order.
For each named occurrence, `graph.declarationKind(node)` returns an optional
`DeclarationKind` computed by the declarations analysis (also selectable
as `AnalysisResult.DECLARATIONS`). The first and third occurrences above
are `DECLARATION_ONLY`, the second and fourth `DEFINITION`. A function with
an empty body is still a definition; a prototype does not have a body.
An object with an explicit `extern` and initializer is a definition, while
an uninitialized extern object is only a declaration. A static data member
declared inside its class is only a declaration, even with an allowed in-class
initializer. An ordinary nonstatic member is a definition of the member.

`TYPE_ALIAS` and `TYPE_DECLARATION` introduce type names but are not
definitions; a written class definition is `TYPE_DEFINITION` (both
`introducesTypeName()` and `isDefinition()` are true). Named parameters of supported complete
function/constructor definitions are definitions, those of prototypes are
declaration-only. Unnamed parameter syntax does not invent a named entity.
Damaged declarators, and named callable/class occurrences containing syntax
recovery, receive no classification; valid sibling declarators still do.
An absent property is unknown, not declaration-only. This analysis result
is not an AST child and is absent in syntax-only and historical JSON without
this result. Serialization retains it when present.

This is a classification of each occurrence, not proof of well-formedness,
linkage, entity equivalence, storage duration or executed initialization.
Forward class declarations, language-linkage specifications, using forms,
out-of-class member definitions and broader initialization semantics will
extend the classification in their own tasks.

### Identifier reservation by declaration context

```cpp
int _local; int f() { int _value = 1; return _value; }
```

Both spellings are C++03 identifiers and remain in the syntax tree. In
declarations analysis (`AnalysisResult.DECLARATIONS`, included in full
analysis), `graph.identifierReservation(node)` reports the known
spelling-based reservation of a named occurrence:

* Double underscore anywhere or an initial underscore followed by an uppercase
  ASCII source letter is `RESERVED_FOR_ANY_USE`.
* Otherwise an initial underscore in the global namespace is
  `RESERVED_IN_GLOBAL_NAMESPACE`: the global `_local` above.
* All other supported contexts and spellings are `NOT_RESERVED_BY_SPELLING`:
  block-local `_value`, ordinary user names, and single-underscore lowercase
  member/parameter names.

The classification uses canonical identifier identity rather than the physical
macro invocation or UCN spelling. It is a graph property, not an AST child;
it survives graph JSON, is absent in syntax-only and older JSON without the
result, and does not create a name when a parse fails. A detached subtree
without a proven context does not claim a category for single-underscore names.

C++03 does not require a diagnostic for using a reserved implementation name.
The current CPG policy records the category without an additional warning or
error; it does not refuse parsing, name lookup, or type analysis on this basis.
This is independent of keyword restrictions and predefined macro rules.
Legal uses of `__LINE__`, `__FILE__`, and `__cplusplus` still expand normally;
the existing protected-macro diagnostics remain unchanged. An observation of
`NOT_RESERVED_BY_SPELLING` is not a guarantee of legality: contextual
standard-library reserved names and the complete namespace/language-linkage
forms remain subsequent tasks.

### Independent declarator types

```cpp
int a, *b, **c;
```

The existing declaration-type pass is sufficient for this subset; the
contract adds explicit regressions without changing it. Parse using
`Parser(Language.CPP03)`. The common base is `int`, and the three
`Declarator.pointers()` lists contain zero, one, and two distinct written
pointer occurrences. Read each name's `HAS_TYPE` edge. The type of `a` is
`int`; the `TYPE_ELEMENT` of the type of `b` is the same computed node,
and the `TYPE_ELEMENT` of the type of `c` is the type of `b`. Equivalent
types in separately written declarations, reordered init-declarators, local
declarations, class members and parameters reuse the same canonical nodes
within this translation-unit analysis; JSON preserves the edge targets.
No modifier syntax child is shared between names.

Selecting just `AnalysisResult.HAS_TYPE` computes the chain without running
control-flow, data-flow or call-target analysis. The common storage-class
property remains on each declared entity, not on a pointer type.
Written base qualifiers and individual pointer qualifiers remain separate;
qualified computed type identity was added by #345 below. A qualified
declarator never receives an invented unqualified type. A malformed
pointer slot receives no invented type and does not affect valid siblings.

This verifies plain and recursively unqualified pointer declarators, not
general grouped, reference, array or function declarator semantics. The
address-of initializer `int* p = &x;` from the corpus awaits the address-of
expression task; a supported pointer-variable initializer already retains
its own syntax and type association.

### CV-qualification of each type level

```cpp
int f() { const int x = 1; volatile int v; int const y = 2; return x; }
```

With the public parser, the `HAS_TYPE` targets of `x` and `y` are the
same canonical `ComputedType` with `kind() == INT` and
`qualifiers() == CvQualifiers.CONST`. The `VOLATILE` version for `v`
and the `NONE` version for the function result are distinct. Each qualified
type has a `TYPE_UNQUALIFIED` edge to the canonical unqualified type of
the same level. For integer and character types the layout reconstructed
for an occurrence in ILP32 or LP64 has unchanged width and signedness.
The type pool retains the same representation key and related type/declaration
identity, changing just the qualifier set. It does not invent numeric alignment
values unavailable from the target profile.

`CvQualifiers` represents exactly four immutable sets. `includes(other)`
implements reflexive set inclusion: const and volatile each include NONE
but neither includes the other; CONST_VOLATILE includes both.
`union(other)` is idempotent and independent of ordering. A spelling
`volatile const` and `const volatile` therefore produces the same type.
Direct repetition in source remains a syntax error, unlike semantic
reapplication of an existing qualifier set.

For `const int *volatile p`, the outer pointer has VOLATILE and its
`TYPE_ELEMENT` points to CONST int; the pointer's unqualified counterpart
is still a pointer to CONST int, not to unqualified int. Each written
`PointerSpecifier` preserves its own const/volatile set and physical range,
including macro spelling; header type spelling preserves original order while
the normalized spelling uses const then volatile at each level. Qualified
class types retain their defining declaration and qualified void is supported.
Only true cv flags are serialized on the computed type; historical JSON without
those fields still describes an unqualified type. The separate
`TYPE_UNQUALIFIED` edge and canonical shared targets survive new JSON.

An empty cv init-declarator list such as `const int;`, or a directly
repeated qualifier such as `int *volatile volatile p;`, is recovered
with its exact existing error code and range, without creating an entity or
type for the failed slot. A valid sibling keeps its own type. Unnamed
parameter syntax is not an empty init-declarator list.

Declaration typing does not establish generalized qualification conversion,
overload matching, or lvalue mutability. The existing expression passes
remain conservative: no typed modifying result for a const target, and no
speculative exact call through an unresolved top-level cv signature or
cv-qualified receiver. Actual typedef/alias and template qualification,
arrays, incomplete object types, enums, and explicit alignment remain
dependent work; the declaration-level identity and set inclusion are
available now.

### Qualification of nested pointer layers

```cpp
const int *p; int *const q = 0;
```

For each declarator, follow `HAS_TYPE`, then `TYPE_ELEMENT` from the outer
pointer inward. The first declaration has an unqualified pointer to CONST
int; the second has a CONST pointer to unqualified int. The latter's
`TYPE_UNQUALIFIED` target is an unqualified pointer to int, not the pointer
to const int.

In `int *const *volatile`, the written pointer list is [CONST, VOLATILE]
from the base outwards. The computed outer pointer is VOLATILE, its element
is the CONST pointer, and that element's own element is unqualified int.
Removing qualification at the outer level preserves its qualified
pointee. Reordered whitespace and equivalent macro-expanded spellings
share the same canonical computed node, whereas swapping which star owns
each qualifier changes the type. Function parameters preserve the same
canonical nesting and their original header spelling.

The static expression check
`void write(int *const p) { *p = 2; }` leaves the potentially valid pointee
unqualified, so the assignment has type int. Conversely
`void blocked(const int *p) { *p = 2; }` does not receive a typed modifying
result. These are type-level checks on parameters, not an attempt to
dereference a known null pointer or to prove runtime pointee storage.
Direct pointer reassignment is independent: a pointer to const may be
reassigned without modifying its pointee.

This verifies the existing per-level construction with no production-code
change. Full address-of/pointee association in the corpus example, complete
modifiable-lvalue diagnostics, further recursive declarators, and the rule
that qualifiers on arrays attach to their elements remain separate tasks.

### Opaque asm declarations

```cpp
asm("nop"); int tail();
```

The public parser retains an `AsmDeclaration` as a declaration occurrence
or block statement. Its single narrow `StringLiteral` operand has the
decoded value and original range/spelling, including adjacent narrow
string tokens joined during translation. The following prototype remains
a separate occurrence. A class member asm is not a supported declaration.

The platform-independent profile does not execute assembler text or infer
specific machine effects. GNU extended/volatile asm forms and wide string
operands are outside this profile; malformed syntax is recovered as an
error with its own diagnostic location. A reachable block asm is an opaque
CFG boundary: an incoming edge records reaching it, but no fallthrough,
runtime operand evaluation, call or reaching-definition proof is invented
across the unknown effect. Subsequent AST and name facts remain available.
This conservative result does not imply that the source is unreachable
in a concrete implementation.


### Named class-key occurrences (#700)

The [exact Goat input](../src/test/resources/fixtures/cpp/03/declarations/named-class-occurrences.cpp)
is checked together with the [forward/empty-body regression](../src/test/java/com/kniazkov/cpg/parser/cpp/CppNamedClassOccurrenceTest.java).
Each written named `class`, `struct` or `union` at translation-unit scope
has the same `cpp.class` node type; its `key()` identifies the spelling and
`isDefinition()` records whether braces were written, even when empty.
Only definitions introduce a member scope; forward declarations introduce
a type name in their enclosing scope. Access starts private for class and
public for struct/union without manufacturing an access label.

Old JSON and the historical constructors retain the class-definition
meaning: the optional `classKey` property is omitted for class, and
`forwardDeclaration` is only emitted for a declaration without braces.
The syntax/classification task did not itself establish canonical identity
or completeness. Named class identity and visible definitions are covered
by #701 below; the narrow ordinary elaborated form is covered in #702.
Anonymous unions (#703), inheritance, nested contexts and union layout remain separate. The original compound-type and
parameter-initializer corpus now has actual struct nodes, but field-access
types and direct object initialization respectively remain unproved.


### Canonical named class identity and visible definitions (#701)

Follow the [exact Goat fixture](../src/test/resources/fixtures/cpp/03/declarations/canonical-class-prefix.cpp)
and the [canonical prefix and actual member-use tests](../src/test/java/com/kniazkov/cpg/parser/cpp/CppCanonicalClassPrefixTest.java).
Before the definition, the written type identifier refers to the forward
occurrence; after the definition it refers to the latest compatible
visible occurrence, not necessarily the definition itself. Both share one
canonical class type with a single `TYPE_DECLARATION` to the earliest
compatible declaration. The four cv variants share the unqualified class
identity without merging the distinct cv sets or asserting layout.

The declaration sequence, token boundaries and declaring scope identify
the family; equal names across translation units never suffice.
`class` and `struct` are compatible, while `union` is a distinct family.
A conflicting key or second definition has a semantic diagnostic at its
written name and does not retroactively invalidate earlier proofs.
A contradictory visible prefix does not supply a selected type or body.
Unknown or inconsistent imported coordinates/ownership do not justify
merging declarations. A single historical class shell does not prove that
its body is complete.

Existing member-call and field-flow selection verifies a unique actually
visible complete definition at the actual use (or the object declaration
for initialization), independent of the first canonical anchor. No
target or field-flow fact is invented for an earlier pointer call before
the definition, or after a conflicting definition. Existing access and
receiver constraints remain; general incomplete-object legality (#387),
member-expression typing (#392), general elaborated names (#390), nested and
qualified lookup, inheritance and class/union physical layout remain
outside this proof. The [malformed graph controls](../src/test/java/com/kniazkov/cpg/analysis/ClassNameIndexTest.java)
check duplicated type anchors, wrong scopes and unknown declaration order.


### Ordinary elaborated class-key base specifiers (#702, extended by #725)

The [exact Goat fixture](../src/test/resources/fixtures/cpp/03/declarations/elaborated-object-declaration.cpp)
and [regression tests](../src/test/java/com/kniazkov/cpg/parser/cpp/CppElaboratedObjectDeclarationTest.java)
demonstrate the supported direct object declaration at translation-unit or
block scope: a written class/struct/union key, an unqualified identifier,
optional cv and direct pointer declarators. The named base retains an
optional `elaboratedClassKey` property, exact type spelling and the actual
identifier token fragment; old unmarked declaration JSON is unchanged.
The matching class/struct family or union uses the already-proved visible
occurrence and its canonical #701 type. A mismatch such as the written
union key for a proved class produces `type.conflictingElaboratedClassKey`
on the actual identifier, with name, written key and visible key parameters.
It has no proved type or name-reference target, while the following
independent declarations are retained.

This original subset did not introduce new class names implicitly. The
separate #732 producer below handles the proved absent case; absence of
a class type alone is not evidence of ill-formedness. The separate
unqualified lookup proof in #725 now skips actual non-type declarations,
but never a proved typedef or an unresolved possible type. The original [§7.1.5.3/1 negative](../specifications/cpp/03/tests/7.1.5.3-1/t_7_1_5_3_1_001.fail.cpp)
still rejects the standalone enum and [§7.1.5.3/3 negative](../specifications/cpp/03/tests/7.1.5.3-3/t_7_1_5_3_3_001.fail.cpp)
retains the precise incompatible kind. The [unchanged positive Markdown declaration example](../src/test/resources/fixtures/cpp/03/declarations/elaborated-declaration-positive.cpp)
and [positive matching key example](../src/test/resources/fixtures/cpp/03/declarations/elaborated-kind-positive.cpp)
are independent tested sources; member-expression typing and assertion
execution are not inferred. #725 adds the direct containing-class member
`struct Node* next;` and the negative direct object form `enum Missing* p;`.
It retains the existing `elaboratedClassKey` property for the written enum
key without introducing enumeration identity. Other member/header/parameter/
function/type-id, qualified, friend, template, typedef and general enum
forms remain outside the narrow task; existing forbidden-header recovery
is unchanged.

### Global static anonymous union (#703)

The [exact Goat fixture](../src/test/resources/fixtures/cpp/03/declarations/static-anonymous-union.cpp)
preserves `static union { int x; };` as a standalone
`cpp.anonymousUnion` declaration, without a name or init-declarator.
The key and explicit storage are `union` and `STATIC`; the ordered
public data-member list retains the original ranges. The complete union
range includes its semicolon. An isolated member scope contains the
written members, not the surrounding scope. There is no synthetic
named type, layout, or injected member lookup. In particular a possible
injected name prevents an unproved binding to an earlier conflicting
name, while independent local names still resolve normally.

The following `extern union { int y; };` has a precise declaration-specifier
diagnostic on `extern`, and `int tail;` is retained. The same narrow
global form rejects `typedef`, `auto`, `register`, `mutable` and a bare
anonymous union. Local static and bare anonymous unions, declarated
anonymous types, more general member forms and actual member injection
remain outside this subset (#391); this is not a claim that all are
ill-formed C++03. The [positive witness](../src/test/resources/fixtures/cpp/03/declarations/static-anonymous-union-positive.cpp)
also demonstrates the written public label and independent local names.
Use `java -jar target/cpg-0.0.1.jar --language cpp03 <fixture> --json graph.json`
to inspect the exact syntax and analysis; the negative fixture returns
a diagnostic exit code.

### Named type and elaborated declaration acceptance (#704)

The original [Goat output fixture](../src/test/resources/fixtures/cpp/03/declarations/named-class-occurrences.cpp)
is tested without additional source. The forward `struct S;` and the
`class S` definition are separate written occurrences with exact ranges
and one canonical named-class type anchored at the former. The written
`union U` has an independent type identity and public member order;
the common computed CLASS shape does not encode union layout. The
[combined acceptance test](../src/test/java/com/kniazkov/cpg/parser/cpp/CppNamedTypesAcceptanceTest.java)
also reruns the forward/empty/damaged cases (§3.1/2, #342), the
visible-prefix, distinct translation-unit and four cv controls (§3.9.3/1,
#345), and the static anonymous union with precise wrong-storage recovery
and no injected names (§7.1.1/1, #341). Those three groups remain partial.

The two final statement groups check the actual source examples:

| Statement | Positive Markdown example | Original negative corpus input |
| --- | --- | --- |
| [§7.1.5.3/1](../specifications/cpp/03/statements/7.1.5.3-1.md) | [forward and definition](../src/test/resources/fixtures/cpp/03/declarations/elaborated-declaration-positive.cpp) | [sole enum E](../specifications/cpp/03/tests/7.1.5.3-1/t_7_1_5_3_1_001.fail.cpp) |
| [§7.1.5.3/3](../specifications/cpp/03/statements/7.1.5.3-3.md) | [matching class key](../src/test/resources/fixtures/cpp/03/declarations/elaborated-kind-positive.cpp) | [mismatching union key](../specifications/cpp/03/tests/7.1.5.3-3/t_7_1_5_3_3_001.fail.cpp) |

The positive fixtures are exactly the code blocks in the respective
statements. Both native C++03 compiler controls use the real standard
`cassert`. The graph checks the written forward/definition or key/name
range, lexical declaration and canonical object type; it does not claim
the example’s field accesses, assignment or assertions execute in the
analyzer. The isolated negative enum recovers at the keyword; the
wrong union key diagnoses the actual identifier and does not publish an
erroneous reference or type. The following `main` survives in both cases.
Both coverage groups are PARTIAL: member access (#392), general
elaborated name lookup and hidden-name introduction (#389, #390),
qualified members (#409), enumeration forms (#422, #424), friends
(#432, #434), and template specialization/instantiation (#550) remain
separate. More general completeness and layout, anonymous member
injection, and derived-class/member contexts remain deferred.

To inspect a fixture through the public CLI, use
`java -jar target/cpg-0.0.1.jar --language cpp03 <fixture> --json graph.json`.
The negative fixtures return a diagnostic exit status.

### Class completeness at a direct object definition (#710)

The [exact Goat output](../src/test/resources/fixtures/cpp/03/declarations/incomplete-class-object.cpp)
distinguishes a pointer to a forward-declared type, an ill-formed object
definition, and an object defined after the class body. All three use the
same canonical S type; the pointer has that exact element, and the
written names resolve to the corresponding visible occurrence. Only
`bad` receives `type.incompleteObjectDefinition` on its actual name with
the object and canonical class names as parameters. The error does not
erase the already-proved type or name facts, and the later definition
remains independently analyzable.

The [positive control](../src/test/resources/fixtures/cpp/03/declarations/incomplete-class-object-positive.cpp)
also covers an extern declaration, a typedef, pointers and references to
an incomplete class, and a cv-qualified object after completion.
An initialized extern declaration is a definition, not an exception.
Only a proved direct class object definition at TU or block scope is
checked; pointer/reference/typedef and mere declarations are not rejected.

Class completeness is three-valued at a specific occurrence. Only the
strict modern ordered prefix and the actual owning TU/scope can
establish a forward-only incomplete class or a complete prior definition.
The class name's declaration point is not the end of its body. Damaged,
conflicting, imported ambiguous and legacy uncertain prefixes stay
unknown, without a new diagnostic; a later body never validates an
earlier definition. Macro/include order follows the actual preprocessed
stream; if the name was generated, the diagnostic retains the real
invocation range rather than constructing a physical spelling.

The rule uses the existing declaration-typing analysis product. OFF
suppresses its diagnostic, not the known type or reference. Syntax,
lookup and other independent products do not acquire new prerequisites.
No new execution or layout facts are asserted. Recursive class array,
by-value function definitions, class member-specific completeness and
sizeof are handled in the subsequent tasks (#711–#714).

### Object-type categories and known-bound class arrays (#711)

The [exact Goat fixture](../src/test/resources/fixtures/cpp/03/declarations/incomplete-class-array.cpp)
uses one canonical class and array identity for an extern declaration,
an early ill-formed array definition, a typedef and a later valid
definition. Only the early actual definition is diagnosed. Known
dimensions and the exact leaf type are kept, and qualification belongs
to the actual element chain. The same rule works for a nested or alias
array, checking its class leaf at the actual definition.

The [positive control](../src/test/resources/fixtures/cpp/03/declarations/incomplete-class-array-positive.cpp)
covers external incomplete arrays, array typedefs, pointer and reference
forms and completion of the named element later in the source. A
pointer or reference is not an array layer to be traversed for an
object-definition completeness check. Unknown bounds keep the previous
omitted-bound diagnostics and limitations; no duplicate class-element
diagnostic is emitted and no bound or physical representation is guessed.
Imported missing, ambiguous or cyclic type relations are not proof.

`ComputedType.isObjectType()` is derived from the kind, not a serialized
property: function, reference and void types are not object types;
the other modeled types are, including an incomplete class or array.
A direct named void object declaration or definition has
`type.invalidObjectType` at its actual name (also for typedef aliases
and extern declarations), but its known type remains. A void typedef,
void pointer, void function result or sole void parameter is not this
invalid object declaration.

This adds no analysis prerequisites or execution/layout facts. Unknown
bound reconciliation and captured alias identity remain as before (#387),
and function definition completeness and sizeof are handled separately
(#712–#713).

### Complete class types in a written function definition (#712)

The [original Goat example](../src/test/resources/fixtures/cpp/03/functions/incomplete-class-function.cpp)
distinguishes the valid incomplete-class prototype `S f(S);`, the invalid
definition `S bad(S s) { return s; }` and a valid definition after the
class body. The result and parameter diagnostics
`type.invalidFunctionResult` and `type.invalidFunctionParameter` identify
the actual written type identifier with reason `INCOMPLETE_CLASS`.
The parameter retains its written canonical type and lexical reference.
A proven-invalid function is marked independently of diagnostic level:
it has no computed result/signature or call target, and is not linked
to a call's argument or return data flow. A valid visible prototype
does not prove a later function's body.

The [positive control](../src/test/resources/fixtures/cpp/03/functions/incomplete-class-function-positive.cpp)
includes pointers, references (without general reference binding),
array-parameter adjustment and a static self-member definition. Only the
actual immediate named class's member-specification exception is proved,
using the same canonical class anchor, complete written enclosing body
and exact ordered scope. An unrelated incomplete class is still incomplete
there. Ordinary data members are not covered by this exception query.
Nested/qualified declarations, damaged or imported unknown prefixes and
general class-member typing remain conservative; no complete object,
layout or execution is inferred by this check.

### Class completeness at a sizeof operand (#713)

The [exact Goat fixture](../src/test/resources/fixtures/cpp/03/declarators/incomplete-class-sizeof.cpp)
uses `sizeof(S)` and `sizeof(s)` before the actual definition of `S`:
both receive `type.invalidSizeof` with reason `INCOMPLETE_CLASS` on the
written operand. The external object's declaration remains valid and has
a canonical class type. After the definition, `sizeof(S)` obtains only
the target `size_t` type (unsigned long on LP64, unsigned int on ILP32).
No integer value, alignment or class layout is inferred. `sizeof(S*)`
still uses the known size of the pointer.

The [positive control](../src/test/resources/fixtures/cpp/03/declarators/incomplete-class-sizeof-positive.cpp)
shows the same external object after completion, a grouped variable,
known-bound nested arrays, aliases and cv-qualified class operands.
The exact named type-id or variable occurrence must resolve to its
actual lexical target and agree with the committed class/array-element
identity and visible class prefix at the use. Missing, contradictory
or historical imported facts and unselected syntax alternatives do not
prove completeness. A custom data model has no established size_t and
does not acquire new facts here. Unproved general class expressions
(including calls, dereferences and member expressions) retain the
existing conservative boundary.

Existing unknown array-bound and void errors remain distinct. The
operand is unevaluated: the check does not publish operand CALLS or
new CFG/DFG execution facts. This is shared by expression typing and
constant analysis, and does not add analysis prerequisites or numeric
class-size computations.

### Corpus acceptance of completeness and object types (#386, #714)

The [original Goat input](../src/test/resources/fixtures/cpp/03/declarations/incomplete-class-object.cpp)
keeps the same canonical class type at its forward declaration and later
definition. Only the early actual object definition `bad` is diagnosed;
the pointer and later object definition remain valid. The #710–#713
fixtures above and their separate tests check extern declarations,
same-named types in different translation units, known/unknown array
bounds, function declaration versus body, and sizeof at the actual use.
All these witnesses preserve the written syntax, type links and
diagnostic positions after JSON serialization.

| Statement | Exact corpus programs and separate witnesses | Observed result |
| --- | --- | --- |
| [3.1/6](../specifications/cpp/03/statements/3.1-6.md) | [Original negative](../specifications/cpp/03/tests/3.1-6/t_3_1_6_002.fail.cpp), [original positive](../specifications/cpp/03/tests/3.1-6/t_3_1_6_001.cpp), separately [literal T1](../src/test/resources/fixtures/cpp/03/declarations/incomplete-object-markdown-t1.cpp) and [literal T2](../src/test/resources/fixtures/cpp/03/declarations/incomplete-object-markdown-t2.cpp) from the Markdown table | Early object diagnostic with exact name, later object canonical type; original positive field accesses remain untyped (existing receiver/DFG facts retained), no computed conditional return value. |
| [3.9/6](../specifications/cpp/03/statements/3.9-6.md) | [Original pointer example](../specifications/cpp/03/tests/3.9-6/t_3_9_6_001.cpp), [original negative](../specifications/cpp/03/tests/3.9-6/t_3_9_6_002.fail.cpp), separately [minimal pointer](../src/test/resources/fixtures/cpp/03/declarations/incomplete-types-pointer-witness.cpp) and [minimal object](../src/test/resources/fixtures/cpp/03/declarations/incomplete-types-object-witness.cpp) witnesses for the descriptive Markdown vectors | Original pointer type and integer zero retained; no null-pointer conversion is invented, and the original `(void)p;` retains its existing syntax recovery. Minimal pointer declaration is clean; the incomplete object is diagnosed. |
| [3.9/9](../specifications/cpp/03/statements/3.9-9.md) | [Original cassert example](../specifications/cpp/03/tests/3.9-9/t_3_9_9_001.cpp), separately [type-spelling aliases](../src/test/resources/fixtures/cpp/03/declarations/object-category-type-vectors.cpp) for T1/T2/T3 and [modeled categories](../src/test/resources/fixtures/cpp/03/declarations/object-category-modeled-witness.cpp) | Integer/qualified pointer/array and incomplete named class are object types; reference, function and void are not. The original pointer's cv conversion and dereference type are proved. |

The original corpus programs are not modified. The test of the cassert
program supplies only a declaration stub `void assert(bool);` under the
original include, and checks the resulting call to that declaration
without a body or asserted runtime result. Independent GCC and Clang
checks use the original standard header and run the positive original
programs. Native execution is not a CPG execution claim.

The three groups remain PARTIAL (4, 6 and 4 passing analyzer tests).
The missing entries retain field access and write-target legality
(#392, #445), cast and null-pointer conversion (#443, #465), unknown-bound
completion and unsupported class contexts (#387, #393, #409, #492),
member-pointer/enum types (#412, #424), reference binding/storage
(#448, #454), and target representation limits (#514). Class numeric
sizeof, general class layout and actual assertion execution are not
claimed. The test witnesses do not broaden the implemented production
rules.

### Distinct class completion and array-bound completion (#387)

```cpp
struct S; extern S data[2]; struct S { int v; }; extern int a[]; int a[3];
typedef int A[]; A* p; extern A arr; int arr[3]; A* q;
typedef int UNKA[]; UNKA invalid;
```

The exact [Goat fixture](../src/test/resources/fixtures/cpp/03/declarations/array-completion.cpp)
and [capture fixture](../src/test/resources/fixtures/cpp/03/declarations/array-alias-capture.cpp)
use the public CPP03 Parser or CLI JSON/SVG. The canonical class
TYPE_DECLARATION is the same forward anchor before and after the body.
Known-bound arrays retain their element and identity; their class
completeness is proved at each actual use. The two written object
declarations for a or arr retain distinct array types (unknown and
known bound), and the same entity with its actual known member type.
A and the pointers p and q still capture the original incomplete array.

The exact original [3.9/7 T2](../specifications/cpp/03/tests/3.9-7/t_3_9_7_002.fail.cpp)
is a bare object definition through typedef, not a pointer declaration.
It now reports `type.incompleteArrayDefinition [arr]` on the actual name,
preserving the written HAS_TYPE and alias REFERS_TO even if diagnostics
are disabled. A direct written [] retains its original array-suffix
diagnostic. Only an actual modern, visible, same-unit typedef chain and
an isolated ordinary definition without initializer prove this alias
diagnostic. Extern declarations, pointer captures and initializer
cases are not diagnosed by this rule; inferred initializer bounds
and inherited omitted-bound definitions remain separate.

The [CV witness](../src/test/resources/fixtures/cpp/03/declarations/class-array-cv-completion.cpp)
checks four class, known-bound array and unknown-bound array variants
and captured pointers before/after the actual class body. Complete
class operands yield size_t type only in the supported profiles; no
numeric class layout/alignment or evaluation is inferred. Unknown
array bounds remain unknown. The original T1 has two written xp
declarations sharing a pointer type, not a proved common entity or
repeated-use lookup. Existing CFG/DFG syntax facts are preserved,
without deriving its assignment or returned conditional. Native GCC
and Clang execute T1 and the separate
[CV representation witness](../src/test/resources/fixtures/cpp/03/declarations/class-array-cv-native.cpp);
that observation is not CPG execution or layout proof. The corpus
3.9/7 and existing 3.9.3/1 groups remain PARTIAL.

### The injected class name in its own scope (#388)

```cpp
struct Node { Node *next; int value; };
struct N; N* early;
struct N { N* next; N(){ N*x; {int N=1,x=2; N*x;} } };
N* late;
```

The exact [Goat fixture](../src/test/resources/fixtures/cpp/03/declarations/injected-class-name.cpp)
and [constructor witness](../src/test/resources/fixtures/cpp/03/declarations/injected-class-constructor.cpp)
can be analyzed with the public CPP03 Parser and CLI JSON/SVG.
A supported direct named definition opens its actual body scope. The
injected class name is available at an actual member use after the
opening brace, independently of the enclosing ordinary name bucket.
The constructor name does not hide this type category; an actual
nearer local or member binding still controls lookup. Syntax ambiguity
resolution and semantic name proof independently validate the current
class prefix. An explicit class-key lookup is not extended by this rule.

The derived `ClassNameIndex.injectedClassName(graph, scope, use)` proof
validates the actual scope/parent/source order and class definition.
REFERS_TO points to the written body declaration; TYPE_DECLARATION
preserves the earliest compatible class anchor. No duplicate DECLARES
or syntax child is introduced; recursive pointers reach this single
type by graph edges, including after JSON readback. A damaged or
unproved direct class scope does not establish an injected name.

The [negative own-field witness](../src/test/resources/fixtures/cpp/03/declarations/injected-class-own-field.cpp)
reports `type.incompleteObjectDefinition [name, S]` on the actual
own non-static by-value field, including a known-bound array of the
same class or its alias. Pointer, reference, static declaration and
typedef retain their types. This is not a general completeness check
for unrelated members, and does not establish class layout.

The exact originals [3.3.1/6](../specifications/cpp/03/tests/3.3.1-6/t_3_3_1_6_001.cpp)
and [3.4/3](../specifications/cpp/03/tests/3.4-3/t_3_4_3_001.cpp)
are validated separately: native compiler execution with real cassert
and CPG with a declaration-only stub. CPG proves the written recursive
pointer types and actual injected name, but not the external object
member access, assignment target or execution of assertions. Both
groups remain PARTIAL.

### Explicit local named class declarations (#730)

```cpp
void f() {
    struct Local;
    Local *p;
    struct Local { int value; };
    Local x;
}
```

The direct block grammar retains the two actual written class occurrences in
`Block.statements()`, including their terminating semicolons and distinct
ranges. The first occurrence is the canonical `TYPE_DECLARATION` for the
class type; the later definition uses that same type. The lexical reference
of `p` reaches the forward declaration, and that of `x` reaches the actual
definition. Completeness is checked at the use, not inferred from a future
body. The block scope owns the names; the definition's member scope is its
child. Same-name sibling blocks/functions and translation units do not share
type identity. A real local class declaration is nonexecuting; it does not
produce a fictitious CFG or DFG occurrence.

This narrow grammar accepts a directly written standalone class/struct/union
forward declaration or simple data-member body followed by its semicolon.
It does not add local callable/member layout, nested or qualified class
declarations, headers, or class-specifiers followed by object declarations.
The B1 grammar itself does not introduce an absent elaborated type; that
registration is defined separately in #732 below. The existing translation-unit and legacy wire paths are
unchanged; local imported identities require a complete modern ordered scope
and actual written occurrence. Native compiler checks are independent of
CPG execution. Inspect a source with
`java -jar target/cpg-0.0.1.jar --language cpp03 input.cpp --json graph.json`.

### Verified written class occurrence anchors (#731)

A prepared graph can attach the class declaration role to the existing
`Declaration.typeIdentifier()` token of a direct ordinary elaborated object
declaration in a translation unit or block. The token remains the only
written syntax child. Its owner has one `DECLARES` edge to it, and the existing
graph properties `declarationKind=TYPE_DECLARATION` and
`declarationOrder=tokenOrdinal+1` record the declaration point. These are raw
claims, not proof by themselves. The independent prefix replay described in
[lookup](cpp03-lookup.md) verifies them before class typing.

A verified token may be the canonical `TYPE_DECLARATION` anchor of a class
type; the later actual compatible `CppClass` body retains its own syntax and
shares that identity. An introducing token has no self `REFERS_TO`. It has
no invented forward statement, class body, layout or execution. The visible
body is still needed for completeness at a use. The #731 anchor contract was implemented independently of the producer
introduced in #732. Syntax-category ambiguity remains separate (#733).

### Introducing an actual elaborated class name (#732)

```cpp
struct T;
void f() {
    struct T *p;
    struct Local *q, *r;
    struct Local *later;
    struct Local { int v; };
    Local object;
}
```

The actual `Local` token in the shared declaration of `q` and `r` is
registered once in the block scope after the exact elaborated lookup
returns `ABSENT`. Its exclusive declaration boundary is the written
token ordinal plus one. The same token is the canonical class anchor;
its own base is typed directly, not via a self-reference. The next
elaborated object refers to the actual introduced token, while the object
after the actual compatible body refers to that body and uses the same
canonical type. The external `T` continues to refer to the existing
forward declaration. An earlier occurrence or another scope cannot
see the new name. A later conflicting explicit key is diagnosed at its
actual written name; no synthetic forward statement or duplicated syntax
is created. A by-value object before completion remains incomplete.

The producer accepts only direct ordinary elaborated object groups of
class/struct/union in a translation unit or block with exact modern scope,
order and no recovery. An existing type, typedef, incompatible key or
unknown proof cannot introduce a new class. The producer does not itself
classify an ambiguous `Local *p;`; see the separate #733 category proof.
The public declarations product now includes this real registration,
without adding prerequisites to previously independent analysis products.

### Actual declaration alternative after introduction (#733)

The actual `int Local; void f(){ struct Local *q; Local *r; }` example
has a nearer verified class introduction in the block. Before semantic
analysis the [category proof](cpp03-lookup.md) chooses the existing
declaration branch for `Local *r;`, not the multiplication of the
outer value. The written `q` and `r` are distinct actual objects of
one canonical pointer type; the type-name reference of `r` reaches
the actual introducing token in `q`'s declaration. CFG sequences the
actual objects without executing the discarded expression branch.
The earlier/outside uses and foreign units cannot see this introduction.

### Elaborated class specifier coverage boundary (#728)

Direct translation-unit function headers may introduce a class at the actual
written return or parameter type identifier. For example:

```cpp
class A* h(A*, class B* p, B* other) {
    A* a;
    B* b;
    return 0;
}
A* after;
B* later;
struct A {};
struct B {};
```

The written return `A` and named parameter base `B` are the respective
translation-unit class anchors; the later unnamed/named slots, body
declarations and later translation-unit uses use the same canonical pointer
types. Actual compatible definitions complete those identities. An earlier
slot cannot see a later introduction. These are the narrow direct-header
proofs of #743/#746/#747/#740 and category proof of #741 (see
[functions](cpp03-functions.md) and [lookup](cpp03-lookup.md)); they do not
implement general prototype, namespace, member or dependent lookup. Neither
a proved wrong key nor a typedef-name introduces another class. An unknown
prefix cannot produce a new class name or a guessed syntax choice.

Coverage for C++03 §3.3.1/5, §3.4.4/2 and §7.1.5.3/2 is **PARTIAL**.
The original corpus file `tests/3.3.1-5/t_3_3_1_5_001.cpp` is retained
verbatim: the public graph recovers at `namespace geom` and `(void)p;`.
Its actual `Shape` reference is proved, but the original `Local` and `Temp`
introductions and assertion execution are not. Separate direct block and
header witnesses prove only their own source. The exact Node original
(`tests/3.4.4-2/t_3_4_4_2_001.cpp`) and separate positive Markdown S from
`statements/7.1.5.3-2.md` prove canonical class/object (and Node pointer)
identity, not member-access typing, assignment or assertion execution.
The original negative `enum Missing` and `struct I` (where `I` is a typedef)
have diagnostics on the written names and no invented class identity.
Other enum, named namespace, nested/member, qualified, friend and template
contexts remain unproved. Native C++03 checks use the real `<cassert>`
header and execute the real positive examples independently; the CPG
fixtures use a declaration-only in-memory header. Native success does not
claim CPG execution or coverage of the unsupported operations.
