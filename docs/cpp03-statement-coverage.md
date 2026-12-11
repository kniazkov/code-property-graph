# C++03 statement coverage

This convention defines the planned analyzer test suite and coverage report
for [issue #1](https://github.com/kniazkov/code-property-graph/issues/1).
The annotation and report generator still need to be implemented.

## Writing a test group

Keep statement tests in a separately runnable suite. Group the tests for one
published [statement](../specifications/cpp/03/statements/) under one
class-level `@Statement`. Copy `id` from the Locator and `title` from the
Markdown heading. Use both as the group label in reports. Give each test a
distinct scenario name. Write all code, comments and messages in English.

For example, a group for [6.5.3/1 The for Statement](../specifications/cpp/03/statements/6.5.3-1.md)
that already checks the normal loop flow could look like this (test bodies omitted).

```java
@Statement(
    id = "6.5.3/1",
    title = "The for Statement",
    missing = {
        "Check that continue runs the iteration expression before the next condition test.",
        "Check that the initializer and condition share a declarative region."
    }
)
class ForStatementTest {
    // Scenario 1 checks that initialization runs once before the first condition test.
    // Scenario 2 checks the back edge and the exit on a false condition.
}
```

Check observable analyzer results such as tree structure, resolved names, graph
edges or diagnostics. Parsing a sample that contains a loop does not establish
how `continue` behaves. Add a test that follows the control-flow edge from
`continue` to the iteration expression, then remove the corresponding entry
from `missing`. Keep the scope entry until its own checks are in place.

## Counting coverage

Review the tests against the full statement before clearing `missing`.
Use `missing = {}` when every requirement has a check. A passing test run
alone cannot establish that the list is complete.

| Status | Evidence |
| --- | --- |
| Uncovered | No passing check for the statement. |
| Partial | Some checks pass, but requirements remain or some tests failed or were skipped. |
| Full | All requirements are checked, `missing` is empty, and at least one test ran with all tests passing. |

Compute **100 × fully covered IDs / published IDs** for each section and for
the whole corpus. Count each ID once regardless of the number of tests.
Use the [manifest](../specifications/cpp/03/meta/paragraphs.jsonl) to include
statements with no tests. List excluded entries separately.

Validate IDs and titles against the corpus in CI. Show outstanding requirements
once per group, alongside any failed or skipped scenarios. Report language
and library totals separately and highlight changes since the base revision.
