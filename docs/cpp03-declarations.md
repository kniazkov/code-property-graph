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
