# Glossary

Version: **1.0**, frozen on 2026-12-01. Changes require a new version and a
review of the affected statements.

## Corpus terms

- **Corpus** — the complete set of published statement files and their tests.
- **Paragraph** — the smallest numbered unit in the source, written as
  `clause.paragraph` (for example, `5.7/5`). It is the only locator allowed in a
  statement.
- **Statement** — one atomic, independently testable normative claim.
- **Atomic statement** — a statement that expresses one requirement, permission,
  prohibition, definition, or guarantee.
- **Locator** — the paragraph number under `Locator`. No page, line, anchor, or
  document identifier is used.
- **Paraphrased statement** — original prose that preserves the meaning,
  modality, quantifiers, and scope of the source paragraph.
- **Normalized rules** — numbered rules with explicit inputs, preconditions, and
  expected results.
- **Test vector** — a described input and expected result. Executable tests live
  in `tests/`.
- **Coverage** — a statement is covered when it has a statement file, at least
  one test vector, at least one implemented test, and a passing traceability
  check.
- **Triage** — the decision for a paragraph: split into statements, mark as
  supporting material, or mark as terminology.
- **Supporting material** — notes, examples, rationale, and informative annexes.
  It is not published as a statement.
- **Related statements** — links from one statement to other statements in this
  corpus, each with a stated reason.
- **Dependency graph** — the directed graph formed by `Related statements`
  links.
- **Terminology-only** — a definition that is not independently testable and is
  not referenced by any tested statement; it is excluded with a rationale.
- **Source snapshot** — the fixed source version identified by its internal
  checksums.
- **Similarity gate** — the check that flags a contiguous run of eight or more
  words shared with the source.
- **Legal review** — the human review of originality, similarity flags, licensing
  notices, and source hygiene.

## Statement classes

- **`behavior`** — a required observable result.
- **`diagnostic`** — the program is ill-formed and the implementation must
  diagnose it.
- **`undefined`** — behavior is undefined outside the stated domain.
- **`implementation-defined`** — the implementation chooses and documents a
  behavior.
- **`unspecified`** — any value from an allowed set is permitted.
- **`syntax`** — a grammar production or well-formedness rule.
- **`library-signature`** — a declared entity, type, or overload set.
- **`library-effect`** — effects, returns, throws, or postconditions.
- **`complexity`** — an asymptotic or operation-count guarantee.
- **`definition`** — terminology used by other statements; covered indirectly
  through a tested statement.
