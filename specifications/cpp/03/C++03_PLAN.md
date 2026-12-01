# C++03 Specification Rework Plan

## 1. Purpose

This plan describes how to turn the supplied C++ specification into a complete,
publishable set of independently written statements, each covered by tests.

The result is not an edited copy of the specification. It is a new corpus of
short, self-contained statements that preserve the technical meaning of the
source while using original wording, original examples, and original test
vectors.

The plan covers documentation work only. Parser implementation is out of scope.

## 2. Source and scope

- Source: the supplied N1638 working draft (11 April 2004), treated as a fixed
  snapshot.
- Structural size: 945 numbered sections plus 5 annexes (950 inventory rows).
- Paragraph inventory: 3,869 numbered paragraphs in clauses 1–27. Another 92
  sections have no numbered paragraphs and may need a synthetic `/0` locator if
  they contain normative text.
- Planning assumption: 8,000–12,000 atomic statements. This estimate will be
  replaced by measured data after the pilot.
- The source files must not be redistributed with the published corpus. Keep
  them outside the public repository or in a local, ignored directory.

## 3. Legal and licensing constraints

These constraints are mandatory for every published statement.

1. **No verbatim text.** Do not copy sentences, sentence fragments, tables,
   examples, or grammar blocks from the source into a statement file.
2. **Independent restatement.** Read the source paragraph, record only the
   underlying facts and constraints in neutral notes, then write the statement
   without the source text open.
3. **Original examples.** Every code example must be newly written for this
   project. Do not adapt a source example by renaming identifiers.
4. **Original test vectors.** Test inputs and expected results must be designed
   independently, even when the source contains an example.
5. **Meaning preservation.** The rewrite must not add, remove, weaken, or
   strengthen a requirement. Modality, quantifiers, scope, and exceptions must
   survive the rewrite.
6. **Similarity gate.** Flag any statement containing a contiguous run of eight
   or more words that also appears in the source. Resolve every flag manually.
7. **Legal review.** Before a batch is published, a reviewer checks the batch
   for close paraphrase, copied structure, and copied examples. This plan is not
   legal advice; obtain a license review before the first public release.
8. **Source hygiene.** Do not commit the PDF, HTML, or text source, page images,
   or extracted source text to the public repository.

## 4. Definitions

- **Paragraph**: the smallest numbered unit in the source, identified as
  `clause.paragraph` (for example, `5.7/5`). This is the only locator allowed in
  a statement.
- **Statement**: one atomic, independently testable normative claim. A
  paragraph may produce zero, one, or many statements.
- **Supporting material**: notes, examples, rationale, and informative annexes.
  Supporting material is not published as a statement.
- **Coverage**: a statement is covered when it has a statement file, at least
  one test vector, at least one implemented test, and a passing traceability
  check.
- **Triage**: the decision for every paragraph: split into statements, mark as
  supporting material, or mark as terminology.

## 5. Unit of work and identifiers

- One statement per file.
- File name: the paragraph number with `/` replaced by `-`, for example
  `statements/5.7-5.md`.
- If a paragraph yields multiple statements, append a stable suffix:
  `5.7-5.1.md`, `5.7-5.2.md`, and so on.
- If a normative block has no printed paragraph number, bind it to the nearest
  numbered paragraph. If the section has no numbered paragraphs, use the section
  number with a `.0` suffix.
- Do not add page numbers, line numbers, anchors, section titles, document
  identifiers, or links to the source document to statement files.
- Links to other statements are allowed only in the `Related statements`
  section. They must point to statement files in this corpus, never to the
  source document.
- The only locator inside a statement is the paragraph number under `Locator`.

## 6. Statement template

Template version: **1.0**, frozen on 2026-12-01. Any change to the template
requires a new version and a review of the affected statements.

Every statement file follows this shape:

```markdown
# <Short descriptive title>

## Locator

Paragraph **<clause.paragraph>**.

## Paraphrased statement

<One or more paragraphs of original prose. Preserve modality and scope.>

## Normalized rules

<Numbered, testable rules. Define inputs, preconditions, and results.>

## Example

```cpp
<Original example.>
```

## Test vectors

| # | Input | Expected result |
|---|---|---|
| T1 | ... | ... |

## Notes for parser and tests

- <Boundary conditions, undefined-behavior handling, exclusions.>

## Related statements

- [<clause.paragraph>](<file>.md) — <one-line reason for the link>.
```

Rules for the template:

- Keep the title short and descriptive.
- Use only the paragraph number as the locator.
- Do not include a verbatim quotation.
- Do not include a "source", "reference", "see also", or "history" section.
- Test vectors describe intent; executable tests live in the test tree.
- `Related statements` contains links only to other statement files in this
  corpus. Use the target's paragraph number as the link text and a relative
  path as the target.
- Each link states why it exists: dependency, prerequisite, exception, or
  contrast. Do not add links without a reason.
- Links are directional and need not be reciprocal. The dependency graph should
  be acyclic; if a cycle is unavoidable, document the reason in both statements.
- Every link must resolve. Dangling links fail CI.

## 7. Statement classification

Classification table version: **1.0**, frozen on 2026-12-01. Changes require a
new version and a review of the affected statements.

Every statement receives exactly one class in the internal manifest:

| Class | Meaning | Typical test |
|---|---|---|
| `behavior` | Required observable result | Runtime assertion |
| `diagnostic` | Program is ill-formed; implementation must diagnose | Compile-fail test |
| `undefined` | Behavior is undefined outside the stated domain | Boundary test plus sanitizer or compile-fail witness |
| `implementation-defined` | Implementation chooses and documents a behavior | Parameterized/self-consistency test |
| `unspecified` | Any value from an allowed set is permitted | Membership test |
| `syntax` | Grammar production or well-formedness rule | Accept/reject parser test |
| `library-signature` | Declared entity, type, or overload set | Compile-time test |
| `library-effect` | Effects, returns, throws, or postconditions | Runtime test |
| `complexity` | Asymptotic or operation-count guarantee | Instrumented counter test |
| `definition` | Terminology used by other statements | Indirect coverage through a tested statement |

Notes and examples are supporting material and are not statements. A
`definition` is covered indirectly: it must be referenced by at least one tested
statement, or it is marked `terminology-only` with a rationale.

## 8. Workflow per paragraph

1. **Locate.** Open the paragraph and identify its numbered sub-units.
2. **Triage.** Decide whether it is normative, terminology, or supporting
   material. Record the decision in the manifest.
3. **Split.** Divide the paragraph into atomic claims. Split on independent
   `shall`, `shall not`, `may`, `undefined`, `implementation-defined`, and
   library contract clauses.
4. **Extract facts.** Write neutral bullet notes: preconditions, actors,
   actions, results, exceptions, and boundaries. Do not copy sentences.
5. **Restate.** Close the source. Write the statement from the notes in original
   prose.
6. **Normalize.** Convert the prose into numbered rules with explicit inputs and
   expected results.
7. **Illustrate.** Write an original example if it clarifies the rule.
8. **Design tests.** Add positive, boundary, negative, and type/compile vectors
   as applicable.
9. **Relate.** Add a `Related statements` section with links to the statements
   this one depends on, refines, contrasts with, or is an exception to. Give a
   reason for every link.
10. **Review.** Technical review checks meaning; legal review checks originality.
11. **Register.** Add the statement, its related targets, and its test IDs to the
    manifest.
12. **Verify.** Implement the tests, run them, and update coverage, including
    link and dependency checks.

## 9. Test strategy

- **Traceability.** Every statement has at least one test ID. Every test ID
  points back to exactly one statement.
- **Positive cases.** The ordinary, documented use of the rule.
- **Boundary cases.** First and last valid inputs, empty ranges, one-past-the-end
  positions, zero and maximum counts.
- **Negative cases.** Ill-formed programs use compile-fail tests. Do not assert
  exact diagnostic wording.
- **Undefined behavior.** Never compare the result of an undefined expression.
  Use a boundary test for the last defined case, plus a sanitizer run or a
  compile-fail witness where possible. Record why a case cannot be executed.
- **Implementation-defined behavior.** Test that the implementation documents a
  choice and behaves consistently with that documentation.
- **Unspecified behavior.** Test only membership in the permitted set.
- **Complexity.** Use instrumented allocators, comparators, or operation
  counters; avoid wall-clock assertions.
- **Library signatures.** Use compile-time checks and overload-resolution tests.
- **Test language.** Use a C++03-conforming mode (`-std=c++03` or equivalent)
  for behavior tests. Use a separate modern-compiler harness only for
  compile-fail and sanitizer infrastructure, and document the deviation.

Test naming convention: `t_<clause>_<paragraph>_<sequence>`, for example
`t_5_7_5_001`.

## 10. Repository layout

```text
/
  README.md
  C++03_PLAN.md
  LICENSE.md
  LICENSES/
    CC-BY-4.0.txt
  statements/
    5.7-5.md
    ...
  tests/
    5.7-5/
      t_5_7_5_001.cpp
      ...
  meta/
    sections.jsonl        # one row per numbered section and annex
    paragraphs.jsonl      # one row per paragraph, internal
    glossary.md           # frozen terminology
    coverage.md           # generated coverage report
    review-log.md         # technical and legal sign-offs
  tools/
    extract_structure.py  # headings and paragraph inventory
    new_statement.py      # create a statement skeleton
    check_statement.py    # template and locator validation
    check_similarity.py   # source-overlap detection
    check_coverage.py     # statement-to-test traceability
```

The manifest is internal metadata. Statement files remain clean and contain only
the paragraph locator and links to other statements.

## 11. Manifest and coverage tracking

`meta/sections.jsonl` has one record per numbered section and annex:

```json
{"order":1,"section":"1","title":"General","anchor":"intro","kind":"clause","normative":true,"status":"untriaged"}
```

`meta/paragraphs.jsonl` has one record per paragraph:

```json
{"paragraph":"5.7/5","class":"behavior","status":"published","file":"statements/5.7-5.md","related":["5.7/4"],"tests":["t_5_7_5_001","t_5_7_5_002"],"review":"approved","similarity":"pass"}
```

Allowed statuses:

`untriaged` → `triaged` → `drafted` → `reviewed` → `tested` → `published`

or `excluded` with a reason (`note`, `example`, `informative`, `duplicate`,
`terminology-only`).

Coverage report requirements:

- Every numbered section and annex has a row in `meta/sections.jsonl`.
- Every paragraph is triaged in `meta/paragraphs.jsonl`.
- Every normative paragraph is either published or explicitly excluded.
- Every published statement has at least one passing test.
- No test references a missing statement.
- No statement has an empty locator or a non-numeric locator.
- Every `Related statements` link resolves to an existing statement file.
- Every related target is recorded in the manifest, and every manifest
  `related` entry appears in the statement's `Related statements` section.
- The dependency graph is reported; unresolved cycles are listed with their
  justification.

## 12. Tooling and CI gates

The documentation build must fail if any of the following is true:

1. A statement file is missing a required section.
2. A statement has zero or more than one locator.
3. A locator is not a paragraph number.
4. A statement contains a verbatim quotation block.
5. A statement has no test vector.
6. A published statement has no test ID in the manifest.
7. A test ID references a missing statement.
8. A paragraph has no manifest row.
9. A similarity check reports an unresolved eight-word overlap.
10. A coverage report shows a normative paragraph without coverage.
11. A `Related statements` link is dangling, points outside the corpus, or has
    no stated reason.
12. A manifest `related` entry and the statement's `Related statements` section
    disagree.

The similarity checker tokenizes prose, ignores code identifiers, and reports the
longest contiguous overlap with the source. Every report is reviewed manually;
the tool is a filter, not a legal decision.

Source-dependent gates (section inventory and similarity) require the local
source snapshot. Public CI skips them when the snapshot is absent and reports
the skip. Release CI must run them with the snapshot present.

## 13. Phased rollout

The section counts below come from the supplied document structure.

| Phase | Scope | Sections | Exit criterion |
|---|---|---:|---|
| 0 | Infrastructure and pilot | 20 statements | Template frozen; velocity measured |
| 1 | Foundations, clauses 1–4 | 95 | All paragraphs triaged; pilot classes represented |
| 2 | Core language I, clauses 5–9 | 103 | Expressions, statements, declarations, classes covered |
| 3 | Core language II, clauses 10–16 | 129 | Templates, exceptions, preprocessing covered |
| 4 | Library foundations, clauses 17–20 | 156 | Library conventions and utilities covered |
| 5 | Library components, clauses 21–27 | 462 | Containers, algorithms, numerics, I/O covered |
| 6 | Annexes A–E | 5 | Normative annex content covered; informative annexes excluded with rationale |
| 7 | Audit and release | all | 100% triage, coverage, and legal sign-off |

### Phase 0: pilot

Select 20 paragraphs that exercise every statement class:

- a simple behavior rule;
- a diagnostic rule;
- an undefined-behavior rule;
- an implementation-defined rule;
- a syntax production;
- a library signature;
- a library effect;
- a complexity guarantee;
- a definition;
- a note or example that must be excluded.

The pilot calibrates the template, the similarity threshold, the test harness,
and the effort estimate. Do not start a large batch before the pilot is signed
off.

### Batch discipline

Process one clause at a time. Within a clause, process paragraphs in numeric
order. Do not interleave drafting and test implementation across clauses; finish
a clause's statements, tests, and coverage report before moving on.

## 14. Roles and reviews

| Role | Responsibility |
|---|---|
| Extractor | Triage, split, and write neutral fact notes |
| Author | Write the paraphrased statement, example, and test vectors |
| Technical reviewer | Check semantic fidelity against the source |
| Legal reviewer | Check originality, similarity flags, and copied structure |
| Test author | Implement tests and maintain traceability |
| Release owner | Run CI gates and publish the batch |

For a solo project, separate the passes in time: extract and draft in one
session, review in a later session with the source open, and run the similarity
check before publishing. A second person is required for the legal review of the
first public release.

## 15. Metrics

Track per batch:

- paragraphs triaged / total paragraphs;
- statements published;
- statements with at least one passing test;
- test pass rate;
- unresolved similarity flags;
- technical review backlog;
- legal review backlog;
- average statements per paragraph;
- average tests per statement.

Use the pilot to replace the 8,000–12,000 estimate with a measured range.

## 16. Risks and mitigations

| Risk | Mitigation |
|---|---|
| Close paraphrase | Independent restatement protocol, eight-word similarity gate, legal review |
| Loss of precision | Technical review against normalized rules; preserve modality and quantifiers |
| Scope explosion | Atomic statements, clause-by-clause batches, explicit exclusions |
| Untestable undefined behavior | Boundary tests, sanitizer witnesses, documented non-executable cases |
| Library tables and signatures | Treat each row and declaration as a separate statement |
| Reviewer bottleneck | Pilot-calibrated batch size; review checklists |
| Source leakage | Ignore source files; never commit PDF/HTML/TXT or extracted text |
| Version drift | Fixed snapshot; re-review only affected paragraphs if the source changes |
| Inconsistent terminology | Shared glossary; terminology review per batch |

## 17. Definition of done

A statement is done when:

- it has exactly one numeric paragraph locator;
- it has a title, paraphrased statement, normalized rules, example, test vectors,
  notes, and a `Related statements` section;
- it contains no verbatim source text and no copied example;
- it passes the similarity check with no unresolved flag;
- it has at least one implemented, passing test, or a documented non-executable
  case for undefined behavior;
- every `Related statements` link is valid, reasoned, and reflected in the
  manifest;
- it is linked in the manifest;
- it has technical and legal approval;
- the coverage report includes it.

The whole project is done when:

- every numbered section and annex is triaged;
- every normative paragraph is published or explicitly excluded with a reason;
- every published statement is covered by tests;
- every related link resolves and the dependency graph is reported;
- all CI gates pass;
- the coverage report is reproducible;
- the first public release has a license and a completed legal review.

## 18. Full transformation checklist

This checklist is the operational definition of the full transformation. Every
item must be checked before the corpus is considered complete.

### 18.1 Preparation

- [x] Pin the source snapshot and record its checksum internally.
- [x] Store the source outside the public repository or in an ignored directory.
- [x] Choose licenses for statements and tests.
- [x] Complete the first legal review.
- [x] Freeze the statement template, including `Related statements`.
- [x] Freeze the terminology glossary and the classification table.
- [x] Create the manifest with one row for every numbered section and annex.
- [x] Implement `extract_structure.py` and verify the section inventory.
- [x] Implement `new_statement.py` and verify the generated skeleton.
- [x] Implement `check_statement.py`, `check_similarity.py`, and
      `check_coverage.py`.
- [x] Configure all CI gates from section 12.
- [x] Run the 20-statement pilot and record measured velocity.

### 18.2 Per paragraph

- [ ] Locate the paragraph and confirm its numeric identifier.
- [ ] Triage it as normative, terminology, or supporting material.
- [ ] Record the triage decision in the manifest.
- [ ] If excluded, record the exclusion reason.
- [ ] Split the paragraph into atomic statements.
- [ ] Write neutral fact notes; do not commit source sentences.
- [ ] Restate each statement without the source text open.
- [ ] Add normalized rules with explicit inputs, preconditions, and results.
- [ ] Add an original example where it clarifies the rule.
- [ ] Add positive, boundary, negative, and type/compile test vectors.
- [ ] Add a `Related statements` section with a reason for every link.
- [ ] Confirm that no link points to the source document.
- [ ] Run the similarity check and resolve every flag.
- [ ] Complete technical review.
- [ ] Complete legal review.
- [ ] Register the statement, related targets, and test IDs in the manifest.
- [ ] Implement the tests.
- [ ] Run the tests and confirm they pass, or document the non-executable case.
- [ ] Update the coverage report.

### 18.3 Per clause or batch

- [ ] Every paragraph in the clause has a manifest row.
- [ ] Every paragraph is triaged.
- [ ] Every normative paragraph is published or explicitly excluded.
- [ ] Every statement in the batch follows the template.
- [ ] Every statement has a `Related statements` section.
- [ ] Every related link resolves and matches the manifest.
- [ ] The dependency graph for the batch is reported.
- [ ] No unresolved similarity flags remain.
- [ ] All tests for the batch pass.
- [ ] Coverage for the batch is complete.
- [ ] Technical and legal review logs are signed.
- [ ] CI is green for the batch.

### 18.4 Final release

- [ ] All 945 numbered sections and 5 annexes are triaged.
- [ ] Every normative paragraph is covered by at least one published statement.
- [ ] Every published statement has at least one passing test or a documented
      non-executable case.
- [ ] Every statement has valid, reasoned related links.
- [ ] The full dependency graph is generated and reviewed.
- [ ] No verbatim text, copied example, or copied table remains.
- [ ] The similarity report is clean.
- [ ] All CI gates pass.
- [ ] The coverage report is reproducible from a clean checkout.
- [ ] The public repository contains no source PDF, HTML, TXT, images, or
      extracted source text.
- [ ] Licenses and legal sign-off are present.
- [ ] A contributor guide and review checklist are published.
- [ ] The release is tagged and archived.

## 19. Open decisions

1. Similarity threshold: eight words is the proposed default; confirm after the
   pilot.
2. Whether `definition` statements count as covered indirectly or require their
   own executable tests.
3. Test repository split: same repository or a separate test repository.
4. Whether library tables are split row-by-row or kept as one statement with
   multiple test vectors.
5. Minimum compiler matrix for C++03 behavior tests.
