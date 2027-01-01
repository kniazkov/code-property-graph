# C++03 scopes, typedefs and parse selection

## Direct lexical scope ownership

The public parser records one `HAS_SCOPE` for each supported translation
unit, class, function, constructor, block or for-statement scope. Each
non-root scope points via exactly one `PARENT_SCOPE` to its structurally
enclosing scope; distinct translation units have distinct root scopes with
no parent, even when their written names coincide. `DECLARES` comes from
the scope that immediately owns the named entity. For example a function
name belongs to its enclosing scope; its parameters belong to its function
scope and the local declarations belong to the function body or nested
block. Parent scopes do not duplicate declarations from children.

Fixture: `src/test/resources/fixtures/cpp/03/lookup/block-scopes.cpp`

```cpp
int a; int f() { int a = 1; { int a = 2; log(a); } return a; }
```

The three written objects are distinct declarations. The call's argument
has `REFERS_TO` to the innermost object; the returned name refers to the
function-body declaration. Each computed scope has the same physical
source extent as its owner. The public Parser with `REFERS_TO` selected
constructs the necessary scopes and declarations, and full analysis does
as well; syntax-only retains the written occurrences without scope or
lookup edges. CLI:

```sh
java -jar target/cpg-0.0.1.jar --language cpp03 src/test/resources/fixtures/cpp/03/lookup/block-scopes.cpp --json scopes.json
```

The ordinary simple-name controls verify the visibility before and after
the declaration, hiding and restoration after the inner block, and a
sibling's local name remaining unresolved outside its scope. Missing
context never supplies a guessed candidate. A recovered invalid
declarator slot introduces no name; later valid entities and lookup
remain available. In incomplete contexts the unresolved occurrence remains
syntactically accessible rather than claiming a mandatory diagnostic.

This evidence covers direct ordinary lexical scopes, not the final
preprocessed-order lookup contract. Complete declarator boundaries and
lookup across includes/macros are #361, extended ordinary lookup and
stopping at the correct matching scope #362. Named namespaces and
template declarative regions are #395 and #550 respectively. Scope
ownership does not establish linkage or storage identity; those are
separate semantic results.

## Point of declaration in the translation stream

Ordinary object-name lookup and the positional filtering of named calls
compare the declaration's exclusive `DECLARATION_ORDER` with the use's
`TOKEN_ORDINAL` within the same translation unit. A later declaration is
not yet visible; an unknown position is not evidence that an outer name
is visible. Physical ranges and `DECLARATION_OFFSET` are retained for
source location. Historical nodes without either order fall back only
to a proven common physical source occurrence without macro ambiguity;
mixed order evidence or distinct include occurrences never use coincident
physical offsets as a substitute. Complete-class visibility is unchanged.
General named type and qualified lookup are separate tasks.

Fixture: `src/test/resources/fixtures/cpp/03/lookup/point-of-declaration.cpp`

```cpp
const int n = 3; int f() { int n[n]; return sizeof(n); }
```

The bound name precedes the full direct-declarator boundary and refers
to the outer constant. The later sizeof operand refers to the local
array occurrence. This establishes bindings, not the named constant bound
or sizeof value; the numeric proof belongs to #429. In
`int x = x;` in an inner block the initializer refers to the inner
declaration; this does not prove its indeterminate initial value.
Adjacent declarators each have their own boundary. Equal physical positions
in two headers or within one expanded macro invocation no longer merge
their ordering.

A discarded written argument of a malformed macro has no
`TOKEN_ORDINAL`: it never entered the successful translation stream.
The actual emitted macro-error placeholder now retains an optional
`RECOVERY_ORDINAL` on its ErrorExpression. This anchors ordinary name
lookup for recovered raw variables at the invocation, not their
execution or call resolution. The anchor round-trips and clones; a
historical error without it has no invented ordinal. Its diagnostics,
raw spelling, ranges and absence of runtime-flow edges remain intact.
The 48 established preprocessing assertions remain unchanged.

CLI uses the same source fixture:

```sh
java -jar target/cpg-0.0.1.jar --language cpp03 src/test/resources/fixtures/cpp/03/lookup/point-of-declaration.cpp --json point.json
```

## First matching scope and global visibility

Fixture: `src/test/resources/fixtures/cpp/03/lookup/global-visibility.cpp`

```cpp
int n; int f() { int x = n; int n = 4; return x + n; }
```

The first initializer's name refers to the global declaration, while the
return reads the separate local declarations. Moving `int n;` into a
header included before the function preserves its binding even when the
physical name offset in the header is greater than the offset at the use.
Including the same header after the function leaves the first use unresolved.
The root scope is the implicit global namespace of this translation unit;
no other unit's root or candidate is visible through it.

A matching inner typedef or an ambiguous same-name inner declaration
set prevents fallback to the outer value. A local non-callable name also
hides an outer function. A local `int n;` hides a global `int *n;` even
when dereferencing the local is invalid: the graph retains the local
`REFERS_TO`, emits `type.invalidDereference` at that dereference, and
subsequently resolves the outer pointer after leaving the block.
No guessed edge is supplied for an undeclared name or an incomplete
context. These checks use graph node identity and physical fragments before
and after JSON reconstruction, not the numbering of serialized nodes.

In the strict GCC 14.2.0 C++03 syntax control
(`g++ -std=c++03 -pedantic-errors -fsyntax-only FILE`), the positive
corpus inputs 3.3.5/3, 3.4.1/1 and 3.4.1/4 compile; the missing name
and global initializer before declaration fail. CPG does not yet diagnose
every unresolved name: a complete-context name error is #439. Global
type-name and other declarator lookup (#365, #368, #372, #375), function
candidate sets (#380), class contexts (#393), namespaces and using
(#395, #400) and inherited lookup (#417) remain separate. The CPG
corpus parser uses a minimal in-memory `cassert` declaration; the GCC
control uses the real header.

```sh
java -jar target/cpg-0.0.1.jar --language cpp03 src/test/resources/fixtures/cpp/03/lookup/global-visibility.cpp --json global.json
```

## Function parameter scopes

Fixture: `src/test/resources/fixtures/cpp/03/lookup/parameter-scope.cpp`

```cpp
int x; int f(int x); int g() { return x; } int f(int y) { return y; }
```

Each function occurrence owns its parameter declarations, independently of
other declarations of the same function. The prototype's parameter does
not enter the global scope, so `g` sees the global object, and the
definition's return sees its own `y`. A parameter without a name has a
type but introduces no declaration name. A preceding named parameter is
available in the next written parameter's bound expression, for example
`int f(int n, int a[sizeof(n)]);`; the prototype name never escapes.

The immediate outermost body must not redeclare a parameter. Duplicate
names within a single parameter list emit `scope.duplicateParameterName`;
an outermost-body declarator conflicting with a parameter emits
`scope.parameterRedeclaration`. Both are error-level semantic reports
anchored at the actual conflicting parameter/declarator span. Both
written declarations are preserved; a use of an illegally redeclared
name after the conflict gets no guessed `REFERS_TO`. Earlier unambiguous
parameter reads and unrelated names remain visible. A nested block,
in contrast, may legally shadow a parameter; the original parameter is
visible again after the nested block. Diagnostic OFF suppresses the
reports, not the conservative name resolution. Function definitions
and constructors use the same structural rule.

The public Parser and packaged CLI retain the scopes, exact ranges,
types, bindings and diagnostics across JSON:

```sh
java -jar target/cpg-0.0.1.jar --language cpp03 src/test/resources/fixtures/cpp/03/lookup/parameter-scope.cpp --json params.json
```

GCC 14.2.0 with `-std=c++03 -pedantic-errors -fsyntax-only` accepts the
positive corpus examples and rejects the outermost redeclaration and
escaped prototype-name examples. CPG retains the escaped name as
unresolved when context is incomplete; complete-context diagnostics are
#439. Function-try-block handlers (#431) and nested function declarator
parameter scopes (#372, #375) remain separate; no general parameter
adjustment or declaration/definition matching is inferred by this pass.

## Declaration conditions and controlled scopes

Fixture: `src/test/resources/fixtures/cpp/03/lookup/condition-scope.cpp`

```cpp
int f(int k) { if (int v = k) return v; else return v; }
```

An initialized declaration-condition is an explicit
`conditionDeclaration` child, not a fabricated expression. It has one
written declarator and initializer, with no trailing semicolon. The
ordinary expression-condition JSON and constructors remain supported.
`If.conditionExpression()` and `If.conditionDeclaration()` distinguish
the forms; the old `If.condition()` is expression-only. A `For` can
have either expression condition, declaration condition, or no condition.
The declaration and expression roles are mutually exclusive; builders
reject an invalid shape.

Both returns refer to the same condition declarator `v`, whose
initializer refers to `k`. After leaving the if the condition name is
not visible. In `for (int i=0; int v=i; ++i) { i; v; }`, both header
names are local to the for; the initializer of `v` refers to `i`,
and the step and body see their respective header names. A direct
unbraced controlled declaration has an implicit local scope. A nested
block may shadow a header name, but an outermost controlled body may
not redeclare it. Both if branches are checked. A for condition may
not redeclare a name of its initializer.

The error-level reports `scope.controlledRedeclaration` and
`scope.conditionRedeclaration` retain the actual conflicting
declarators and their source ranges rather than guessing a target.
The conservative lookup policy remains the same when diagnostics are
suppressed. Ordinary expression-condition control flow remains intact;
initialization and testing of a declaration-condition have not yet been
modeled as an executed CFG region. No fake branch, omitted-condition
infinite loop or reaching-definition result is produced for that region.
Syntactic declarations, computed types and lexical references remain
available.

```sh
java -jar target/cpg-0.0.1.jar --language cpp03 src/test/resources/fixtures/cpp/03/lookup/condition-scope.cpp --json condition.json
```

The positive corpus example and fixture pass GCC 14.2.0 strict C++03
syntax checking (`-std=c++03 -pedantic-errors -fsyntax-only`); the
corpus outermost-body redeclaration and repeated for-condition name fail.
This is scope evidence, not a claim of complete selection or iteration
semantics. While and switch condition scopes remain #585 and #586.
Type-dependent syntax such as `T *x = p` in a condition remains #369;
the current parser does not guess that an unknown identifier is a type.

### While declaration conditions

Fixture: `src/test/resources/fixtures/cpp/03/lookup/while-condition.cpp`

```cpp
int f(int k) { while (int v = k) { return v; } return 0; }
```

The `While` node has the same exclusive expression and initialized
declaration condition roles as the preceding selection statements. It
requires exactly one of them and a written body. In the fixture, the
initializer refers to parameter `k`, and the body returns the named
condition object `v`. The condition name is local to the while,
including an unbraced controlled statement. An outermost controlled
redeclaration yields `scope.controlledRedeclaration`; a nested block
may shadow the condition name, while the name is no longer visible
after the loop. An ordinary expression condition has no declaration
child. Invalid condition syntax retains its concrete diagnostic
location and parsing resumes at the following statements.

The scope graph does not imply a loop execution, repeated initialization,
or reaching definitions: while is a conservative CFG boundary for both
condition forms. The public Parser and CLI preserve the AST, scope and
type relations through JSON and Graphviz, e.g.

```sh
java -jar target/cpg-0.0.1.jar --language cpp03 src/test/resources/fixtures/cpp/03/lookup/while-condition.cpp --json while.json --svg while.svg
```

Strict C++03 GCC 14.2.0 and Clang 19.1.7 syntax controls cover the
positive fixture, legal nested shadow, direct-body redeclaration,
and missing initializer. The remaining coverage of selection and
iteration statement names is switch (#586) and named-type ambiguous
condition syntax (#369); this is not complete loop semantics.

### Switch declaration conditions and labels

Fixture: `src/test/resources/fixtures/cpp/03/lookup/switch-condition.cpp`

```cpp
int f(int k) { switch (int v = k) { case 1: return v; default: return 0; } }
```

A `Switch` has one required expression or initialized declaration
condition and a written body. `CaseLabel` retains its written
expression and substatement, and `DefaultLabel` retains its
substatement. These labels introduce no lexical scope; a chain of
labels stays transparent to the scope that owns the labeled statement.
Thus `v` is visible in the return in the case, with its initializer
referring to `k`. A declaration directly following a label in the
controlled outermost block may not redeclare the condition name.
The same rule applies to an unbraced labeled declaration. A labeled
nested block may legally shadow it separately. Ordinary declarations
under one case remain in the common block's lexical scope for later
cases; no jump legality is inferred. The switch name does not escape
the statement.

The parser tracks active switch bodies to reject labels outside any
switch with `syntax.labelOutsideSwitch`. A damaged header followed by
its adjacent balanced braced body is recovered together to avoid
spuriously treating that body's labels as independent outside-switch
errors. A missing colon or initializer identifies the actual offending
token, and later statements remain available. The AST is not a proof
of constant-expression validity, case uniqueness, legal jumps, break,
dispatch, fallthrough or switch execution. No fabricated CFG or DFG
is supplied. Case expression calls are not runtime `CALLS`; ordinary
call binding in the controlled body remains available.

```sh
java -jar target/cpg-0.0.1.jar --language cpp03 src/test/resources/fixtures/cpp/03/lookup/switch-condition.cpp --json switch.json --svg switch.svg
```

GCC 14.2.0 and Clang 19.1.7 strict C++03 syntax controls accept the
fixture, nested labeled blocks and a common-scope declaration across
labels. They reject a direct redeclaration (including unbraced and
chained-label forms), missing initializer, and a label outside switch.
The final remaining scope-group requirement is ambiguous named-type
declaration-condition syntax (#369).

## Typedef names in declaration bases

Fixture: `src/test/resources/fixtures/cpp/03/lookup/typedef-alias.cpp`

```cpp
typedef int I, *IP; I n; IP p;
```

A typedef group introduces each named declarator separately. The shared
base name of a later named-type declaration is retained as one optional
`typeIdentifier` child with the exact token fragment, canonical name and
preprocessed token ordinal, independently of the written type spelling.
Fundamental-type syntax and historical JSON without this child remain
valid. For example the `I` of `I n;` refers to the typedef declarator
`I`, and the `IP` of `IP p;` refers to the distinct pointer typedef;
their computed types are the same canonical int and pointer-to-int nodes
as the declarations, not new types.

Ordinary nearest-scope lookup stops at a matching scope even when the
name denotes an incompatible value or ambiguous declarations. A later
alias is not visible earlier in the translation stream. Include and
macro physical offsets do not replace translation order. An alias
declaration can bind even if its ultimate type is unknown; no guessed
`HAS_TYPE` is published in that case, for forward or cyclic aliases,
or for unknown declaration position. Each declaration-type analysis
uses an iterative memoized chain confined to its translation unit;
the target model and canonical type pool remain the already selected
ones. A simple alias for a visible class can likewise use its actual
declaration identity.

Existing cv rules are applied to the type named by an alias:
`typedef const int CI; const CI scalar=1;` retains the same const int
type, while `typedef char *Pc; const Pc pointer=&c;` qualifies the
pointer, not char. With an array alias the element receives the merged
qualifiers, preserving the existing dimensions and canonical
unqualified counterpart. A plain `typedef int &RI; RI r=n;` is the
same canonical reference type as `int &directr=n;`.
As of #367, the explicit historical policy distinguishes
`const RI` (ignore top-level cv) from `const RI&` (referent cv union);
CWG106 vs later CWG540 is not assumed from a modern compiler, and
the exact ISO 2003 text was not established in #348.
Repeated typedef reconciliation is #366. As of #368, in
`typedef char *Pc; void f(const Pc p) { *p = 'a'; }` the
parameter contains the actual named base identifier `Pc` (with its own
physical fragment and translation ordinal), while `p` is the declared
name. The identifier resolves to the visible typedef, and its type is
the canonical const pointer to unqualified char; `*p='a'` has char
type and a write fact, whereas `p=&c` for a local char c reports
`type.invalidAddressConversion CONST_POINTER`. A positively known
const pointer reassignment does not create a write or replace a reaching
definition. The same applies with cv reordered; `const int Pc` treats
Pc as the declarator, and a preceding parameter named Pc hides an outer
alias. `static Pc;` retains its missing-identifier diagnostic and
recovery. Missing or ambiguous type evidence does not select another
candidate. Named array/reference parameter adjustment, named result
types and further recursive declarators remain #370/#372/#374/#375.
No general lvalue/conversion or reference lifetime analysis is inferred.
GCC 14.2 and Clang 19 accept the positive 7.1/2 fixture and reject
both missing declaration name and const-pointer reassignment with
`-std=c++03 -pedantic-errors -fsyntax-only`.

```sh
java -jar target/cpg-0.0.1.jar --language cpp03 src/test/resources/fixtures/cpp/03/declarators/research/pc.cpp --json pc.json
```

GCC 14.2.0 and Clang 19.1.7 strict C++03 syntax controls accept the
fixture, the three positive corpus examples 7.1.3/1, 8.1/2 and 7.1.3/7,
plain reference and qualified scalar, pointer and array aliases;
they reject typedef in a function definition, incompatible shadowing,
forward and cyclic type-name examples. Compilers may apply later
defect resolutions to historical reference qualification; the controls
do not settle that policy.

```sh
java -jar target/cpg-0.0.1.jar --language cpp03 src/test/resources/fixtures/cpp/03/lookup/typedef-alias.cpp --json alias.json
```

The existing conservative reference and array data-flow restrictions also
apply when those types are named via typedef. A reference alias
initializer does not create an independent scalar copy; possible
referent storage is not treated as an unchanged reaching definition
across a write through the reference. An array alias similarly does not
create a scalar initialization. Unrelated proven scalar objects retain
their normal flow facts. This does not implement reference binding or
array initialization semantics.

### Repeated typedef names in non-class scopes

Fixture: `src/test/resources/fixtures/cpp/03/lookup/repeated-typedef.cpp`

```cpp
typedef int I; typedef I J; typedef int I; typedef double I; J value;
```

The three written declarations of `I` remain distinct syntax nodes.
The first and third denote the same canonical int. `J` refers to the
first declaration of `I` visible at its base-name token, and
`value` retains that type; the later invalid double typedef does not
retroactively change either binding.

Outside class scope, repeated visible typedef declarations in the
first matching scope are accepted as equivalent only when every
candidate's exact computed type is known and equal by canonical
identity. Equal representation width is insufficient (e.g. int and
long in ILP32). An equivalent repeated set uses its earliest proven
translation-order declaration as the deterministic `REFERS_TO` target.
If any visible candidate is incompatible, unknown or a non-typedef,
no arbitrary name is selected. Distinct nested scopes and translation
units are independent, and physical include offsets cannot determine
which declaration is earliest.

A later provably incompatible typedef yields one semantic error
`type.conflictingTypedef` at its written declarator, retaining its
own computed type and all declarations. Diagnostic OFF suppresses
the error report, not the conservative lookup rule. The alias
memo computes declarations in translation order in the unit; the
REFERS_TO-only analysis reuses that resolver privately when it must
compare repeated aliases, without emitting type or diagnostic edges.

Scalar, pointer (including qualifier levels), array (including
incomplete bounds and qualified elements), and plain reference alias
identities are compared canonically. This is not historical
reference-qualification composition (#367), class-scope typedef
redefinition or class-name conflict (#391), enumeration-name conflict
(#422), named namespaces (#395), or function typedef grammar (#377).

Both GCC 14.2.0 and Clang 19.1.7 strict C++03 syntax checks accept the
positive corpus 7.1.3/2 and equivalent scalar, CV-pointer, array and
plain reference typedef controls, and reject the conflicting 7.1.3/4
example, the task fixture, int/long mismatch and differing pointer
qualification. CPG preserves the earlier valid aliases in the graph
even for the ill-formed source:

```sh
java -jar target/cpg-0.0.1.jar --language cpp03 src/test/resources/fixtures/cpp/03/lookup/repeated-typedef.cpp --json repeat.json
```

The separate compiler ILP32 control uses `-m32` and a positive
compile-time test of `sizeof(int) == sizeof(long)`; both compilers
still reject redefining an int typedef as long.

### Historical reference alias qualification and composition

Fixture: `src/test/resources/fixtures/cpp/03/lookup/reference-alias.cpp`

```cpp
int n; typedef int &RI; RI r = n;
```

The plain alias and its use share the canonical reference to int.
The project's historical CWG106/N1638 policy (see #348) treats a
top-level cv on a reference alias in a bare declaration differently
from cv on the alias when an additional reference is formed:

| Written form | Referent type under the historical policy |
|---|---|
| `RI r`, `const RI r`, `volatile RI r` | `int` |
| `RI& r` | `int` |
| `const RI& r` | `const int` |
| `volatile RI& r` | `volatile int` |
| `const volatile RI& r` | `const volatile int` |

The reference type never has its own cv. A prequalified referent
combines its existing qualifiers with the new set; for a pointer
referent the pointer level is qualified, and for an array referent
the existing element-qualification representation is reused.
One written reference operator is consumed only when composing a
reference to a proved reference typedef. Further directly written
reference, pointer or array operators still obey the original
invalid-reference/element rules; direct `int& const` remains a
syntax error. Unknown typedef types are never guessed. Equivalent
historically composed aliases use the same canonical repeated-type
comparison as #366. Actual reference binding, expression types,
address-of and alias writes remain #448/#449, not a consequence
of the declaration type.

The reproduced strict compiler probe
`.github/scripts/probe_cpp03_references.py` has the same SHA-256
as the archived `docs/cpp03-reference-research.json`:
`71f8d850fea9e0a2b76bbf8b600594196c51fcc90b0e8b508013b61f1f6f93ad`.
GCC 14.2.0 rejects the additional reference layer in its C++03 mode
while Clang 19.1.7 accepts it using later defect-resolution behavior;
neither observation decides the historical rule. The exact ISO 2003
edition was not verified. Coverage of §7.1.3/7 means coverage of the
selected historical corpus rule and its explicit test vectors, not
a claim about an unavailable edition or compiler behavior.

```sh
java -jar target/cpg-0.0.1.jar --language cpp03 src/test/resources/fixtures/cpp/03/lookup/reference-alias.cpp --json reference.json
```

### External name evidence for statement alternatives (#592)

`typedef int T; int f() { T * x; return 0; }` has two independent
syntax alternatives. Analysis uses the actual ordered declarations of
that translation unit, including preceding expanded headers. A proven
typedef/class category selects the declaration, a proven value category
selects multiplication. The subsequent name/type passes establish actual
identity, not merely the spelling or category. Repeated same-category
names do not imply equivalent types or a single target; a conflicting
category in the first matching scope stops resolution.

Later declarations and another translation unit cannot select an earlier
statement. Missing headers are not guessed. Parameters, local blocks
and the supported complete-class value lookup retain their own precedence;
a later member typedef whose binding is not yet supported blocks guessing.
An unresolved statement retains both alternatives without declaration,
type or diagnostic facts for either speculative branch. Its possible
declarator also conservatively hides an outer same-name use after that
occurrence (but not an earlier use or an unrelated name). The resolver
does not invent global order for legacy units with unknown interleaving.
Condition alternatives are separate (#593). GCC 14.2 and Clang 19
with `-std=c++03 -pedantic-errors -fsyntax-only` accept the issue
fixture, global value, parameter shadow and class controls and reject
the later-only typedef. The class control may be valid C++03 even
when a later member alias remains unresolved in CPG (#391/#417).

```sh
java -jar target/cpg-0.0.1.jar --language cpp03 src/test/resources/fixtures/cpp/03/lookup/external-alternative.cpp --json external.json
```

### Named-type declaration conditions (#593)

For `typedef int T; int f(int *p) { if (T *x = p) return *x; for (; T *y = p; ) { return *y; } return 0; }`,
syntax-only retains a distinct `cpp.ambiguousCondition` with independently
parsed initialized declaration and expression alternatives over the same
physical range. Each control owner (if, for, while, switch) has exactly one
written condition form, except that for can have no condition at all.
Existing JSON for ordinary expression/declaration conditions is unchanged.

The resolver uses the same ordered category evidence as #592, after the
for initializer and before the controlled region. A chosen declaration
introduces a condition-local name; a value category chooses the expression
without declaring a name. Nested choices are resolved before rebuilding
the parent. An unknown category retains both alternatives and creates
no declaration, binding, or diagnostic for either speculative branch.
The possible name hides an outer same-name use only inside the controlled
region after the header, not a later statement or an earlier initializer.
A real nested scope can still shadow it. No speculative scope or CFG is
created for unknown conditions; for retains its already existing initializer
scope, and an ambiguous condition is never interpreted as an omitted test.
CFG for declaration conditions and while/switch execution remains unsupported.

GCC 14.2 and Clang 19 with `-std=c++03 -pedantic-errors -fsyntax-only` accept
the exact fixture and while declaration. Both reject redeclaration in
the controlled outermost block, pointer-valued switch conditions, and
built-in multiplication as an assignment target in the value alternative.
The CPG tests certify syntax, name visibility and actual known types,
not unsupported switch or general lvalue semantics.

```sh
java -jar target/cpg-0.0.1.jar --language cpp03 src/test/resources/fixtures/cpp/03/lookup/ambiguous-condition.cpp --json condition.json --svg condition.svg
```

### Explicit named type-id and static_cast (#595)

`typedef int T; int f() { return static_cast<T>(2); }` retains the
explicit `cpp.staticCast` target and original operand as distinct children.
The `CppTypeId` target stores the actual named base identifier, when
present, with its own physical fragment and translation ordinal.
It resolves using the same nearest-scope, point-sensitive alias lookup
and canonical cv/abstract-declarator type construction as a declaration.
Fundamental and older spelling-only JSON nodes remain compatible. For
example, `sizeof(const T*)` is a definite type-id form and uses the
canonical pointer to const int, rather than treating T as a value.

A static_cast target may have a proven type even though no conversion,
result type, or constant value of the cast is inferred. A shadowed or
unknown type stays unresolved and cannot fall back to a value expression.
A type-id's abstract dimensions are not executed; ordinary source
operand calls retain their normal call behavior. Invalid abstract
declarators retain the diagnostic or recovery at the actual failing
token. Historic reference-alias composition uses the explicit #367
project policy, not a new language mode or general conversion rule.

Contextual `sizeof(T)` selection is #596; function abstract declarators
#372/#375, new/typeid type-id syntax #597/#598, and actual conversion
semantics #443/#465 remain separate. No general function-style cast,
new allocation, or RTTI semantics is inferred here. GCC 14.2 and
Clang 19 with `-std=c++03 -pedantic-errors -fsyntax-only` accept
the issue and 8.1/1 corpus examples, and reject a value shadowing
the typedef and a pointer to a reference alias.

```sh
java -jar target/cpg-0.0.1.jar --language cpp03 src/test/resources/fixtures/cpp/03/lookup/static-cast.cpp --json cast.json --svg cast.svg
```

### Contextual named sizeof operands (#596)

`typedef int T; int f() { return sizeof(T*) + static_cast<int>(2); }`
retains a definite named pointer type-id in sizeof, and an explicit
cast target and operand under the same addition. A bare `sizeof(T)`
can instead have two independent same-span forms, represented by
`cpp.ambiguousSizeof` in syntax-only or incomplete context. Context
selects the type form for a visible typedef/class category, the
expression form for a visible value. The selected type-id then resolves
its actual base and type. Type validation is not a reason to retry the
expression alternative: for example a typedef in `sizeof(T[0])`
keeps the type operand and its invalid-bound diagnostic.

The category resolver examines initializers after their declarator
boundary, array suffixes before the new name, earlier parameters,
global order including actual headers, nested expressions and
controlled clauses. Selected nested syntax is rebuilt before its
owner. Missing headers and unknown names do not produce guessed types,
values, calls, or CFG through an unresolved alternative. Neither
committed sizeof operand is executed. Raw discarded macro argument
recovery still has no invented translation ordinal, and physical
macro/include provenance remains attached where source ranges exist.

When the expression operand extends beyond the type candidate's closing
parenthesis, the parser preserves a separate divergent-span alternative
(`cpp.divergentSizeof`), not an artificially widened type-id. For
`typedef int T; int f(){return sizeof(T)[1]+2;}`, the resolved error
expression has the complete `sizeof(T)[1]` range, an independently
recovered `sizeof(T)` prefix, the actual first suffix token as the
diagnostic location, and all consumed suffix token spellings in order.
Only the valid prefix can acquire type and size facts; the invalid
wrapper has no result or execution path, and `+2` is not discarded.
With `int f(int *T){return sizeof(T)[1];}`, the complete unary operand
with subscript is selected and has size 4 in the default profile. An
unknown category retains both parses without a diagnostic, binding,
size or execution from either. Ordinary equal-span alternatives and
historical error expressions without a separate location remain
unchanged.

GCC 14.2 and Clang 19 with `-std=c++03 -pedantic-errors -fsyntax-only`
accept the pointer-value form and reject the typedef postfix form.
Macro-generated suffix spellings are logical tokens, with the first
token's actual invocation range; a separate recovery range records the
whole suffix only when all of its tokens belong to one physical source.
A suffix crossing source boundaries has no fabricated recovery range.
This recovery does not implement
new postfix syntax or general function-style cast/declaration ambiguity
(#372, #378, #464).

```sh
java -jar target/cpg-0.0.1.jar --language cpp03 src/test/resources/fixtures/cpp/03/lookup/contextual-sizeof.cpp --json sizeof.json --svg sizeof.svg
java -jar target/cpg-0.0.1.jar --language cpp03 src/test/resources/fixtures/cpp/03/lookup/divergent-sizeof.cpp --json divergent.json --svg divergent.svg
```

### Explicit new type-id

The syntax `new (T)` and `new (int*)` retains the actual abstract type-id
without making an allocation claim. For `typedef int T; void f(){new (T); new (int*);}`
the first target identifier refers to the visible typedef and the type-id
receives its canonical type; the second target is the canonical pointer type. CV
qualifiers, supported recursive abstract declarators, and actual source
coordinates are retained by the same type-id representation as casts and
sizeof. A missing type name preserves unresolved syntax without an inferred
type.

The optional new-initializer is a separate node with its written parentheses
and arguments, including the distinction between absence, `()`, and
`(1)`. The new expression is not parsed as a postfix call: constructor
selection, allocation/result type, lifetime, exception behavior, and runtime
flow of allocation/initialization are not modeled. An explicit call in an
initializer retains its own syntax, but no runtime CALLS/CFG/DFG through
the unmodeled allocation is claimed. This is not a claim that C++
new-initializers are unevaluated.

If the first parenthesized group can strictly be parsed both as an
expression and as a type-id, and the second as a type-id, the parser keeps
independent explicit-type and placement-shaped candidates. With
`typedef int T; int x; void f(){new(T)(x);}`, the actual type category
selects the type-id and expression initializer, and the initializer name
binds normally. With `void *p; typedef int T; void f(){new(p)(T);}`, the
actual value category selects opaque unsupported placement syntax, not a
type-id naming p. Unknown names keep both candidates without diagnostic,
semantic binding or flow. The placement candidate retains its real
parenthesized expression, type-id, and optional third initializer until
selection; the committed opaque error instead stores all consumed token
spellings and only metadata for each physical group. A group that spans
sources is present but rangeless, not fabricated or confused with absence
of the third group. The diagnostic for recognized placement names the
implementation limitation, not an ISO error.

The type branch may end sooner: in `new(T)(int*)` with a proven T type,
the second group is not an initializer, and the valid `new(T)` prefix is
retained with the exact initializer failure location. In
`new(T)(x)(1)+2` the third group is not a postfix on ungrouped new;
the prefix and all consumed suffix spellings are retained and the
enclosing `+2` survives. In neither case does a type proof fall back to
placement. A balanced malformed third group is retained with its actual
failure; when there is no proved closing boundary, ordinary bounded
statement recovery applies. These are syntax proofs, not allocation or
general initializer-validity checks: an initializer naming a typedef as a
value remains a separate lookup/diagnostic issue (#439). A non-type second group such as
`new(T)(1)` or `new(T)()`, or a first group that cannot be a placement
operand such as `new(const T)(x)`, has no such ambiguity in the currently
supported grammar. Unparenthesized new-type-id and general placement syntax
remain outside this task. Function abstract declarators and typeid remain
separate residuals (#372, #375, #598).

GCC 14.2 and Clang 19.1 accept the following positive fixture with
`-std=c++03 -pedantic-errors -fsyntax-only`.

```sh
java -jar target/cpg-0.0.1.jar --language cpp03 src/test/resources/fixtures/cpp/03/lookup/new-type-id.cpp --json new-type-id.json --svg new-type-id.svg
```

Additional C++03 controls: GCC 14.2 and Clang 19.1 accept the named
type initializer and valid placement forms (with `<new>`), reject the
type-only initializer and trailing third postfix after a proved type.
The array initialization and typedef-as-value error policies remain
outside these syntactic decisions. An actual graph can be inspected with:

```sh
java -jar target/cpg-0.0.1.jar --language cpp03 src/test/resources/fixtures/cpp/03/lookup/contextual-new.cpp --json contextual-new.json --svg contextual-new.svg
```

### Type-id and expression operands of typeid

For `typedef int T; void f(){typeid(T); typeid(int*);}`, the first
type-id names the actual visible typedef and the second names an abstract
pointer type. The shared type-id syntax keeps CV qualifiers, supported
abstract declarator shapes and original source coordinates. With a visible
object named T, `typeid(T)` instead contains the actual expression; an
inner object declaration shadows an outer typedef. The strict independent
candidates consume the same operand delimiters, and an unresolved category
retains both without guessed binding, result type or diagnostic. A proved
type with an invalid bound (`typeid(T[0])`) remains a type-id and receives
the existing type diagnostic; it is not retried as a value expression.

Unlike sizeof, typeid is a postfix primary with its own mandatory
parentheses. In `typeid(T).name()`, the member call is outside the operand
and remains separate syntax; it receives no guessed RTTI method target.
Inner expression parentheses, nested typeid, and macro/include provenance
are preserved, including rangeless cross-source operands. Raw recovered
macro arguments do not receive invented translation ordinals.

There is no modeled RTTI object, `std::type_info` result type, exception
behavior, or execution of the operand in CPG. In particular a C++03
expression operand denoting a polymorphic object may actually be evaluated;
the conservative omission of CALLS/CFG/DFG here is an implementation
limitation, **not** a declaration that typeid operands are always
unevaluated. Existing ordinary calls outside typeid remain analyzable.
Function abstract declarators remain separate work (#372, #375).

GCC 14.2 and Clang 19.1 accept the positive fixture when preceded by
`#include <typeinfo>`, and both reject a zero-bound type-id, a named
declarator in a type-id, and an undeclared operand. They also accept the
real polymorphic expression syntax
`struct B { virtual ~B() {} }; B& g(); void f(){typeid(g());}`
with that header; the compilers were invoked with
`-std=c++03 -pedantic-errors -fsyntax-only`, without running any operand.
The CPG fixture itself tests syntax without importing an entire standard
library header, which is not a claim of complete C++ standard-library
analysis.

```sh
java -jar target/cpg-0.0.1.jar --language cpp03 src/test/resources/fixtures/cpp/03/lookup/contextual-typeid.cpp --json typeid.json --svg typeid.svg
```

### Independent ambiguities and immutable graph snapshots

The acceptance fixture is the original checklist input:

```cpp
typedef int T; int f() { T *a; { int T, b; T * b; } T *c; return 0; }
```

The outer statements become pointer declarations of a and c and their
written type identifiers refer to the actual outer typedef. The inner
statement instead remains multiplication; T and b refer to their own
local declarators, not to identically spelled declarations in neighbouring
blocks. The original syntax-only snapshot retains its independent
alternatives, even after a new resolved snapshot has selected branches.
Each structural occurrence has exactly one parent in its own graph.

For the public syntax parser and contextual resolver, the independent
block `{T *a;{int T,b;T*b;}T*c;}` repeated in the same function produced
the following exact retained structural counts:

| Blocks | Choices | Candidate roots | Syntax nodes | Resolved nodes |
|---:|---:|---:|---:|---:|
| 10 | 30 | 60 | 327 | 177 |
| 100 | 300 | 600 | 3207 | 1707 |
| 1000 | 3000 | 6000 | 32007 | 17007 |

The common skeleton has seven tree nodes; each independent block adds
three choices, six independently built candidate roots, 32 syntax nodes,
and 17 nodes after selection. These counts demonstrate linear retained
structural growth, not a Cartesian product of alternatives across
statements. They count actual graph occurrences, not invisible transient
allocations or a universal elapsed-time/memory guarantee. JSON reload and
fresh semantic passes are also checked for 10 and 100 blocks, comparing
actual references by identity within each graph and source coordinates.

The table records #371. Since #605 the written parameter clause is also a syntax node: the common skeleton has eight nodes, so the corresponding syntax/resolved totals are 328/178, 3208/1708 and 32008/17008. The per-block counts remain exactly 32/17.

A mixed nested fixture combines declaration-vs-expression conditions,
sizeof, typeid, and named new. Speculative properties, reference edges and
diagnostics deliberately attached to discarded and selected candidate
nodes in the original snapshot do not survive its structural replacement.
The original snapshot is unchanged; fresh analysis recomputes the actual
references and diagnostics. The unresolved typeid remains unresolved,
the selected invalid array bound reports the written zero, the damaged
multiplication reports the actual insertion point before its semicolon,
and the following return remains accessible. A replacement that would
reuse a sibling occurrence in a second child role is rejected without
changing the input graph.

```sh
java -jar target/cpg-0.0.1.jar --language cpp03 src/test/resources/fixtures/cpp/03/lookup/nested-ambiguity.cpp --json nested-ambiguity.json --svg nested-ambiguity.svg
```

## Unqualified elaborated lookup of existing names (#725)

```cpp
class C;
void f() { int C; struct C* p; }
typedef int I;
struct I* invalid;
enum Missing* absent;
```

The written elaborated base uses a separate, position-sensitive proof; ordinary
name lookup is unchanged. A compatible actual visible class prefix supplies the
lexical `REFERS_TO` and canonical `TYPE_DECLARATION`. A genuine non-type declaration
does not hide that prefix. The nearest proved typedef or incompatible class key
is invalid on the actual identifier (no fallback). The existing-name proof alone does not introduce an absent class; #732
uses its exact ABSENT result separately. Only a complete modern chain can prove
absence; unknown order, recovery, an ambiguous shadow, a foreign or duplicate
scope or unsupported enumeration remains unknown, never a negative proof.
A proved absent enum gives `type.missingElaboratedEnum`; no enum type is created.

The original Node/cassert input and the separate positive S Markdown witness
are tested with a declaration-only cassert stub in CPG; native C++ compiler
checks use the real standard header. Only an actual direct own-class member or its actual method-local object
can use #388 injected-class proof; external/member access,
qualified names, header and general enumeration support remain deferred.
Inspect with `java -jar target/cpg-0.0.1.jar --language cpp03 input.cpp --json graph.json`.

## Local class occurrence prefix (#730)

A directly written `struct Local;` in a block is a real class declaration,
not an elaborated-object guess. Only its actual block scope can declare it;
later compatible forward/body occurrences in the same ordered block share
the first canonical anchor. The ordinary syntactic category inventory can
select a later `Local *p;` statement, but the semantic reference and type
still require the modern owner/order proof. A later body cannot complete an
earlier use. An unrelated or malformed imported scope, missing/duplicate
logical order or conflicting class prefix cannot supply a local identity.
The established TU and historical behavior remain independent.

### Independent replay of imported class occurrence claims (#731)

Before accepting a written type-name token as a class declaration, replay
the four-state elaborated lookup over its actual lexical prefix. Only
`ABSENT` permits an independently verified registration. The replay
excludes the current and later claimed occurrences and can see only
previously verified records. Missing eligible earlier introductions,
wrong role, scope, key, boundary, damaged syntax, uncertainty or a duplicate
claim cannot establish a new identity. A relevant malformed claim prevents
falling back to an outer value, type or callable. The raw graph is never
modified by this proof. Normal graphs without registrations preserve their
existing explicit-class lookup; #732 supplies the separate producer.

### Ordered declaration producer (#732)

The public declarations product first commits the ordinary declaration
index. If the syntax has a potential direct elaborated class introduction,
a single ordered producer traverses actual candidates within each translation
unit. The four-state lookup sees the immutable ordinary index and only the
earlier verified records in a private scope/name overlay. Pending registrations
are not read through the graph or obtained from a later explicit class;
their exact written boundaries are part of the overlay. Relevant unknown
prefixes cannot establish absence for a later candidate. Only proven
`ABSENT` registers the actual token; the final graph is independently
replayed by #731 before lookup or typing trusts that record.

Graphs without potential introductions retain the ordinary one-pass index.
The producer has no independent public product and does not add
prerequisites to SCOPES, CFG-only, syntax-only or literal-only constant folding.
It does not run for a diagnostic-only selection; when semantic declaration
products are selected, turning diagnostics OFF suppresses reports, not the
proved registration. Explicit-only class-group diagnostics keep their old
rule and range; a mixed group checks the actual first introduced key before
reporting a later incompatible explicit name. The producer itself does not resolve ambiguous statement syntax; #733
provides the separate category proof below.

Known boundary before #733: in `int V; void f(){ struct V* p; V* ambiguous; }`,
the existing syntax inventory can select the outer-value multiplication
branch before semantic declaration production. #732 registers the actual
local class token but does not reclassify that earlier syntax decision;
it creates no new value binding or CFG fact for that branch. This was the remaining syntax-classification gap after #732, addressed
by the separate category proof below.

### Proving the syntax category of an elaborated name (#733)

```cpp
int Local;
void f() {
    struct Local *q;
    Local *r;
}
```

The raw tree has an actual `AmbiguousStatement` for `Local *r;` with
declaration and multiplication alternatives. An earlier direct potential
class introduction puts a conservative barrier on that spelling for
subsequent statement choices, so the outer value category cannot select
the multiplication before proof. The two alternatives must share the
exact written leading identifier (same spelling, source range and logical
token ordinal), and the choice must be in its actual block.

Only if a choice is withheld, the parser privately prepares scopes and
ordinary declarations, then runs the same exact #732 introduction proof
against the immutable ordinary index. The overlay includes earlier proved
records and relevant unknown prefixes. The category proof examines the
actual nearest complete prefix; the leading token is only a positional
witness, never a semantic declaration or a reference from a rejected
branch. A verified introduced or existing class prefix can prove TYPE,
an actual alias can prove TYPE, and an actual non-type can prove VALUE.
A same-scope ordinary value hides the class category. Its expression is
selected, but the existing conservative semantic lookup does not invent
a unique value binding for a mixed class/value bucket. Unproved scope,
order, conflicting types or an unresolved shadow leave the choice
ambiguous; there is no outer fallback. The existing own injected-class
category is supported only by its actual containing-class proof.

The verified category chooses the existing syntax alternative. A second
resolution on the syntax-only snapshot discards all preliminary facts;
the final public declarations and types are independently recomputed.
Syntax-only retains the raw alternatives. Selecting CFG alone may commit
the real declaration and surrounding sequencing, but does not publish
the private scope, declaration, reference or type facts. No rejected
branch is executed. Graphs without potential introductions or withheld
choices keep the old fast path. New/typeid/sizeof and callable-header
category rules are not expanded; the private functional-alias index uses
the same B3 registration only to avoid mistaking a class for a callable
alias.

### Actual mixed class/non-type lexical bucket (#753)

For the directly written ordinary translation-unit or block declaration
group, a visible non-type can hide the class name without merging its
identity. For example:

```cpp
struct Tag {};
int Tag;
struct Tag *p;
int f() { return Tag; }
```

The elaborated base of `p` refers to the actual class and has the canonical
class pointer type. The actual `Tag` in the return expression instead
refers to the object of type `int`. Both declarations remain in the same
scope and are not duplicate definitions. A verified actual elaborated
introduction is also a possible class occurrence; it is not a value.

The ordinary value pass filters a mixed class/non-type bucket only after
independent verification of the actual modern lexical path, preceding
syntax and declaration index, logical boundaries, and compatible class
prefix. It requires a unique actual non-type for a value reference and
does not treat a typedef, damaged or legacy mixed prefix, omitted
declaration, conflicting key, malformed owner or unresolved alternative as
proof. A missing closer scope entry cannot expose an outer value. The
existing array-suffix point-of-declaration guard and ordinary no-mixed
path stay in place. This narrow proof does not introduce a class or modify
the raw syntax. Active same-name declaration contexts which lack independent
prefix proof remain unresolved.

The supported actual named-object call can carry its lexical object
reference; this is not a definite function call. Called-name function
candidates and the choice of a previously ambiguous statement are
separate tasks #754 and #755. Enumeration declarations and enumerators
(#422/#424), broader class-member, namespace, qualified and dependent
lookup remain outside this proof. Inspect the actual source with
`java -jar target/cpg-0.0.1.jar --language cpp03 input.cpp --json graph.json`.

#### Ordinary called-name lookup in the mixed bucket (#754)

```cpp
struct Tag {};
int Tag(int);
struct Tag *p;
int f(){return Tag(3);}
```

The elaborated type of `p` still reaches the actual canonical class.
For the actual named call `Tag(3)`, ordinary lookup instead publishes the
visible function occurrence as a `CALL_CANDIDATE`. The existing exact
call-selection path can select it and supply the existing result type.
A declaration-only prototype does not supply an executable body or
invent data flow. A single eligible definition uses the existing
argument/return data-flow proof.

Only a compatible class whose actual modern prefix was independently
verified can be filtered from a visible mixed class/function bucket. All
visible function occurrences remain candidates. A repeated prototype and
definition without independent same-entity proof remain competing
occurrences; this task does not add declaration-entity deduplication,
overload ranking, conversions, defaults, ADL or broader member or qualified
lookup. A closer object or alias, unproved class prefix or omitted mixed
declaration cannot expose an outer function. The genuine named-object call
keeps its existing separate lexical role.

A JSON `FOUND` result is checked against the same independent actual
syntax/index proof, including omitted closer syntax and exact visible
candidate identities, rather than trusting the persisted candidate count
or status. The immutable syntax index is private, not a graph fact.
Historical no-mixed validation and recorded `HIDDEN` results are unchanged.
`CALL_LOOKUP`-only analysis does not produce types, selected calls, control
or data flow.

#### Proving the statement category in an actual mixed bucket (#755)

The category of an ordinary name is positional, independently of its
class identity. For example:

```cpp
struct Tag {};
void before() { Tag * x; }
int Tag;
int x;
void after() { Tag * x; }
```

The first statement is a declaration of a local class pointer. After the
actual value declaration hides the class name, the second statement is
the written multiplication expression, with the ordinary references to
the two actual objects supplied by the existing value lookup (#753).
The same rule covers the reversed class/object declaration order and
direct local block declarations. A visible ordinary function can also
hide the class category, but choosing the expression does not imply
that the multiplication or any other expression is well typed.

Only a direct translation-unit or block syntax inventory with an actual
explicit class and a committed non-typedef object or function can trigger
this new mixed-only category proof. An unresolved earlier alternative
can trigger inspection, but does not itself declare a name; a previously
committed declaration may contribute only its actual written occurrence.
The old elaborated-object and direct-header category barriers (#733 and
#741) take precedence. The new route applies only when the old nearest
syntactic category is unknown, and independently verifies the actual
written leading token and source order, the complete lexical path, and
the nearest mixed class/non-type bucket using the shared proof (#753).
A closer known category keeps its existing interpretation.

Conflicting keys, aliases in a mixed bucket, uncertain order or owner,
recovery or an unresolved possible hiding declaration leave the choice
ambiguous rather than exposing an outer name. Parameters do not create a
mixed marker; the new route does not expand member or constructor
contexts, unsupported scoped conditions, other name-dependent syntax,
or enum/qualified lookup. There is no iterative speculative commitment.
The proof selects the existing raw subtree, not a new statement. The
private scope/declaration overlay is discarded and public analyses run
again on the chosen syntax; SYNTAX retains both raw alternatives and a
CFG-only product does not inherit private scopes, references or types.

#### Original class-hiding coverage and enum boundary (#756)

The unchanged corpus programs for [§3.3.7/2](../specifications/cpp/03/statements/3.3.7-2.md)
and [§3.4.4/1](../specifications/cpp/03/statements/3.4.4-1.md) use
`struct Tag { int v; };` and `int Tag = 3;`. The first `assert(Tag == 3)`
references the actual object, not the class. In the second program the
written `struct Tag t;` has the actual canonical class type, whereas
the plain `Tag` still refers to the integer object. Both classes and
objects retain distinct identities and the same declaring scope.
Independent examples cover reverse order, direct local blocks and
ordinary function hiding, including the before/after statement choice.

The native GCC and Clang C++03 runs use the real standard `<cassert>`
and execute both unchanged originals. The CPG tests instead supply
only the declaration `void assert(bool);` to the preprocessor. A
resolved lexical call to that prototype does not execute an assertion.
The member accesses in the second original still lack proved member
references/types, and the second assertion is not a definite call.
Neither assignment execution nor member semantics is claimed here.

Native enum examples are legal in both declaration orders, e.g.
`enum Tag { A }; int Tag=3; enum Tag v=A;` and
`struct Tag{}; enum E { Tag=3 }; struct Tag q;`. In the current CPG
the written enum definition produces syntax recovery at its `enum`
keyword (`expectedToken`, `type name, ENUM`). The elaborated enum
operand/initializer in the former and the later hidden-name references
in the latter remain unproved; no synthetic enum or enumerator
declaration/type is created. The separately written explicit class
and ordinary object/function retain their independently supported
identities, not evidence for enum semantics. Positive enum definitions
and enumerator hiding remain tasks #422 and #424.

The two corpus groups are therefore PARTIAL, not FULL. The existing
§3.3/4 and §3.4.4/2 groups gain only separate direct mixed-identity
witnesses; the other coverage rows and all prior FULL groups remain
unchanged.
