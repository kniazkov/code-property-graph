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
