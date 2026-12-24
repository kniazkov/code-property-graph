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
