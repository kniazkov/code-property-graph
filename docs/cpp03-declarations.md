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

The current grammar still accepts only functions and class definitions at
unit scope. Variable and other declaration kinds are later tasks. This
change stores declaration occurrences; it does not merge redeclarations or
increase the set of recognized top-level syntax.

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
