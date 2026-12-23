# C++03 source text and tokens

## Basic source characters and trigraph phases (#317)

The basic source set has exactly 96 members in C++03: 26 lowercase letters,
26 uppercase letters, 10 decimal digits, 29 graphical punctuation characters
including underscore, space, horizontal/vertical tab, form feed and LF.
`CppSourceCharacters.isBasic(int)` explicitly tests this set without using
locale or JVM Unicode character classes. The analyzer accepts physical CR and
CRLF as additional newline spellings; CR is not part of the basic source set.
Membership is not a claim that a character is legal in every lexical or
grammatical context and is not an input-rejection policy. For example, the
non-basic characters in the comment `/*а😀b*/` are retained in the physical
source, do not become tokens, and count in UTF-16 coordinates: the three code
points occupy four code units. A horizontal tab advances the physical column
by one UTF-16 code unit, not a visual tab stop.

The lexer retains physical half-open ranges. In ordinary text the five basic
white-space characters separate tokens. Vertical tab and form feed inside
preprocessing directives retain the existing recovery diagnostic policy;
their presence in the basic source set does not make them valid directive
separators. Non-basic characters outside comments and literals must be handled
by the relevant lexical rules; membership alone does not establish an error.

Phase-one recognition replaces exactly these nine adjacent physical triples
before any splicing, comment recognition, or tokenization:

| Physical triple | Logical character |
| --- | --- |
| `??=` | `#` |
| `??/` | backslash |
| `??'` | `^` |
| `??(` | `[` |
| `??)` | `]` |
| `??!` | &#124; |
| `??<` | `{` |
| `??>` | `}` |
| `??-` | `~` |

Each mapping spans all three physical code units. A physical backslash or
trigraph backslash immediately followed by LF, CRLF or CR splices that
newline; the enclosing token retains the original range while per-unit
ranges omit the deleted splice. A splice cannot generate a new trigraph:
`?\` followed by a physical newline and `?=` becomes the three logical
characters `??=`, not `#`. Recognition is left-to-right: `???=` becomes
`?#`, preserving the first question mark. Other question marks, including
a lone `?` and `??` at EOF, are kept. A spliced newline in a line comment
does not terminate that comment, so a would-be directive on its next physical
line is still comment text.

```cpp
??=define N 1??/
6
int f() ??< return N; ??>
```

The logical replacement is the number token `16`, whose definition range
starts at `1` in line 1 and ends after `6` in line 2. The physical digit
`6` is at line 2, column 1. Both braces span three code units, and the
body's physical fragment includes both complete spellings. The direct
`1??/` + newline + `6` token and the token emitted at the macro use have
the same `DECIMAL_INTEGER` kind and spelling `16`, but different ranges:
the direct token spans the physical splice, the emitted macro token spans
the written `N`, and `MACRO_TOKEN_ORIGIN` links to the original definition.
Full analysis yields INT, the literal value 16, and those provenance links.
Graph JSON preserves the physical coordinates and relations, not source text.

```sh
java -jar target/cpg-0.0.1.jar --language cpp03 Trigraph.cpp --json trigraph.json
```

The fixture in `src/test/resources/fixtures/cpp/03/lexical` is also tested
through the packaged CLI with LF, CRLF and CR. A standalone backslash
(translated or written) is a preprocessing OTHER token, not an ordinary
C++ punctuator; the current ordinary lexer reports it if it stands alone.
Conversely `??` is two valid question tokens, not a lexical error.
`QuestionRecovery.cpp` contains `return 1 ?? 2;`, which is invalid at the
grammar stage: the CLI exits 1, reports `expectedToken expression, QUESTION`
at line 1, column 13, and keeps the following function `tail` returning 7.
This diagnostic is SYNTAX, not LEXICAL.

The three exact corpus groups (2.2/1 Basic Source Character Set,
2.3/1 Trigraph Sequences, 2.3/3 Other Question Marks) cover all normalized
rules and T1–T3 vectors, with exhaustive basic-set membership, nine mappings,
nonmatches, overlaps, phase-three and ordinary/macro token comparisons,
and graph/CLI assertions. Corpus examples containing character literals,
array indexing or other later grammar are inspected at their relevant
lexical phase, not treated as unsupported-source errors. This does not
claim the later character literal/array grammar, arbitrary physical encoding
mapping, universal character names, or full Unicode identifier support.
