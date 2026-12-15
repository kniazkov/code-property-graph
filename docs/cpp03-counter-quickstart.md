# C++03 prototype: query the Counter graph

The prototype takes C++ source in memory and returns an immutable graph. It
does not run the program or invoke a C++ compiler, external parser, or SDK.

## Reproduce from a clean checkout

Open a clean checkout of this repository, select JDK 21, and run these
commands at the repository root. Maven needs access to its dependencies on
the first run.

```sh
java -version
mvn -version
mvn -B test
mvn -B -Dtest=CounterQuickstartTest test
mvn -B -Pspec-statements test
mvn -B -Pall-tests test
```

The focused command runs the complete [Java example](../src/test/java/com/kniazkov/cpg/parser/cpp/CounterQuickstartTest.java)
on the shared [Counter.cpp](../src/test/resources/fixtures/cpp/03/Counter.cpp)
fixture, exactly the reference program from the [prototype checklist](https://github.com/kniazkov/code-property-graph/issues/3).
It prints:

```text
CALLS: add; if has distinct outcomes: true; i is a source of get(): true; i starts at -1
```

## Parse once and query

The runnable example loads the fixture text into a named `StringSource`.
Use the following modes depending on which graph facts you need:

```java
Graph graph;
try (var parser = new Parser(Language.CPP03)) {
    graph = parser.parse(new StringSource("Counter.cpp", text));
}
var selective = ParserConfiguration.builder(Language.CPP03)
    .analysis(AnalysisResult.CALLS).build();
var syntaxOnly = ParserConfiguration.builder(Language.CPP03).syntaxOnly().build();
```

The default runs all available analysis. Construct a `Parser` with
`selective` to resolve supported calls without building CFG or DFG;
prerequisites such as name and type analysis are selected automatically.
Use `syntaxOnly` to keep the written tree (including recoverable error nodes)
without analysis edges. The immutable graph remains queryable and serializable
after the parser releases its workers.

The example locates `addCall` in the `for` body, `getCall` in the return
expression, and `counter` in the `for` initializer using their syntax roles.
Its `targets` helper filters `graph.edges(node)` by one exact relation:

```java
var add = (Function) targets(graph, addCall, Relation.CALLS).getFirst();
var branch = (If) add.body().statements().getFirst();
var taken = targets(graph, branch.condition(), Relation.CFG_TRUE);
var notTaken = targets(graph, branch.condition(), Relation.CFG_FALSE);
var sources = dataSources(graph, getCall);
var start = graph.property(counter.initializer().orElseThrow(),
    Properties.CONSTANT_VALUE).orElseThrow();
```

- `CALLS` leads to `Counter.add`. The false edge from its predicate goes to
  the normal exit; the true edge starts evaluation of the update.
- `dataSources` repeatedly calls `graph.incoming(node, relation)` on DFG
  relations only (`relation.isDataFlow()`), with a visited set to handle the
  loop. Going backwards from `c.get()` reaches a receiver-specific field update,
  the contextual `n`, the actual argument `i`, and the counter declaration.
  The analysis also retains paths on which the field was not updated.
  `FLOW_ORIGIN`, `FLOW_CALL`, and `FLOW_RECEIVER` explain what a detached
  occurrence represents; they are not value dependencies.
- The typed `CONSTANT_VALUE` of the initializer is `-1`. This is not a
  computed runtime result for `main`.

The [integration tests](../src/test/java/com/kniazkov/cpg/parser/cpp/CppCounterIntegrationTest.java)
also cover unknown callees, receiver separation, and queries after JSON restore.

## What is covered

Run the specification profile above and inspect
`target/statement-coverage.json`. GitHub Actions publishes the same facts in
the **Analyzer statement coverage** job summary and `statement-coverage`
artifact. The [README's statement-testing section](../README.md#specification-statement-tests)
explains grouping, outstanding requirements, and coverage calculation.
The current prototype's four initial groups are:

| C++03 locator | Status | Test and limit |
| --- | --- | --- |
| [5.7/1](../specifications/cpp/03/statements/5.7-1.md) | Full | [Additive expressions](../src/test/java/com/kniazkov/cpg/parser/cpp/CppAdditiveGrammarStatementTest.java): all normalized rules and all three corpus fixtures. |
| [6.5.3/1](../specifications/cpp/03/statements/6.5.3-1.md) | Partial | [For statement](../src/test/java/com/kniazkov/cpg/parser/cpp/CppForGrammarStatementTest.java): CFG and counter visibility; condition declarations and runtime sum are not tested. |
| [12.6.2/1](../specifications/cpp/03/statements/12.6.2-1.md) | Partial | [Constructor initializers](../src/test/java/com/kniazkov/cpg/parser/cpp/CppCtorInitializerStatementTest.java): field and parameter binding; bases, unknown-target rejection, qualified names, and runtime initialization are not tested. |
| [5.17/7](../specifications/cpp/03/statements/5.17-7.md) | Partial | [Compound assignment](../src/test/java/com/kniazkov/cpg/parser/cpp/CppCompoundAssignmentStatementTest.java): local and field `+=`; pointer/type constraints, other operators, complex lvalues, and runtime arithmetic are not tested. |

Coverage is per published paragraph of the stated corpus, not language
conformance. C++03 language and library divisions are reported separately.
The parser has no general preprocessing, include resolution, cross-file
lookup or compilation database. The prototype does not implement inheritance,
virtual dispatch, templates, the standard library, or general pointer
aliasing and call effects. Java, AscendC and the broader corpus are tracked
in the [project roadmap](https://github.com/kniazkov/code-property-graph/issues/1).
