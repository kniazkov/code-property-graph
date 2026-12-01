# Clause 1 Report — General

- Date: 2026-12-01
- Clause: 1 General
- Sections: 25
- Paragraph-level rows: 62
- Published statements: 30
- Excluded units: 32
- Test files: 32
- Result: all runtime tests pass; all compile-fail tests fail as expected

## Published statements

| Section | Statements |
|---|---|
| 1.3.1 | 1 |
| 1.4 | 8 |
| 1.7 | 1 |
| 1.8 | 5 |
| 1.9 | 15 |

## Exclusions

| Reason | Count |
|---|---:|
| `terminology-only` | 13 |
| `informative` | 9 |
| `note` | 4 |
| `non-testable` | 2 |
| `reference` | 2 |
| `terminology` | 2 |

The excluded units are definitions, references, notes, and document-structure
text. They are recorded in `meta/paragraphs.jsonl` with a reason.

## Checks

- `check_statement.py`: OK
- `check_coverage.py`: OK
- `check_similarity.py`: no overlap at or above eight words
- `extract_structure.py --check`: OK
- `g++ -std=c++03 -Wall -Wextra -pedantic`: 48 passing tests, 6 expected
  compile failures

## Open items

- Legal review of this batch is pending.
- Clause 1 includes several non-testable scope and terminology units; their
  exclusion reasons are recorded in the manifest.
