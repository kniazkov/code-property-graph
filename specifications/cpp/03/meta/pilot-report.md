# Pilot Report

- Date: 2026-12-01
- Scope: 20 statements plus 1 excluded note
- Template: v1.0
- Manifest: `meta/paragraphs.jsonl`

## Coverage by class

| Class | Statements |
|---|---:|
| `behavior` | 9 |
| `implementation-defined` | 2 |
| `library-signature` | 2 |
| `undefined` | 1 |
| `diagnostic` | 1 |
| `unspecified` | 1 |
| `syntax` | 1 |
| `definition` | 1 |
| `library-effect` | 1 |
| `complexity` | 1 |
| **Total published** | **20** |

Excluded supporting material: 1 note (`1.7/2`).

## Test results

- Executable test files: 23
- Passing runtime tests: 20
- Expected compile-fail tests: 3
- Compiler: `g++ -std=c++03 -Wall -Wextra -pedantic`
- Result: all passing tests pass; all compile-fail tests fail as expected.

## Measured velocity

- New statement files authored: 19
- Existing pilot statement reused: 1
- Authoring window measured from first to last new statement file: about 8
  minutes
- Observed rate: about 2.4 new statements per minute in this tool-assisted
  session
- Test files authored: 22 new files (plus the existing pilot test)

This rate is a tool-assisted lower bound, not a human baseline. Human technical
and legal review is expected to dominate the schedule.

## Findings

- The similarity gate caught an 8-word overlap in the first pilot statement and
  a 15-word overlap in the subscripting statement; both were rephrased and now
  report zero overlap.
- The locator rule needed one synthetic section-level locator: the unnumbered
  definition `1.3.1` is recorded as `1.3.1/0`.
- Compile-fail tests are practical for diagnostic and syntax statements.
- The counting-allocator test gives an observable check for the constant-time
  `basic_string::swap` requirement.

## Open items

- Legal review of this new batch is still pending.
- The next batches should be sized by review capacity, not authoring speed.
- The test runner should be extended to distinguish runtime tests from
  compile-fail tests in CI.
