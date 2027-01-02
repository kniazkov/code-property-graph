# C++03 named types, completeness and member visibility

See also [declarations](cpp03-declarations.md) and [name lookup](cpp03-lookup.md)
for the existing class and elaborated-name contracts.

## Repeated ordinary typedef in a class scope (#761)

```cpp
struct S { typedef int I; typedef int I; I a; };
typedef int T; typedef int T; T b;
```

Both written `I` declarations remain actual typedef occurrences in the
scope of `S`. Repeating an ordinary typedef in that class scope is
invalid even when the two computed types agree. The diagnostic
`scope.classTypedefRedeclaration` attaches to the later actual
identifier (not the whole declaration or a guessed type conflict).
An incompatible repeated type receives the same class-scope diagnostic.
The earlier and later alias types are preserved where independently
proved; the ambiguous `I a` remains conservatively unresolved.

The proof requires the actual direct member declaration list, modern
exclusive declaration boundaries agreeing with its structural order,
the verified lexical class scope and a real written identifier.
An ordinary grouped declarator can contribute its single written name
only when its actual grouping nodes agree with the written opening
and closing tokens. Macro-generated spelling, recovery, missing or
contradictory order/owner evidence does not prove a redeclaration.

Outside class scope, the established equal-type typedef repetition
remains legal; `b` uses the existing canonical `T`. Other distinct
or sibling-scope aliases are unchanged. The existing declaration pass
emits the new diagnostic, so syntax-only, CFG-only, scopes-only and
diagnostics-only products do not request that pass solely for this
finding. Diagnostic level OFF suppresses it.

Run `java -jar target/cpg-0.0.1.jar --language cpp03 input.cpp --json graph.json`
to inspect the written occurrences and diagnostic. The example is
ill-formed in native C++03 because of the repeated `I`. This narrow task
does not implement the same-name class/typedef exception, unnamed
class-specifiers, elaborated typedef introduction from members,
or general qualified/member lookup; those are separate parts of #391
and later tasks.

## Written unnamed class-specifier as a declaration base (#762)

```cpp
typedef struct { int value; } Box;
const struct { int n; } x;
static union { int q; } u;
```

The parser retains an actual `cpp.anonymousClassSpecifier` child of
each `Declaration`, covering the written class-key and complete body.
Its ordered data declarations and access labels remain real syntax.
The declaration owns its actual declarator list and terminating
semicolon. Neither the class-specifier nor its declaration has a
fabricated class name, type-name property or name identifier.
`Declaration.namedType()` is absent, and the historical
`typeName()` accessor is null only for this new anonymous alternative.
The written base spelling, cv and storage/typedef specifiers remain
separate facts; existing named declarations and older JSON keep their
previous shape.

The supported direct translation-unit, block and class-member forms
retain independent real body scopes. The written field gets its own
declaration and an independently supported field type. The actual outer
declarator remains an ordinary declaration occurrence. The class type
identity is attached to the actual unnamed specifier as described below;
no synthetic class declaration or spelling-based identity is created.
The fields of `static union { int q; } u;` are not injected into
the enclosing scope by this representation.

The exact example is a syntax witness: native GCC and Clang C++03 both
reject the uninitialized const object `x`. Separate valid controls
include `extern const struct { int n; } x;`,
`const struct { int n; } *p;`, and
`typedef struct { int n; } *P, Box, Other;`. No const-object
initialization, layout or member access is inferred from the syntax.
Combining a fundamental base and an unnamed class-specifier, e.g.
`int struct { int n; } v;`, is rejected at the conflicting base token
without publishing either the rejected class or its declarator; a
following complete declaration is retained. Existing standalone static
anonymous-union recognition and its storage diagnostics are unchanged.
Function-return type definitions, unsupported methods, constructors,
base lists, and wider contexts are not enabled by this grammar.

Inspect the actual syntax using
`java -jar target/cpg-0.0.1.jar --language cpp03 input.cpp --json graph.json`.
## Canonical unnamed class identity and the linkage-only typedef (#763)

```cpp
typedef struct { int value; } Box;
struct Holder { typedef Box Item; Item field; };
```

The actual `CppAnonymousClassSpecifier` is the unique class anchor
(`CLASS` → `TYPE_DECLARATION` → actual specifier). Its unqualified
computed type is shared by `Box`, `Item`, and `field`; the written
`Item` base still refers to the actual `Box` alias, and the written
field base to the actual `Item`. Both member declarations are in
`Holder`'s real scope. No `NAME`, `TYPE_NAME`, synthetic identifier
or name declaration is attached to the anonymous class.

For `typedef struct{} *P, Box, Other;`, the pointer alias `P` refers
to the pointer type with the actual unnamed class as its element.
`Box` and `Other` share the unqualified class type. The independently
checked `LINKAGE_TYPEDEF` edge from the actual specifier to the real
`Box` declarator denotes the first eligible typedef name for linkage
purposes only. It neither renames the syntax nor creates an ordinary
class lookup entry. Array and reference aliases are not direct class
aliases either; pointer-only and cv-only groups have no linkage claim.
Actual written grouping retains its point after the name without a
suffix; a suffix retains its own actual declaration boundary.

The type pass requires matching actual owner, body scope, physical or
retained source range, written specifier sequence, declarator shape,
role and modern order. Missing, contradictory, macro-hidden or
ambiguous evidence does not create a new claim. The graph accessors
`anonymousClassType` and `linkageTypedef` validate the committed
canonical type and exact linkage association independently on readback;
metadata-only readback cannot authenticate missing original source
bytes. Non-typing selections have neither product. Distinct anonymous
bodies in different scopes or translation units remain distinct even
when subsequent typedef names have equal spelling. No ABI or cross-unit
linkage identity is inferred. `struct Box* bad;` is still an invalid
elaborated typedef name, not a named class introduction.

The example and separate pointer-first, cv/storage, grouped, array and
reference controls pass native GCC and Clang C++03 syntax checks, and
the native Box/Holder field example executes successfully. These are
independent native observations, not claims of CPG member execution,
layout, qualified lookup, or named inline class semantics.

## Written named inline class-specifiers

`struct S { typedef struct A {} A; };` retains the actual named `A`
class definition as the `classSpecifier` child of the declaration,
separate from its written typedef declarator `A`. The definition spans
only `struct A {}`; the containing declaration owns the semicolon.
The direct translation-unit and block cases, such as
`struct C { int x; } object;`, use that same syntax role. Anonymous
class-specifiers retain their existing wire representation and the
standalone class and anonymous-union paths are unchanged.

The supported inline body is deliberately restricted to direct ordinary
data members and access labels. The actual member scope and supported
field declarations are represented, as are the containing declarators.
Named inline definitions themselves publish no class declaration identity,
canonical type, linkage association or type for the containing object or
alias at this stage. Pending actual names conservatively block conflicting
ordinary, elaborated or call lookup after their written position, including
in the actual class body; no private syntax choice is treated as a binding.
An independently proved earlier or closer name retains its ordinary path.
Incomplete, contradictory or macro-obscured order cannot establish absence.
This is not support for qualified, inherited, nested or template lookup,
constructors, methods, or general class definitions in callable headers.
The separately recognized anonymous cases above keep their existing
semantic support. Named inline identity and the distinct member elaborated
typedef introduction are subsequent work.

## Written member elaborated typedefs (deferred nonlocal introduction)

The direct standalone class example
`struct S { typedef struct A {} A; typedef struct B B; }; int tail;`
now retains both actual member declarations. The `B` base has its written
`Identifier`, a separate actual `B` typedef declarator, and the optional
`memberElaboratedTypedefKey` on that declaration. This is distinct from
the earlier elaborated object key; it creates neither a class occurrence
nor a type or reference for the marked base/alias. The existing `S` and
`tail` facts and the preceding named inline `A` syntax are preserved.
The supported form is a single direct unqualified class/struct/union typedef
in a standalone class directly in a translation unit or block, including the
checked written cv qualifiers, without a grouped, pointer, function, array,
initialized or multiple declarator, or an enum/qualified/header form.

`struct S { typedef struct B B; }; B* p;` is accepted by both native C++03
compilers. With a different alias (`typedef struct B Alias;`), the independent
native controls confirm that `B` is visible in the enclosing scope, while
`S::Alias` is the member name and `S::B` is not. The equivalent direct local
class can introduce `B` in its surrounding block. CPG does not yet establish
that introduction. It conservatively withholds later relevant name lookup,
elaborated registration, callable fallback and syntax category in the actual
nearest enclosing translation unit/block; the alias category is pending in
its actual class. Earlier independently proved uses, unrelated names, and
closer/sibling scopes keep their original path. Even an earlier known `B`
retains its existing identity while the later relevant fallback can be
withheld until the marked base is proved. A new class or alias type, qualified
lookup, repeated elaborated typedef diagnosis, and the later introduction
producer are not inferred.

Contradictory order, omitted/forged graph claims, or a macro-obscured written
name cannot turn this marker into authority. Metadata-only readback verifies
the stored role, order and spelling but cannot authenticate absent source
bytes. The native conflicting `B*n` redeclaration and wrong-key cases are
negative controls, not valid programs or newly diagnosed CPG behavior.

## Independently verified imported named inline occurrences

For the actual input
`struct F; F* pre; typedef struct F {} Alias; F* post; struct Holder { typedef struct A {} Item; };`
the independent imported-occurrence step initially published only deferred
inline syntax in the ordinary parser. In a controlled prepared graph, adding the
real class child's declaration edge in its actual enclosing scope, its
`TYPE_DEFINITION` kind and actual written name-end offset permits independent
verification of that occurrence. No `HAS_TYPE` is required for the proof.
The existing earlier forward remains the canonical type anchor; `pre` refers
to the forward and `post` to the actual inline body. A real previously
introduced elaborated identifier can likewise remain the earlier anchor.
The name's declaration boundary is not the body's completion boundary:
completeness is established only after the actual closing brace; the existing
injected-name rule still admits a pointer to the own class inside the body
and diagnoses a by-value self field as incomplete.

The actual written key/name, explicit owner and body scope, stored specifier
and body/field/declarator geometry, modern token order, and committed claim
must agree. Only direct translation-unit, block, or direct member occurrences
in an actual standalone class can qualify. Class and struct keys are compatible,
not union; a duplicate body or incompatible prefix cannot prove an identity.
Omitted, foreign, contradictory, macro-hidden and recovery claims remain
pending, not guessed. Readback proves only what its retained syntax and
metadata establish, and cannot authenticate absent original source bytes.
The independently verified direct member classes in separate owners, and
classes in separate blocks or translation units, retain distinct type identities.
The explicit member-class inventory is separate from the existing unqualified
elaborated introduction producer. No broader member/qualified lookup is added.

That independent import step intentionally did not publish normal parser inline claims, types
for the containing alias/object declarators, or a private syntax-category
choice. Same-name typedef/value conflicts stay pending. The public producer below now
publishes actual eligible claims and their declared types; the separate alias
exception, local ambiguity and member elaborated typedef introduction are
still deferred. Native GCC/Clang C++03 accept the original example and
separate compatible, local and member cases; their conflicting key, duplicate,
and incomplete object controls are independent negative observations, not a
claim that the ordinary parser already supports those semantics.

## Public named inline definitions and ordinary typedef names

For the exact input
`struct F; F* pre; typedef struct F {} Alias; F* post; Alias value; struct Holder { typedef struct A {} Item; Item field; };`
the public declaration pipeline publishes the verified actual inline child
after ordinary declarations and before the existing elaborated producer.
The first written `F` forward is the canonical class anchor, the `pre` and
`post` pointer types are identical, while their written type references point
to the forward and actual body respectively. `Alias` and `value` share that
class type. The member `Item` and `field` share a different class type anchored
at the actual `A` child within `Holder`. A separately proved earlier elaborated
identifier may also be the canonical anchor. Completeness remains bounded
by the real closing brace, not the earlier name boundary.

Only an actual committed inline definition can discharge its pending class
name, and the containing alias additionally needs its independently proved
ordinary declarator, owner, role, and order. Typing uses the existing canonical
class prefix and existing qualifier/modifier handling, not a synthetic type
name. A conflicting union key or repeated body is diagnosed at the later
actual name; the invalid canonical type is withheld. A written use can still
refer to the independently proved lexical alias declaration without acquiring
a class type. Ordinary unrelated
declarations and earlier valid uses retain their facts.

At the public-producer step, the private syntax-category classifier had no inline
producer: an ambiguous local `Alias* next;` remained unresolved, while an unambiguous
declared use could be typed. The separate category step below handles that ambiguity. Same-name typedef/value combinations, the member
elaborated typedef introduction, macro-hidden or recovery syntax, and broader
qualified/member lookup are not enabled. Selected products and readback use
the same independent proof; no unrequested type, reference, or private
syntax fact is published.

## Local inline class and distinct typedef syntax category

For `void f(){ typedef struct F {} Alias; F* p; Alias* q; } int tail;`,
the syntax-only product still preserves both written statement alternatives.
In a public analysis selection, a direct local definition may now supply the
type category of a following direct block statement. Both shared leading
tokens, their actual spans and token order, the enclosing block sequence and
nearest lexical scope must agree. The actual earlier local class and its
distinct ordinary alias must independently satisfy the inline occurrence and
declarator proof. A compatible earlier forward or elaborated declaration can
remain the same canonical identity.

The category pass uses a separate private scope/declaration snapshot, with
only actual local inline claims eligible for the new proof. It does not type
a speculative token, publish a declaration or reference, or alter the legacy
elaborated/header/mixed category paths. After selecting the original written
declaration alternative, the parser rebuilds from the preliminary syntax,
not from the private graph. Public references and types are produced by the
existing declaration and name/type passes: `p` uses the actual `F` body,
`q` uses the actual `Alias` declaration, both have the same pointer type
to the same class; their actual CFG is independent of private facts.
Selecting CFG alone commits the syntax without exposing private scope,
declaration, reference or type facts.

Before-site, sibling/foreign, member or translation-unit inline category,
same-name typedef, same-scope class/value collision, inconsistent prefix,
recovery and unproved cases remain conservative. An independently known
closer value keeps its existing expression category. An actual preprocessing
expansion overlapping the written class/alias site, relevant prefix or
choice vetoes the new proof, even if the expansion reproduces the same
spelling; unrelated expansions do not suppress it. The earlier public
identity contract, qualified/member lookup, and deferred member elaborated
typedef introduction are unchanged.

## Direct same-name inline class and typedef (#782)

```cpp
struct S { typedef struct A {} A; A field; };
typedef struct F {} F;
F value;
```

The class-specifier and its ordinary typedef are distinct actual tree
occurrences, even though their written names coincide. The direct
unqualified single typedef denotes precisely the actual class type; the
ordinary `field` and `value` type names refer to the actual aliases, while
each canonical computed type has one `TYPE_DECLARATION` anchor at its actual
class. The two declaring scopes are independent. With a compatible earlier
written forward, the class keeps that earlier canonical anchor; a use before
the alias can refer to the forward or the injected name at the actual
written class-id, and completion is proved only after the closing brace.

The independent actual owner, alias declaration role, source and logical
order, canonical class prefix and exact direct object/field lookup are all
required. The same proof is replayed on structurally valid JSON readback.
Selected products publish only their requested facts. No type name or alias
is manufactured in the graph.

This exception is limited to a direct translation-unit declaration or a
direct member of its actual class definition. Local, derived or cv-qualified
aliases, multiple declarators, unsupported qualified/member paths, malformed
or foreign claims and a preceding competing non-class declaration do not
establish this proof. The distinct-name local syntax choice above remains
unchanged. The direct translation-unit elaborated lookup after the same-name
alias is handled separately below (#783); differing-type collision diagnostics
are handled separately in #784, and the nested elaborated form is conservative. Native GCC and Clang
in C++03 mode independently accept the positive ordinary example.

## Direct translation-unit elaborated use after the same-name typedef (#783)

```cpp
typedef struct F {} F;
struct F *p;
F value;
struct S { typedef struct A {} A; struct A *q; };
int tail;
```

For the direct translation-unit declaration of `p`, a compatible written
class-key and actual name token can now refer to the proved class occurrence,
not the ordinary typedef. `value` continues to refer to the actual alias,
and both uses share the same class type, with the one previously established
`TYPE_DECLARATION` anchor. A compatible preceding class/struct forward (or
already verified introduced class-name occurrence) retains its canonical
anchor. The lexical reference still selects the latest visible actual class
occurrence. No new class or introduced identifier claim comes from this use.

The existing elaborated lookup must first verify its ordered actual scope
inventory and its prior-header and unresolved-name barriers. The shared
same-name proof separately establishes the actual single direct typedef,
its temporal prefix and canonical class identity. The elaborated consumer
also verifies the actual written unqualified key and name, its stored
specifier sequence and source range. The same structural checks apply
after JSON readback; original source bytes are checked only when available.
An independently proved mismatching union/enum key is invalid under the
existing class-key diagnostic, not a valid type. The ordinary alias-only
invalid elaborated spelling (for example `typedef struct {} Box; struct
Box* p;`) remains invalid.

The direct TU `F` example is accepted by GCC 14.2 and Clang 19.1 in C++03
mode. They disagree on the nested `A` example: GCC rejects it, Clang accepts
it. The current member grammar retains recovery there, including the
remaining `tail` declaration; this is not a claim of FULL coverage. Local,
qualified, member or function-header elaborated uses through this same-name
exception are not enabled. Macro-hidden spelling, unknown/malformed/foreign
claims, derived or different-type aliases and unproved canonical prefixes
remain conservative. Diagnostics for collisions between distinct types are
a separate task (#784).


## Unequal canonical class and ordinary typedef declarations (#784)

```cpp
struct F {};
typedef int F;
int tail;
```

```cpp
typedef int F;
struct F {};
int tail;
```

Both orders retain their actual class and typedef declarations, with their
distinct canonical computed types. The semantic error
`type.conflictingClassTypedef` is attached to the later declaration and its
physical range covers exactly the written identifier `F`, not the keyword,
base type or declarator operators. The subsequent declaration of `tail`
is still parsed and typed. A different actual class or a pointer type can
also provide a proved incompatible alias. The pass does not select a
conflicting ordinary name or merge identities.

The matching direct class/typedef type is not an error:
`typedef struct F {} F; F value;` still denotes its actual class through the
ordinary alias; the previously supported direct elaborated use also remains
unchanged. An equal repeated ordinary typedef outside class scope is still
allowed. The existing repeated typedef diagnostic in class scope remains,
as does the existing incompatible ordinary typedef diagnostic.

This diagnostic is limited to direct declarations of the same translation
unit, a fully proved actual scope inventory, a consistent ordered written
prefix and known canonical types. A recovered, unknown, foreign or
unproved imported occurrence supplies no new proof. A separate scope does
not conflict. The ordinary alias-only elaborated `struct Box` is still
invalid; the nested elaborated GCC/Clang divergence above remains separate.
No qualified/member lookup rules or coverage status change here. The two
orders and matching controls are independently checked with GCC and Clang
in C++03 syntax-only mode.


## Independent written member typedef site witness (#788, G1)

```cpp
struct S { typedef struct B B; B* field; };
B* outside;
struct B {};
```

An independent, read-only structural witness now identifies the actual
`B` base token and the separate written typedef declarator, their actual
declaration group and containing standalone class `S`. Its nearest outer
translation-unit or direct block scope is derived from the actual syntax
and verified scope path; the member alias belongs to the class scope.
The stored specifier/key/name sequence, the physical token range and
exclusive ordinal boundary, actual member and outer sibling positions,
and the owner claims must agree. Original source bytes and coordinates
are independently checked when available. Metadata-only JSON readback
verifies the retained positions and written spelling, not absent source
bytes. A missing, foreign, extra or contradictory claim, a malformed
marker or path, macro-obscured name, or unproved ordering yields no
witness. A structurally consistent prepared base claim does not itself
prove an introduction.

The witness is not connected to public declaration publication, lookup or
type computation. The existing pending-name barrier and every previous
public graph fact remain unchanged: no class declaration, type, merge,
self-reference or newly selected syntax is created by G1. Whether the
base is absent or already denotes a class, temporal replay, publication,
and alias/outer consumers are the separate subsequent G2–G4 contracts.
The native independent C++03 syntax-only controls accept `S::B` for the
same-name alias, but reject `struct S::B`; qualified CPG lookup is still
deferred to #398/#410.

## Independent member typedef temporal proof and replay (#789, G2)

```cpp
struct B;
struct S { typedef struct B B; B* field; };
B* outside;
struct B {};
```

The private witness now has an ordered-prefix proof. In the supported
translation-unit or direct block context, an earlier actual compatible
class declaration is the canonical `FOUND` anchor (the first written
occurrence, not the later definition). Class and struct keys are compatible;
a union key is distinct. A conflicting ordinary alias or class key is
`INVALID`; contradictory, incomplete or unsupported evidence is `UNKNOWN`.
`ABSENT` requires a verified empty type prefix along the actual supported
lexical path, including enclosing block/function/TU frames for a local
class. A structurally later declaration cannot become visible by importing
a different ordinal. A sibling block never supplies a local anchor.

The private imported replay authenticates only a complete, actual member
base claim after its own independent `ABSENT` proof. It considers actual
earlier marked sites even when their claims were omitted; an omitted or
unproved earlier potential introduction cannot justify a later claim.
A proved earlier imported occurrence can supply the canonical anchor to
another private proof, while a forged, partial, contradictory or
unrelated claim remains unaccepted. A prefix verdict about an existing
class is not an introduction verdict for a contradictory claim. Physical
ranges, modern boundaries and actual scope paths are checked separately
from the imported edge; metadata-only readback does not invent source
bytes. Unsupported earlier elaborated object/header or member lookup
remains conservative.

Neither the classifier nor the replay is wired into the public producer
or consumers. No new `DECLARES`, type, reference, diagnostic or syntax
fact is emitted, and the old pending barrier remains intact. Publication,
ordinary alias use, outer use and later completion are deferred to G3/G4.
Qualified native controls remain observations only: `S::B` is accepted,
`struct S::B` is rejected, and qualified CPG support is deferred to #398/#410.
