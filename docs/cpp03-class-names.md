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
declaration and an independently supported field type, but the unnamed
class and the enclosing object/typedef do not yet get a computed type
or class identity. The actual outer declarator remains an ordinary
declaration occurrence. In particular no synthetic class
`TYPE_DECLARATION` or spelling-based class identity is created.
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
Canonical anonymous type identity and the distinct typedef name used for
linkage are the next part (#763); no linkage or alias type proof is
established in this step.
