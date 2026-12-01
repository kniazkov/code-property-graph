# C++03 Specification Corpus

This directory contains the reworked, independently written statements for the
C++03 specification and the plan that governs their production.

## Layout

- `C++03_PLAN.md` — scope, licensing rules, template, workflow, test strategy,
  coverage model, and the full transformation checklist.
- `statements/` — one Markdown file per paragraph or atomic statement.
- `tests/` — executable tests linked to statements through the manifest.
- `meta/` — paragraph manifest, glossary, coverage reports, and review logs.
- `tools/` — documentation tooling for structure, template, similarity, and
  coverage checks.

## Status

The corpus is under construction. The 20-statement pilot is complete; see
[`meta/pilot-report.md`](meta/pilot-report.md).

## Source and licensing

The original specification is not included or redistributed. All statements are
original restatements produced under the independent-restatement rules in
`C++03_PLAN.md`.

- Statements: CC BY 4.0. See [`LICENSE.md`](LICENSE.md).
- Tests and tools: MIT. See the repository root `LICENSE`.
- The first legal review is pending; see [`meta/review-log.md`](meta/review-log.md).

## Contributing

Follow the statement template and the checklist in `C++03_PLAN.md`. Do not copy
source text, examples, tables, or grammar blocks.
