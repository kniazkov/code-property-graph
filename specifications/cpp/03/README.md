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

The checked-in [inventory](meta/progress.md) distinguishes published
statements from recorded exclusions. Corpus examples are not evidence that
the CPG implements the corresponding language features.

## Validate and export the inventory

From the repository root:

```sh
python specifications/cpp/03/tools/check_coverage.py --index-out /tmp/cpp03-index.json
python -m unittest discover -s specifications/cpp/03/tools -p test_check_coverage.py -v
```

The check reconciles manifest locators with Markdown and example paths in
both directions. The JSON index contains only published locators with their
English titles, statement paths, and example IDs and paths; the summary
also reports exclusions. Example IDs are unique across the corpus and
resolve directly inside the locator's directory (for example
`tests/5.3-1/t_5_3_1_001.cpp`). The `.fail.cpp` suffix denotes a negative
example; supporting headers are not separately counted as examples.
The second command includes the synthetic collision between `5/3` and
`5.3/1` and a unique example moved to the wrong directory.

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

## JUnit statement suite

From the repository root, on JDK 21:

```sh
mvn -B test                       # ordinary unit tests
mvn -B -Pcpp03-statements test     # statement groups and their harness smoke test
mvn -B -Pall-tests test            # both
```

Put each statement's scenarios in one JUnit class in `com.kniazkov.cpg` or
a subpackage. Annotate the class with
`com.kniazkov.cpg.coverage.Statement`: use the published locator as `id`
and copy the exact English Markdown heading into `title`. Describe any
requirements not yet checked in the English `missing` list. Give each
scenario a distinct test name. One locator may have several scenarios, but
not several annotated classes.

The dedicated suite validates groups before running them and prints the
locator, title and outstanding requirements once per group. Harness
fixtures are tagged `cpp03-fixture`, run separately, and are never counted
as language coverage. No C++03 language groups are implemented by the
harness itself.
