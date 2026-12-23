# C++03 graph contracts and target profile

## Historical starting point of the declarations, types and lookup stage

[Task #309](https://github.com/kniazkov/code-property-graph/issues/309) freezes the
observable baseline before the tree or name/type passes change in
[checklist #308](https://github.com/kniazkov/code-property-graph/issues/308).
The accepted starting revision is
[`7e734cf`](https://github.com/kniazkov/code-property-graph/commit/7e734cf0ab2725e723cc002ce3d0beeab952e3b8),
tree `5567d41f02a059f02137353833d00a68e2c09df6`.
The [recorded CI run](https://github.com/kniazkov/code-property-graph/actions/runs/51318399165)
published the complete 3561-row report in artifact 17657061204.
The ZIP SHA-256 is `3fe83833f83f84a425f06da9c8fb085e9923f93684b3c6f6083881b4a7a6d74c`;
its `current.json` SHA-256 is
`fb74c4395edf1bc61fd35fe1902d06ef82e50e9dcc1a95f42623897b40c6f44d`.

The historical [selection snapshot](cpp03-contracts-baseline.json) records
the exact published IDs, titles, statuses and outstanding requirements. This
is not an estimate from the aggregate coverage percentage. The independently
selected published locators in Chapters 2, 3, 7 and 8, excluding the 57
deferred locators and the previously accepted 2.13.4/3, agree with the 332
unique locators in the checklist, including the suffix locators 3.4.3.1/1a
and 3.4.2/2a.

| Chapter | Selected |
| --- | ---: |
| 2 | 37 |
| 3 | 124 |
| 7 | 93 |
| 8 | 78 |
| Total | 332 |

At the baseline there are 0 FULL, 2 PARTIAL (`8.3.5/4`, Function
cv-Qualifiers, and `8.3.5/8`, Parameter Names) and 330 UNCOVERED. The language
inventory has 1378 published statements: 50 FULL, 8 PARTIAL and 1320 UNCOVERED.
All previously accepted 48 preprocessing statements remain FULL. The initial
baseline is deliberately historical: later tasks must improve the current
report rather than match its old statuses.

To check the archived report from the recorded CI artifact and the
baseline-only #309 revision separately, on JDK 21:

```sh
mvn -B -Pall-tests verify
mvn -B verify
python3 -B -m unittest discover -s .github/scripts
python3 -B .github/scripts/verify_cpp03_preprocessor.py target/statement-coverage.json
python3 -B .github/scripts/verify_cpp03_contracts_baseline.py /path/to/archived/current.json \
  --initial-report target/statement-coverage.json
```

The historical verifier first checks the archived report SHA-256 and the exact
selection. The optional initial-report comparison checks a *separately
generated* report against all 3561 original rows and counts. It neither
rewrites nor substitutes the current report. Use this option for the initial
baseline-only change, not for later tasks that increase coverage. The dry
[48-statement preprocessor acceptance](cpp03-preprocessor.md#reproducible-acceptance-of-the-48-preprocessing-statements)
remains a separate regression gate.

## Observable graph and configuration contracts

The examples below exercise the unified public Parser entry point (plan #1,
decisions 3, 8, 24, 36, 41, 65 and 67). A parser with default configuration
runs the available analysis. A second immutable configuration requests
`CALLS` and `HAS_TYPE`; the orchestrator obtains the necessary scopes,
declarations and name bindings without CFG/DFG. With `syntaxOnly()`, the
tree and structural parent index remain but semantic passes do not run.
Preprocessing provenance still belongs to the parsed input, including in
syntax-only mode. At the baseline, configuration and pass-completion state
were not stored in graph JSON; task #310 below adds only target model metadata.

```cpp
int twice(int x) { return x + x; }
```

The two distinct variable occurrences refer to the same parameter through
`REFERS_TO`, and the addition and both uses refer to the shared computed INT
type through `HAS_TYPE`. In syntax-only mode the addition and both variables
remain, with their original ranges and parent links but without those
semantic relations. The existing computed INT kind is not yet a complete
target data model; sizes, signedness and the target profile are later tasks.

```java
var configuration = ParserConfiguration.builder(Language.CPP03)
    .analysis(AnalysisResult.CALLS, AnalysisResult.HAS_TYPE)
    .build();
try (var parser = new Parser(configuration)) {
    var graph = parser.parse(new StringSource("Twice.cpp",
        "int twice(int x) { return x + x; }\n"));
    var restored = GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph));
    // Query the same parameter and computed type in the restored graph.
}
```

The Counter fixture retains field/parameter/local name resolution, method
call targets, the branch and loop CFG, and the DFG path from the loop
argument to the returned value. The call/type selection keeps bindings and
types but does not build independent CFG or DFG. The macro fixture

```cpp
#define N 16
int macro() { return N; }
```

returns an integer of value 16; its physical fragment is the one-character
written `N` on line 2, not the spelling `16` in the definition.
`HAS_MACRO_EXPANSION`, `HAS_MACRO_DEFINITION`, `HAS_MACRO_TOKEN` and
`MACRO_TOKEN_ORIGIN` link the expansion, exact definition and written token.
These relations survive even syntax-only parsing and JSON round trip.

A recoverable syntax error is exercised separately:

```cpp
int broken(int x) { int value = x + ; return value; }
int tail() { return 7; }
```

The error is `missingExpression` with parameter `SEMICOLON`, at line 1,
column 37, UTF-16 offset 36, with a real zero-width fragment.
The following return and function `tail` survive; full and selected
analysis bind the use of `value` to its declaration. Full analysis attaches
one SYNTAX/ERROR diagnostic via `HAS_DIAGNOSTIC`; the selective and syntax-only
snapshots omit that diagnostic node, but the public collector can reconstruct
the same report from the committed error expression. The packaged CLI exits
1 and still writes the partial graph.

All saved physical positions use the zero-based UTF-16 offset and inclusive
begin/exclusive end convention. Graph JSON preserves the source name,
coordinates, syntax data, detached nodes and the graph's recorded relations
and properties. It does not embed source file contents; reading the original
spelling at a restored range requires the external source. The tests match
semantic endpoints and object identity *within each graph*, not serializer
node numbers or edge iteration order.

## Historical graph fixtures

[Source fixtures and archived graphs](../src/test/resources/fixtures/cpp/03/contracts/)
contain full, selected and syntax-only JSON for the four examples (Counter
uses the existing shared [Counter.cpp](../src/test/resources/fixtures/cpp/03/Counter.cpp)).
These files were written by the previously verified JDK 21 JAR built from
the identical baseline tree before this change. The
[snapshot manifest](../src/test/resources/fixtures/cpp/03/contracts/snapshot-manifest.json)
records its JAR, sources, output hashes and CLI exit codes; tests check these
historical bytes and load the graphs rather than regenerate them with the
current implementation.

To reproduce independently, use a clean checkout of `7e734cf`, package it
with JDK 21, place copies of the four source files under their recorded
basenames in a scratch directory, and run:

```sh
java -jar /path/to/historical/cpg-0.0.1.jar --language cpp03 Twice.cpp --json Twice.full.json
# Repeat with Counter.cpp, Macro.cpp and Recovery.cpp and the matching output names.
java --class-path /path/to/historical/cpg-0.0.1.jar GenerateSnapshots.java
```

The [small API generator](../src/test/resources/fixtures/cpp/03/contracts/GenerateSnapshots.java)
uses the historical JAR for the selected/syntax-only views. The snapshots
remain fixed thereafter; future serializer output may assign different node
IDs. Existing Counter regressions, the new public tests and packaged CLI
tests check the observed contracts, without claiming native execution or
complete C++03 types and name lookup at this starting point.

## Ordinary C++ target data model (#310)

The immutable `CppTargetDataModel` is part of `TranslationUnitOptions`.
Widths are in bits (each represents an integral number of target bytes);
plain-char sign is explicit and independent of signed/unsigned types.

| Profile | char | short | int | long | pointer | plain char |
| --- | ---: | ---: | ---: | ---: | ---: | --- |
| ILP32 | 8 | 16 | 32 | 32 | 32 | signed |
| LP64 (default) | 8 | 16 | 32 | 64 | 64 | signed |

The default is fixed, not inferred from the JVM/host. A custom model must
respect minimum integer widths, nondecreasing char/short/int/long widths
and divisibility by char width; pointer width is positive, in whole target
bytes, and independent of the integer ranks. Contradictory widths fail during
model creation, before parsing. A different plain-char sign can be specified
explicitly. Wide character encoding, ranks/ranges, computed long/pointer
type inference and type-pool identity are later tasks, not claimed here.

```cpp
int f(int x) { return x; }
```

```java
var options = TranslationUnitOptions.DEFAULT.withCppDataModel(CppTargetDataModel.ILP32);
var config = ParserConfiguration.builder(Language.CPP03)
    .translationUnit(options).analysis(AnalysisResult.HAS_TYPE).build();
try (var parser = new Parser(config)) {
    var source = new StringSource("TargetModel.cpp", "int f(int x) { return x; }\n");
    var graph = parser.parse(source);
    var unit = (TranslationUnit) graph.root();
    var model = CppTargetModels.forUnit(graph, unit);
    // model.intBits() == 32, model.longBits() == 32, model.pointerBits() == 32
    var other = parser.parse(source, options.withCppDataModel(CppTargetDataModel.LP64));
    // The second graph uses 64-bit long/pointer; the first is unchanged.
}
```

Use `CppTargetModels.forNode(graph, syntaxNode)` for the enclosing unit's
model; detached nodes have no unique unit. Model metadata is available before
semantic passes start, survives syntax-only parsing and stays associated with
each unit in a mixed-profile project, even when units share the same source.
It records no pass requests or completion states. A non-default model is
stored in graph JSON on the translation unit using the six typed scalar keys
`cppCharBits`, `cppShortBits`, `cppIntBits`, `cppLongBits`,
`cppPointerBits`, `cppPlainCharSigned`. A complete absent set means the fixed
default, so historical or explicit-default graphs require no additional fields;
incomplete metadata is rejected by the typed lookup. The basic int graph
keeps its existing syntax ranges, parameter binding and computed INT kind.
Selected HAS_TYPE does not request CFG/DFG; syntax-only keeps no semantic
types. The previous historical JSON remains unchanged.

The packaged CLI supports the two named profiles:

```sh
java -jar target/cpg-0.0.1.jar --language cpp03 TargetModel.cpp --cpp-data-model ilp32 --json model.json
```

An invalid profile name exits 2 before reading the source or writing output.
The ordinary model does **not** change the existing preprocessing profile:
`#if (0xffffffffUL + 1) == 0x100000000UL` still selects true with ILP32 and
LP64 under the established 64-bit preprocessing arithmetic. This separation
keeps all 48 previously accepted preprocessing statements covered.

## Name occurrence order after preprocessing (#314)

The token stream of each translation unit has its own zero-based order,
including tokens contributed by entered headers and expansions. A syntactic
name occurrence (declared name, variable, identifier, named/member call or
member selection) has the graph property `tokenOrdinal` (`TOKEN_ORDINAL`).
A declaration also has `declarationOrder` (`DECLARATION_ORDER`): the exclusive
token boundary after the declared name, or after the closing parenthesis and
optional trailing const of a callable header. A use at that boundary or later
follows the declaration. This is a coordinate, not a proof that the declaration
is visible under all C++ lookup rules.

For example, parse `main.cpp` with the provider entry `a.h = "int g();\n"`:

```cpp
#include "a.h"
int f() { return g(); }
```

The declaration of `g` has name ordinal 1, declaration order 4 and, with
declaration analysis enabled, the physical `DECLARATION_OFFSET` 7 in a.h.
The call of `g` has name ordinal 11 in the same translation unit. Reversing
the two lines reverses their relative token order, regardless of the numeric
source offsets. Repeating the header produces another declaration with the
same physical coordinates but a different ordinal and `FROM_INCLUDE` owner.
The project contains only its explicitly supplied main translation units,
not a separate unit for each header. Equal ordinals in different units are
not comparable.

```java
var configuration = ParserConfiguration.builder(Language.CPP03)
    .sourceProvider(SourceProvider.inMemory(Map.of("a.h", "int g();\n")))
    .build();
try (var parser = new Parser(configuration)) {
    var graph = parser.parse(new StringSource("main.cpp",
        "#include \"a.h\"\nint f() { return g(); }\n"));
    var unit = (TranslationUnit) graph.root();
    var declaration = unit.functions().getFirst();
    assert graph.property(declaration, Properties.TOKEN_ORDINAL).orElseThrow() == 1;
    assert graph.property(declaration, Properties.DECLARATION_ORDER).orElseThrow() == 4;
}
```

The two token coordinates are immutable own syntax properties, accessible
through both the node and the graph. They originate from the preprocessed token
sequence and survive full, selected, and syntax-only configurations, local
alternative resolution, tree cloning and JSON serialization. In contrast,
`DECLARATION_OFFSET` remains a physical UTF-16 coordinate emitted by the
declaration pass; it is absent when that pass is not requested or cannot
identify a physical point. Older JSON without the new properties remains
readable; their absence is not an ordinal of zero. Discarded macro operands,
unnamed parameters and generated analysis nodes have no actual written name
token in this stream and are not assigned a coordinate.

The order facts do not themselves change lookup, overload resolution, type
inference or complete-class lookup. Those analysis rules are separate tasks
in #308; a call may still be resolved or unresolved by the historical
physical-offset implementation even if its new order is known. The
`CppTranslationOrderStatementTest` verifies both vectors of §2/1 using
provider-supplied header text (including a minimal `<cstddef>` fixture),
independent project units, inactive lines, macro-generated names at equal
physical offsets and committed alternatives. The standard-library contents
and full `std::size_t`/ `sizeof` syntax are outside this contract.

## Diagnostic facts and presentation (#316)

A diagnostic is a detached `Diagnostic` node attached to its committed syntax
occurrence by `HAS_DIAGNOSTIC`. It has a stable phase, severity, code, ordered
string parameters and an optional physical range. No displayed message or
locale is stored. For example:

```cpp
int f() { return *42; }
```

With full analysis, or the `HAS_TYPE` request alone, the operand has computed
INT type, while the dereference has no computed type and exactly one
SEMANTIC/ERROR report `type.invalidDereference`, parameter `INT`.
The anchor and diagnostic span `*42` (line 1, columns 18–21 exclusive,
UTF-16 offsets 17–20). The syntax node survives and its subsequent siblings
can still be analyzed. With `syntaxOnly()`, the same syntax/ranges survive
without semantic types or reports. Requesting only `DIAGNOSTICS` gathers
syntax reports without invoking type checking; semantic diagnostics produced
by a requested analysis stage do not need that separate request.

A valid `int *p` operand yields INT without an error. An unresolved `ptr()`
from an allowed-missing header yields neither a guessed type nor an invalid
dereference report: the missing header outcome records incomplete input.
Restoring the header with `int *ptr();` makes the dereference valid; restoring
it with `int ptr();` establishes the invalid operand. Unresolved alternatives
and rejected branches do not produce committed diagnostics. An already
reported invalid inner dereference does not cause an outer dereference error.

```java
try (var parser = new Parser(Language.CPP03)) {
    var graph = parser.parse(new StringSource("DiagnosticDereference.cpp",
        "int f() { return *42; }\n"));
    var snapshot = GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph));
    var report = DiagnosticCollector.collect(snapshot, DiagnosticLevel.ERROR).getFirst();
    var english = DiagnosticMessages.forLocale(Locale.ENGLISH).format(report);
    var russian = DiagnosticMessages.forLocale(Locale.forLanguageTag("ru")).format(report);
}
```

`DiagnosticMessages.forLocale` provides English and Russian templates for the
invalid dereference code; other locales fall back to English and unknown
codes to their stable identifier. The custom template constructor still
works. The two strings use the same parameters and unchanged snapshot.

`DiagnosticLevel.accepts` implements the OFF/ERROR/WARNING/INFO threshold.
Optional semantic and syntax publication respects the configured threshold;
the existing preprocessing policy keeps mandatory physical failures even
at OFF and stores allowed-missing INFO only at INFO. Recoverable syntax
errors can also be reconstructed by the raw collector from committed error
nodes even when the syntax diagnostic pass is disabled. This distinction
keeps physical failure and recovery facts rather than erasing them. Use
`DiagnosticCollector.collect(graph, level)` or `findings(graph, level)` to
filter **presentation** at any threshold (OFF returns no reports), independently
of what was stored. Filtering cannot recreate reports suppressed at analysis
time; it never changes a graph or runs passes. The original unfiltered calls
are unchanged. Configured thresholds, analysis requests and formatted text
are not serialized.

Publish semantic reports from committed occurrences; when rechecking a
prepared snapshot, the publisher avoids an identical report already attached
to the same anchor. The collector also coalesces duplicate reports from
independent publications, preserving distinct parameters and anchor
occurrences. A range alone is not an excuse to report a rejected candidate.
This contract does not extend type inference to unsupported constructs.

```sh
java -jar target/cpg-0.0.1.jar --language cpp03 DiagnosticDereference.cpp --json invalid.json
```

The packaged CLI returns 1, writes the partial graph, and prints exactly
`DiagnosticDereference.cpp:1:18: ERROR type.invalidDereference INT`.

## Semantic type identity and target compatibility (#311)

The descriptor of a syntax node describes its syntax, not its data type.
The detached `ComputedType` vertices connected through `HAS_TYPE` represent
semantic identities. One analysis run owns its concurrent type pool; no
static cache or parser-wide mutable pool shares vertices across runs.

For example, parse the checked fixture `TypeIdentity.cpp`:

```cpp
int f(int x, int y) { return x; }
```

```java
try (var parser = new Parser(Language.CPP03)) {
    var graph = parser.parse(new StringSource("TypeIdentity.cpp",
        "int f(int x, int y) { return x; }"));
    var function = ((TranslationUnit) graph.root()).functions().getFirst();
    var resultType = graph.edges(function).stream()
        .filter(edge -> edge.relation() == Relation.HAS_TYPE).findFirst().orElseThrow().node();
    // The two parameter declarations and the use of x point to this exact INT vertex.
}
```

The return type, both parameters and the reference to x share one INT vertex.
The parameters and reference remain distinct syntax occurrences with their
original ranges; the reference still points to x through `REFERS_TO`. With
`HAS_TYPE` selected the same type facts are available without CFG/DFG;
syntax-only parsing produces no semantic types. JSON preserves the same
identity through converging edges, not by treating equal serialized kind
strings as identical. Historical graphs remain readable; no new wire
property or changed default is required.

Within a project snapshot the identities reflect these supported keys:

| Type | Semantic identity |
| --- | --- |
| INT | Kind, char width (target byte), int width |
| BOOL, DOUBLE | Kind and char width; no bool or double storage size is inferred |
| VOID | Kind, representation-independent |
| POINTER | Exact canonical element identity, char width and pointer width |
| CLASS | Defining class occurrence and its target data model |

Thus conventional ILP32 and LP64 share their compatible INT within one run,
but not an int pointer. A model with a different int width has a distinct
INT, including for literals and arithmetic. Two classes with identical
spelling in independently parsed translation units have distinct types,
including their pointers. Plain-char signedness and long width do not split
an otherwise equivalent INT. The declaration and expression passes select
the same model through the owning translation unit, not the source name or
the worker thread. Standalone graph passes without a translation unit use
the historical default. When expression typing starts on a prepared graph,
it adopts existing builtin vertices only from consistent, profile-compatible
syntax type facts; detached vertices alone do not identify a profile.
An unambiguous acyclic pointer element chain also supplies a builtin when
there is no direct declaration of that builtin.

The pool neither identifies unrelated class definitions by spelling nor
infers types from unresolved declarations or references. An unresolved
type/name has no `HAS_TYPE` result; a later independently typed expression
still acquires its correct type. Pointer qualification, additional integer
ranks, concrete bool/double layout, and general cross-unit type equivalence
for declarations not yet resolved by the graph belong to later tasks.

## Explicit signed and unsigned integer profile (#312)

`CppIntegralType` is an ordinary-language semantic profile, independent of
syntax descriptors and computed-type interning. The four signed types and
their distinct unsigned counterparts have ranks 1–4 (relative to each other):

| Rank | Signed | Unsigned | ILP32 bits | LP64 bits |
| --- | --- | --- | ---: | ---: |
| 1 | signed char | unsigned char | 8 | 8 |
| 2 | short int | unsigned short int | 16 | 16 |
| 3 | int | unsigned int | 32 | 32 |
| 4 | long int | unsigned long int | 32 | 64 |

The rank is independent of width, even when `int` and `long` have the same
size. `counterpart()` gives the opposite-signed type with the same rank and
width, not an alias. The profile selects binary values and two's-complement
signed ranges: for width *w*, signed is [−2^(w−1), 2^(w−1)−1], unsigned is
[0, 2^w−1]. Bounds are exact `BigInteger` values, including the unsigned
64-bit maximum 18446744073709551615. This is the project's profile choice,
not a restriction imposed by C++03 on all implementations. Alignment and
other object-representation rules are not provided by the width model.

`bool`, plain `char`, `wchar_t`, and the eight explicit integer types are
integral categories; enumerations are not integral types. Plain char is
distinct from the two explicit char types. No layout is invented for bool,
plain char, wchar_t or an enumeration in this step; their specific rules
remain dependent work (#313 and later grammar/type tasks).

```cpp
int f() { return 12; }
```

```java
var options = TranslationUnitOptions.DEFAULT.withCppDataModel(CppTargetDataModel.ILP32);
var config = ParserConfiguration.builder(Language.CPP03)
    .translationUnit(options).analysis(AnalysisResult.HAS_TYPE).build();
try (var parser = new Parser(config)) {
    var graph = parser.parse(new StringSource("IntegralProfile.cpp", "int f() { return 12; }\n"));
    var literal = graph.treeNodes().stream().filter(IntegerLiteral.class::isInstance)
        .findFirst().orElseThrow();
    var layout = CppIntegralType.layoutForNode(graph, literal).orElseThrow();
    // layout.type() == CppIntegralType.INT; layout.bits() == 32.
    // layout.minimum() == -2147483648; layout.maximum() == 2147483647.
    var restored = GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph));
    // The equivalent query on its own literal returns the same layout.
}
```

The query uses the actual `HAS_TYPE` edge and the owning unit's target model;
it does not infer a type merely from spelling, missing or conflicting edges,
or detached semantic objects. Today the public computed kinds mapped here
are INT and BOOL, and BOOL has no layout yet. Syntax-only parsing therefore
does not yield a computed integer layout, even though target metadata is
available. No numeric bounds are duplicated in JSON: the exact source range,
type edge and model metadata survive the round trip, and together reconstruct
the same bounds. Historical JSON with no model keys retains the fixed LP64
default. A custom 16-bit int profile demonstrates that the result is not
hard-coded to Java's int width.

The packaged CLI accepts the same named profiles:

```sh
java -jar target/cpg-0.0.1.jar --language cpp03 IntegralProfile.cpp --cpp-data-model ilp32 --json integral.json
```

The three corpus groups 3.9.1/2, /3 and /7 remain PARTIAL: tests assert
the model's ranks, sizes, pairings, range boundaries, categories, and basic
public int/bool results. Written multi-specifier combinations, sizeof
expression semantics, alignment, object/value representations and further
character/enumeration grammar remain explicitly unverified. Follow-up
checks belong with #313 (character profile), #339 (specifier sequence),
#356 and #370 (sizeof/type-name grammar), #422 and #426 (enumerations).
The ABI alignment and object/value representation gaps must also be
resolved before the final acceptance in #508. Existing preprocessing
arithmetic is unchanged.

## Ordinary execution character profile (#313)

The target model now carries an immutable `CppCharacterProfile`, independently
of the host JVM's charset and locale. The old six-argument
`CppTargetDataModel` constructor is retained: it chooses Latin-1 narrow
execution codes and Unicode scalar wide execution codes. The named ILP32
and LP64 models have signed plain char and a 32-bit signed int underlying
`wchar_t`; when an older custom model has a signed int too small to hold
all Unicode scalars, its signed long is used instead. A particular C++03
implementation may choose different mappings. These are project profiles,
not a claim that C++03 requires ASCII or Unicode.

| Named CLI profile | Narrow codes | Wide codes | Underlying wchar_t (ILP32/LP64) |
| --- | --- | --- | --- |
| latin1-wchar32 (default) | Latin-1 | Unicode scalar | signed int, 32 bits |
| latin1-wchar16 | Latin-1 | BMP scalar | unsigned short, 16 bits |
| ascii-wchar32 | ASCII | Unicode scalar | signed int, 32 bits |
| ascii-wchar16 | ASCII | BMP scalar | unsigned short, 16 bits |

The BMP profile accepts individual BMP scalar values, not surrogate code
units or supplementary characters encoded as a pair. The scalar profile
accepts supplementary characters up to U+10FFFF, excluding surrogates.
Codes map to their numeric Unicode value: null is zero, digit zero is 48,
and all ten decimal digits are consecutive in both execution sets. The
profile rejects an underlying integer too narrow to contain every wide
code. This is an execution-code mapping, not the representation of stored
negative narrow `char` values. The explicit target sign controls the plain
char layout; its identity remains distinct from signed and unsigned char.
`wchar_t` likewise retains its own identity while its layout uses the
underlying type's width, signedness and numeric bounds.

```cpp
int f() { log("A"); return 0; }
```

```java
var model = CppTargetDataModel.LP64.withPlainCharSigned(false)
    .withCharacterProfile(CppCharacterProfile.LATIN1_WCHAR16);
var options = TranslationUnitOptions.DEFAULT.withCppDataModel(model);
try (var parser = new Parser(Language.CPP03)) {
    var graph = parser.parse(new StringSource("CharacterProfile.cpp",
        "int f() { log(\"A\"); return 0; }\n"), options);
    var string = (StringLiteral) graph.treeNodes().stream()
        .filter(StringLiteral.class::isInstance).findFirst().orElseThrow();
    var target = CppTargetModels.forNode(graph, string).orElseThrow();
    // target.characterProfile().codes(string.value(), string.wide()) == List.of(65)
    // CppIntegralType.CHAR.layout(target).orElseThrow().signedness() == UNSIGNED
    // CppIntegralType.WCHAR_T.layout(target).orElseThrow().bits() == 16
}
```

The string syntax occurrence has decoded text and its original range; the
call to an unresolved log has no fabricated target or inferred character
type. The ordinary string syntax decoder does not change to a byte array;
a consumer explicitly maps the decoded text with the configured profile.
Syntax-only preserves the target but does not invent semantic type edges.
Ordinary character literal parsing and storage remain later tasks. Mapping
decoded text is not yet the final encoding of numeric escapes in ordinary
literals: #331 must distinguish a directly specified numeric code from a
character in the execution repertoire.
The shared escape decoder and fixed Latin-1/Unicode-scalar validation used
for preprocessing keep their existing behavior: even the ASCII/BMP target
does not change the meaning of `#if '\xff'` or a supplementary wide
preprocessing character.

The optional JSON character profile is a complete set of typed string keys
`cppNarrowEncoding`, `cppWideEncoding`, `cppWcharUnderlying`, on the translation
unit. Non-default targets retain the six previous keys. Omitting the entire
character group selects the deterministic default for the recorded widths;
partial or inconsistent groups are rejected by typed lookup. No per-literal
execution-code data are duplicated in JSON. Source ranges and type/structural
edges survive the round trip, and the owning unit's metadata reconstructs
the same codes and layouts.

```sh
java -jar target/cpg-0.0.1.jar --language cpp03 CharacterProfile.cpp --cpp-character-profile ascii-wchar16 --cpp-plain-char unsigned --json characters.json
```

Invalid named profile or sign exits 2 before reading the input or creating
the output. The corpus groups 2.2/3, 3.9.1/1 and 3.9.1/5 remain PARTIAL:
the basic-code, rank/identity, range and underlying-type model vectors are
tested; ordinary written character literals and declarations (#332/#339),
sizeof expressions (#356/#370), alignment and representation remain to be
verified. The selected code mappings do not establish all implementation-
defined locale-specific extensions; they must not be presented as universal
C++03 semantics.

## Exact integer literal magnitude (#315)

The source example `int f() { return 2147483647; }` is checked in
`IntegerMagnitude.cpp`. Parse it through the public C++03 Parser or with
`java -jar target/cpg-0.0.1.jar --language cpp03 IntegerMagnitude.cpp --json graph.json`.
The historical `IntegerLiteral.value()` and typed `Properties.VALUE` (Integer)
remain unchanged for values within the signed Java int range.

Use the same builder with `setValue(new BigInteger("2147483648"))` or
`setValue(new BigInteger("18446744073709551615"))` to create arbitrary
nonnegative magnitudes. `exactValue()` returns the value without narrowing.
For a magnitude above int, `value()` throws ArithmeticException;
`Properties.VALUE` is absent and `Properties.EXACT_INTEGER_VALUE` contains
the BigInteger. A legacy signed int constructor or builder and old
`{"value":-1}` documents remain readable, but the new magnitude API rejects
negative arguments. In C++ source the minus sign is a separate operator.

JSON keeps historical small numeric `value` unchanged. Wide values use
`{"exactIntegerValue":18446744073709551615}` as an exact JSON number,
not a floating point number or quoted string. The reader accepts either
encoding, rejects contradictory dual encodings, nonintegral numbers and
negative exact magnitudes, and canonicalizes small exact values to the
historical representation. A cloned tree preserves magnitude, spelling and
fragment; JSON restores the exact magnitude and physical range.

Full, constants-only and syntax-only requests retain the same literal;
the selected passes alone publish analysis facts. Current ordinary source
lexical acceptance is unchanged: a too-large decimal token still yields
`invalidInteger` with `intRange`, while the following function survives.
Prepared wide literal nodes are valid syntax but do not acquire a guessed
signed int type or signed-int CONSTANT_VALUE; enclosing folds remain unknown
until target-aware literal selection is implemented by subsequent tasks.

**Update #327:** source integer forms now retain their exact magnitudes beyond int as described in [literals and typed constants](cpp03-literals.md). Target selection and representability remain separate.
