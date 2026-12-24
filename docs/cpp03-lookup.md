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
