# code-property-graph
Code property graph

[Try the runnable C++03 Counter example](docs/cpp03-counter-quickstart.md)
to build and query a graph, or reproduce its statement coverage.

## Command line

Build the executable JAR with JDK 21. Run the following from the repository root:

```sh
mvn -B package
java -jar target/cpg-0.0.1.jar --language cpp03 src/test/resources/fixtures/cpp/03/Counter.cpp
java -jar target/cpg-0.0.1.jar --language cpp03 src/test/resources/fixtures/cpp/03/Counter.cpp --json counter.json
```

The language is required. With no export options the command only parses the file.
Diagnostics go to standard error. An error in the source gives exit status 1 after
exporting the recovered graph. Warnings alone give status 0. Command and I/O
errors give status 2. Source and JSON are UTF-8.

### SVG export

Install Graphviz and check that `dot -V` works from your shell. The CLI passes DOT
to that executable in memory. Run `mvn -B verify` to exercise the packaged JAR
with Graphviz. Building with `mvn -B package`, parsing, and JSON export require no Graphviz.

```sh
java -jar target/cpg-0.0.1.jar --language cpp03 src/test/resources/fixtures/cpp/03/Counter.cpp --json counter.json --svg counter.svg
java -jar target/cpg-0.0.1.jar --language cpp03 src/test/resources/fixtures/cpp/03/Counter.cpp --svg ast.svg --svg-relations none
```

By default the drawing includes every graph vertex and relation. Use a comma-separated
list such as `--svg-relations CALLS,REFERS_TO` to keep those relations and their
endpoints alongside the AST. Each line is centered inside its node. Properties
appear as `name: add`, with the value in blue. An SVG filter never changes the JSON export.

### Drawing part of a file

`--svg-template outline` keeps each block and folds its statements. Parameters,
constructor initializers, and other siblings of the body remain visible.
`subtrees` draws each matching AST branch. Without a selector it starts at the
translation unit. Repeat `--svg-root-property key=value` to require all listed
properties. Concrete type names match exactly, and abstract names such as `call`
include all descendants. A valid selection with no matches draws **∅**.

```sh
java -jar target/cpg-0.0.1.jar --language cpp03 src/test/resources/fixtures/cpp/03/Counter.cpp --svg outline.svg --svg-template outline --svg-relations none
java -jar target/cpg-0.0.1.jar --language cpp03 src/test/resources/fixtures/cpp/03/Counter.cpp --svg add.svg --svg-template subtrees --svg-root-type function --svg-root-property name=add --svg-max-depth 2 --svg-relations none
```

Each matching root starts at depth zero. Overlapping branches share vertices.
A folder shape marks a node with hidden direct children. The suffix `… (+K)`
counts them. Only edges with both endpoints visible can appear.

![Counter::add at depth two with the two children of the if statement folded](docs/images/counter-add-depth-2.svg)

### Diagnostics on the drawing

An error marks its AST occurrence with a red border and **!**. A warning uses
an amber border and **⚠**. These marks remain visible in AST-only mode. In a
folded branch, `block … (+1) !2 ⚠3` means one hidden immediate child containing
two errors and three warnings. The closest visible ancestor counts each hidden
report once. Errors elsewhere in the input still affect the exit status.

```sh
java -jar target/cpg-0.0.1.jar --language cpp03 specifications/cpp/03/tests/5.7-1/t_5_7_1_003.fail.cpp --json partial.json --svg partial.svg
```

This example writes both files and exits with status 1. Its diagnostic
`type.invalidDereference` marks the dereference of the literal in `1 + *2`.

## Parsing source

```java
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;

try (var parser = new Parser(Language.CPP03)) {
    var graph = parser.parse("int main() { return 0; }");
}
```

The prototype parses function prototypes and definitions, with typed parameters
whose names may be omitted. A prototype has no body, unlike a definition with
an empty block. An isolated method header can also end in `const`, which is
separate from the result type. Return statements accept names, decimal
integers, parentheses, prefix `-`, `*`, `++`, arithmetic `+`, `-`, `*`, comparisons `>`, `<`, `<=`, `==`,
logical `&&`, `||`, assignment `=`, `+=`, and conditional `?:`. The
expression tree preserves grouping and ranges without resolving names,
checking operand types, or specifying evaluation order. Available passes run
automatically in full-analysis mode. Use
`ParserConfiguration.builder(Language.CPP03).syntaxOnly().build()` to skip
analysis explicitly. Use a `StringSource` to preserve a source name, or
`parsePath` with a configured `SourceProvider`.

Blocks accept expression statements and local declarations with a built-in or
named type, a comma-separated declarator list, pointer levels, `const`, and
an optional initializer introduced by `=`. The declaration keeps the written
base type spelling and each declarator owns its own pointer levels and
initializer. A block-local `typedef int T;` records the written typedef
specifier without resolving names.

For `T * x;`, the C++ parser tries declaration and expression forms with
independent cursors. If both succeed, `cpp.ambiguousStatement` keeps both
separate subtrees for the same source range, including after JSON or cloning.
Syntax-only parsing never looks up names. Before analysis passes run, the C++03
resolver commits these alternatives when a preceding block declaration establishes
whether the identifier names a typedef or a value. Unknown names keep both parses.
Only the chosen declaration can make its name visible to later statements, and
later validation cannot reopen a choice. This is not general C++ name lookup.

Calls preserve their written shape: `f(x)` is a named call,
`object.f(x)` and `pointer->f(x)` are member calls, and `(*fp)(x)` and
`factory()(x)` are expression calls. Arguments keep their source order and
individual ranges. Syntax-only mode does not resolve the callee or emit `CALLS` edges.

Control statements include nested blocks, `if` with an optional `else`,
`for` with independently optional header clauses, and `continue`. A written
body remains a statement or block as entered. An omitted clause stays absent
in the tree, and conditions are child nodes rather than graph edges. The
syntax-only parser does not construct control-flow edges or resolve a `continue` target.

Within a recognized function body, parsing can return a partial tree.
`ErrorExpression` occupies a missing or invalid operand; `ErrorStatement`
occupies skipped statement text. Both keep a stable code, ordered message
arguments, and a physical range. JSON writes `errorParameters` as a string
array. Missing operands have zero-width ranges at
the next delimiter. Error nodes survive graph JSON and tree cloning without
a diagnostic pass. Malformed top-level function headers still fail, and
`CppParser.parse` remains available for strict low-level parsing.

An analysis pass can attach a `Diagnostic` to any problematic node through
`Writer.addDiagnostic`. The `HAS_DIAGNOSTIC` edge points from that node to a
detached diagnostic carrying its own range, phase, severity, stable code and
ordered arguments. Several diagnostics can share an anchor without becoming its
children. JSON preserves these diagnostics even when no other relation mentions
them. Full parsing also publishes syntax reports as diagnostic edges; selecting
`DIAGNOSTICS` runs the same independent pass. A syntax-only parse keeps the
original error nodes without publishing reports.

Use `DiagnosticCollector.collect(graph)` to read unformatted reports from
a prepared graph, including diagnostics from any analysis passes that already
ran. The collector does not run other passes. It reports committed syntax in
source order, skips unresolved alternatives, and avoids counting a syntax
error twice when a matching edge already exists. Use `DiagnosticMessages`
with a locale and a map from stable code to `MessageFormat` pattern to render
the same report in different wording without parsing again.

C++03 also parses named `class` definitions with fields, access labels,
and inline methods. The class's member list keeps declarations and labels in
written order: access is private before the first label and changes at each
label. Inline methods use the same nodes as top-level functions, but are
children of their class. Inline constructor definitions have no return type;
their initializer list retains each written name and argument in source order.
Syntax-only parsing does not bind initializer names to declarations or model
inheritance.

Full analysis (or selecting `SCOPES`) builds detached lexical scopes for each
translation unit and its classes, functions, constructors, blocks, and `for`
loops. A construct points to its scope through `HAS_SCOPE`; a nested scope
points outward through `PARENT_SCOPE`. `graph.scope(node)` finds the closest
scope by following syntax parents, and returns empty for syntax-only parsing.

Full analysis also indexes declarations. Select `DECLARATIONS` to run that
pass and its scope prerequisite, or select `SCOPES` to build only the scope
hierarchy. Each `DECLARES` edge connects a scope to a directly declared node;
a declaration with two declarators contributes two targets. The pass records the
physical UTF-16 point of declaration as `Properties.DECLARATION_OFFSET` when
source text is available. It neither looks up uses nor chooses an overload.

Full analysis or selecting `REFERS_TO` links simple unqualified name uses to
their declarations. The pass honors each local declaration's source position
and lexical shadowing. A constructor initializer's target names a direct class
field, while its argument expressions use ordinary lookup. Unknown and
ambiguous names remain unlinked; call resolution is separate.

Full analysis or selecting `HAS_TYPE` computes declaration, parameter and
function-result types for `int`, `bool`, `double`, `void`, simple pointers, and
visible classes. These detached nodes use `TYPE_ELEMENT` for pointer elements
and `TYPE_DECLARATION` for class identities. Syntax node descriptors do not
change, and types are shared within a run, including across translation units
when equivalent. Qualified and unresolved declaration types remain unknown.

A separate expression pass reuses those types for integer literals, name
references, supported scalar operations and pointer dereferences. An invalid
dereference produces a semantic diagnostic without rewriting the syntax or
cascading through its parents. Unknown call results do not prevent typing their arguments or independent expressions.

Initializing a `double` variable with a typed `int` expression adds a detached
`ImplicitConversion`. The declarator points to it through `HAS_CONVERSION`,
and the conversion points back to the original expression through
`CONVERSION_SOURCE`. Its `HAS_TYPE` target is the declarator's existing
`double` type. The initializer keeps its original tree position and `int`
type. Equal or unknown types do not create conversions.

Full analysis or selecting `CALLS` resolves supported direct names and typed
receivers when one visible function has an exact argument signature. A call
points to its target through `CALLS`, and reuses the target's known return type.
Nested calls are processed inside out. No implicit argument conversions,
inheritance, cv overload ranking, or indirect target resolution are attempted.
Qualified receiver types are not computed by this subset. Missing or uncertain
targets stay unlinked.

Full analysis or selecting `CONSTANTS` records a typed `CONSTANT_VALUE` for
integer literals, grouping, unary minus and pure `+`, `-` and `*` expressions.
This parser models signed `int` as 32 bits; an overflowing intermediate or
unknown operand leaves the enclosing value absent. Folding never replaces
syntax, and the graph property survives JSON without conflating zero with a
missing result.

Full analysis or selecting `CFG` builds intraprocedural control
flow. A callable definition owns one detached entry and normal exit through
`HAS_ENTRY` and `HAS_EXIT`; prototypes have neither. Follow `CFG_NEXT` for
sequencing, not `CALLS`. An unordered evaluation group's `CFG_EVALUATES`
targets are required subexpression regions, not branches or an evaluation order.
The flow resumes after the group. Follow `CFG_TRUE` and `CFG_FALSE` for branches
of `if`, `?:`, and built-in `&&` and `||`. Compound predicates carry each
outcome forward without re-testing a merged value. In a `for`, the initializer
runs once, then body completion and `continue` both flow through the nearest
loop's step (if present) and back to the test. A missing test has no false
exit. Unsupported control and recovery nodes stop a path rather than inventing
a continuation.

The language-independent `analysis.dataflow` package defines the abstract
order and join for data-flow states. Its reaching-definitions domain joins
definition sets per storage location, distinguishing an unreachable point
from a reachable point with no definitions. `ForwardDataFlow.solve` accepts
entry states, a successor function and a monotone transfer, then propagates
changes until stable. The CPG adapter follows `CFG_NEXT`, `CFG_TRUE` and
`CFG_FALSE` only. `LocalReachingDefinitions.reads` combines the CFG and name
bindings to report possible definition sites for direct local reads and
parameters. Unordered operands are conservative: the result may retain
extra possible definitions rather than assuming an evaluation order. The
analysis does not model aliasing or general calls, and publishes no DFG edges.
`readSites` also tracks explicit dot access on local objects declared outside
loops. The same field declaration has a different location on each receiver.
Unique parameterless constructors with an empty body provide definition sites
for their bound integer initializers without modeling a general call.

`DirectCallFlow.forCall` reports value origins on a single resolved direct
call boundary. It substitutes caller origins for formal parameters by
position and keeps the target's reachable returns separate. Unresolved
calls and recursive edges remain opaque. `ReceiverCallFlow.analyze` separately
reports field writes and return sources for supported direct methods on local
receivers. It instantiates each method's field effects for that receiver and
keeps incoming definitions on paths that perform no write. The prototype
accepts local-variable and integer-literal arguments and does not summarize
methods that themselves call another function.

To parse several independent translation units in one run:

```java
import com.kniazkov.cpg.tree.Project;
import com.kniazkov.cpg.tree.StringSource;
import java.util.List;

try (var parser = new Parser(Language.CPP03)) {
    var graph = parser.parseProject(List.of(
        new StringSource("main.cpp", "int main() { return 0; }"),
        new StringSource("helper.cpp", "void helper() {}")
    ));
    var project = (Project) graph.root();
    var units = project.translationUnits();
}
```

`parseProjectPaths` reads the inputs from the configured provider instead.
Units can run concurrently, but the project and its JSON preserve input order.
Named inputs keep their own source coordinates. The prototype does not resolve
headers or cross-file names.

One parser can handle concurrent calls. Supplied providers must be
thread-safe. Closing drains admitted calls and releases the shared worker
pool; graphs remain readable after closing.

## Source fragments in graph JSON

A node with a fragment has a `fragment` object:

```json
{
  "source": "src/main.cpp",
  "begin": {"line": 1, "column": 1, "offset": 0},
  "end": {"line": 1, "column": 4, "offset": 3}
}
```

The range includes its beginning but excludes its end. Line and column start at
1; column and offset count UTF-16 code units, and offset starts at 0. Equal
positions represent a real zero-length fragment. A node without a fragment
omits the entire object and passes its inherited source to its children.

Inside a fragment, omitting `source` reuses the nearest ancestor's source,
while `"source": ""` explicitly starts an unnamed source. A source change
only affects that subtree. Each detached tree starts with no inherited source,
and graph edges never carry source context.

The JSON contains no source text. Reading it restores coordinates and source
names without opening source files.

## Empty child lists in graph JSON

The writer omits empty child arrays. The reader treats an omitted child tag
declared as a list as an empty list, just like an explicit `[]`. Nonempty
arrays retain their order. Missing required singleton children are still
invalid, and explicit arrays are checked by the node's builder.

## Node type lookup

`TypeFactory.instance().resolve("call")` returns the abstract call family.
Use `node.type().isSubtypeOf(family)` to match its descendants.
`byName("namedCall")` returns a concrete type with a builder for JSON import.
Registering a descriptor publishes its ancestors together. A cycle or conflicting
name rejects the whole registration.

## Own properties of tree nodes

Each node type declares its own property keys. A `Property<T>` identifies
a property by name and Java value class. Use `node.property(key)` to read a
typed value or `node.properties()` to enumerate an immutable snapshot. A
missing value is distinct from zero or an empty string.

## Graph properties

Pass results use the same `Property<T>` keys as tree nodes but are stored
separately. `graph.property(node, key)` prefers the node's value;
`graph.properties(node)` enumerates both sources without duplicate keys.
A pass cannot write a key declared by that node's type, even if unset.
Graph builders accept immutable String, Boolean, Integer and Long values.
Concurrent writes of equal values are idempotent; a conflicting write
throws without replacing the accepted value. Build the immutable snapshot
after the passes finish.

Writing a pass result registers its description in `PropertyRegistry`.
Register the descriptions before loading JSON from another process.

## Property values in graph JSON

Own properties are written with their node, and pass results are written
in a separate section keyed by node ID. JSON strings, booleans and integers
are written without converting them to other JSON types. The reader uses the
node type or the property registry to distinguish Java `Integer` and `Long`
and check the exact range. Quoted digits are not accepted as integers.

`GraphDeserializer.deserializeOrThrow(json)` reports invalid property values
with the property name. `deserialize(json)` still returns an empty result
when the document is invalid.

## Structural parents

`graph.parent(node)` finds a node's immediate parent by instance identity in
the tree rooted at `graph.root()`. The root and nodes outside that tree have
no structural parent. The index is not a set of semantic edges and is rebuilt
when a graph is created, including after reading JSON.

Graph creation rejects cycles and repeated instances in the root tree and
reports both structural paths (with zero-based child indices). If a syntax
tree intentionally shares nodes, use `TreeCloner.clone(root)` before building
the graph and attaching analysis results. Sharing unchanged syntax between
different graphs is allowed.

## Analysis relations

The tree owns structural roles, including declaration children and explicit
initializers. The graph stores only additional relationships:

| Relation | Direction |
| --- | --- |
| `DECLARES` | Scope → each entity directly declared there, not a nested scope's declarations |
| `REFERS_TO` | Name use → the declaration resolved by name lookup |
| `CALLS` | Call site → the resolved callable declaration |
| `HAS_TYPE` | Node → its computed type |

Passes emit only established relationships; an unresolved name, call or type
does not get a placeholder edge. Two kinds of relation between the same
source and target are distinct. Repeating the exact same edge adds no copy.

On import, a legacy `DECLARES` edge from a declaration to its own child
declarator is dropped, rather than treated as scope membership. The child
remains in the tree. Obsolete relation names (`BODY`, `CONDITION`, `RETURNS`,
and `INITIALIZES`) are not accepted as analysis edges.

## Graph vertices and incoming relations

`graph.treeNodes()` enumerates only the root syntax tree; `graph.nodes()` also
includes semantic edge endpoints and nodes carrying pass results, along with
their structural descendants. Both sets are immutable and compare nodes by
instance identity. Full-graph iteration retains the snapshot encounter order.

`graph.incoming(target, relation)` returns the immutable set of source nodes
with that exact target instance and relation kind. The index is built for
each graph snapshot and does not include structural parents.

## Node identities in graph JSON

Each node instance is defined once, either in the root tree or in a detached
component. IDs are local to the document. Edges and pass properties refer to
those definitions by ID; repeated references share the same restored object.
Different IDs keep same-named nodes separate. Unknown IDs and duplicate
definitions are rejected, even when the duplicate text is identical.
Semantic cycles are valid and do not create structural parent links.

## Concurrent graph construction

Set the root before launching analysis passes. Passes can add outgoing
edges and graph properties concurrently, including to the same node.
Duplicate edges and repeated equal property values are idempotent.
A different value for an existing property fails without replacing it.
Call `create()` only after all writers finish. The resulting graph and its
indexes do not change if the builder is edited later.

## Publishing a group of analysis passes

The `com.kniazkov.cpg.analysis` package contains the separate `Pass` and
`Writer` interfaces and the `GraphPassGroup` runner. The graph package only
stores and builds snapshots; it does not depend on the analysis package.

Use `GraphPassGroup.run(input, passes, executor)` for independent passes.
Each pass reads the same immutable input and writes edges and properties
through a write-only handle valid only during that pass. The group returns
a new snapshot after all passes succeed; a failure leaves the input intact
and permits a retry from the same graph.

A successful non-empty group copies graph data twice: into the shared
builder and into the published snapshot. Syntax nodes are reused. The JSON
writer orders newly encountered detached vertices by pass list and then by
each pass's write order; thread completion order never decides their IDs.

## Editing a syntax tree with analysis results

Use `analysis.GraphTreeReplacer.replace(graph, replacements)` to change the
syntax tree, not `edit().setRoot(...)`, which copies the existing graph data.
An unchanged root returns the same graph. A changed root preserves shared
syntax nodes and their own properties and fragments, rebuilds the parent
index, and starts with no derived edges, properties or diagnostic markers.
Detached analysis vertices are not carried over. This conservative policy
also invalidates results on reused nodes: their dependencies may have changed.
Rerun the needed passes on the new snapshot. An invalid replacement publishes
nothing and leaves the input untouched.

## Specification statement tests

Run from the repository root on JDK 21:

```sh
mvn -B test                    # ordinary unit tests
mvn -B -Pspec-statements test   # specification groups and their harness smoke test
mvn -B -Pall-tests test         # both
```

The shared runner discovers corpora at
`specifications/<language>/<version>/meta/paragraphs.jsonl` with published
statement files under the same corpus's `statements/` directory. Adding a
corpus under this layout does not require new tags or Maven profiles.

In one JUnit class for a statement, use the class-level
`com.kniazkov.cpg.coverage.Statement` annotation, for example
`@Statement(corpus = "cpp/03", id = "6.5.3/1", title = "The for Statement")`.
Use the exact English Markdown heading and list outstanding requirements
in English in the optional `missing` array. Give each scenario a separate
test name. The runner validates and prints each group by **corpus and
locator**: identical locators in different corpora are independent.

Harness fixtures use the `spec-fixture` tag and are excluded from real
statement tests and language coverage.

The statement run writes `target/statement-coverage.json` before reporting
failures to Maven. It includes every published locator, scenario outcomes
and outstanding requirements, plus totals per corpus and section (and
language/library divisions for C++03). Exclusions are counted separately.
The percentage is fully covered locators divided by published locators,
not the proportion of passing test methods or compiled examples.

No successful scenario means **Uncovered**. Some success with a failure,
skip, abort, unrun test, or listed requirement means **Partial**. **Full**
requires at least one successful scenario and no gaps.

In GitHub Actions, **Analyzer statement coverage** runs separately from
corpus structure validation and ordinary Java tests. Its job summary lists
coverage totals, covered locators and gaps. The `statement-coverage` artifact
contains the full current report, the baseline report and change list when
available, and an unabridged Markdown summary. If a statement scenario fails,
the workflow stays red and still publishes the report. If failure happens
before a report can be generated, the summary points to the test logs.

A pull request compares against its base revision. A push compares against
its previous tip, or the first parent on the initial push of a branch.
The workflow explicitly identifies revisions that predate reporting. Deltas
use the corpus and locator together and distinguish added or lost checks
from changed coverage states and changes to the published inventory.

To render the same summary locally, put copies of the Maven report in a
directory as `current.json` and, optionally, `baseline.json`, and run
`python3 .github/scripts/statement_coverage_summary.py <report-directory>`.
Run the comparison and acceptance regression tests with
`python3 -B -m unittest discover -s .github/scripts`.

The C++03 preprocessor has an additional exact 48-statement acceptance gate:
`python3 .github/scripts/verify_cpp03_preprocessor.py target/statement-coverage.json`.
See [preprocessor acceptance (English)](docs/cpp03-preprocessor.md#reproducible-acceptance-of-the-48-preprocessing-statements)
and [приёмка препроцессора (русский)](docs/cpp03-preprocessor.ru.md#воспроизводимая-приёмка-48-утверждений-препроцессора)
for the public API and packaged CLI/SVG sample, CI artifact comparison at the
same revision, and post-merge acceptance procedure.

The next C++03 declarations/types/name-lookup stage starts from the
[graph contracts and target profile (English)](docs/cpp03-contracts.md) and
[контракты графа и профиль цели (русский)](docs/cpp03-contracts.ru.md),
with archived baseline graphs and the historical 332-statement inventory.
See also [source text and tokens (English)](docs/cpp03-lexical.md) and
[исходный текст и токены (русский)](docs/cpp03-lexical.ru.md) for the
basic character set, initial translation phases, and physical source ranges.
See also [literals and typed constants (English)](docs/cpp03-literals.md) and
[литералы и типизированные константы (русский)](docs/cpp03-literals.ru.md).

## In-memory parser inputs

Parser input preparation does not require a working directory, a compilation
database, or an SDK. Use an unnamed string, a named string, or an existing
resource in an in-memory store:

```java
import com.kniazkov.cpg.parser.SourceInputs;
import com.kniazkov.cpg.parser.SourceProvider;
import java.util.Map;

var unnamed = SourceInputs.fromText("int x;");
var named = SourceInputs.fromText("example.cpp", "int x;");
var resources = SourceProvider.inMemory(Map.of("virtual/example.cpp", "int x;"));
var source = SourceInputs.fromPath("virtual/example.cpp", resources).orElseThrow();
var text = source.text();
```

An empty resource is a present source. A missing resource is an empty
`Optional`, and a read failure is an `IOException`. Providers are shared by
parallel reads and must be thread-safe; the in-memory provider snapshots its
input map and matches paths exactly. The provider does not choose which paths
to try for an include.

## Parser configuration

Select the language when creating a builder. The default requests all
analysis results available for that language. Select only the categories you
need, or use syntax-only mode to request no analysis passes.

```java
import static com.kniazkov.cpg.analysis.AnalysisResult.CALLS;
import static com.kniazkov.cpg.analysis.AnalysisResult.HAS_TYPE;

import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.ParserConfiguration;

var defaults = ParserConfiguration.builder(Language.CPP03).build();
var selective = ParserConfiguration.builder(Language.CPP03)
    .maxWorkers(2).analysis(CALLS, HAS_TYPE).build();
var syntax = ParserConfiguration.builder(Language.CPP03).syntaxOnly().build();
```

The worker limit defaults to the processor count. Diagnostics default to
`DiagnosticLevel.INFO` (all levels), and the default provider resolves no
external paths. A diagnostic threshold does not change analysis selection.
The last mode setter wins; `fullAnalysis()` restores the default mode.
Built configurations are immutable and unaffected by later builder edits.

### Publishing prepared data-flow facts

`DataFlowPass` accepts prepared source-to-consumer facts. Its five flow relations
describe initialization, reads, writes, actual-to-formal arguments, and returns.
Use `Relation.isDataFlow()` to traverse only propagation edges; `DataFlowPass.sources`
returns a consumer's immediate predecessors. A contextual endpoint has its own
detached identity and exposes its origin, invocation, and receiver, when present,
through `FLOW_ORIGIN`, `FLOW_CALL`, and `FLOW_RECEIVER`. These provenance links
are not value dependencies. Full parsing computes and publishes DFG facts
after call resolution and CFG construction.
Selecting `DFG` pulls those prerequisites in; selecting only `CALLS` and
`HAS_TYPE` does not run CFG or DFG. Syntax-only parsing runs neither.
