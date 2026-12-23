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

## Comment replacement and token boundaries (#318)

The logical source is produced before comments are recognized. Both a line
comment's continuation and either delimiter of a block comment may therefore
cross a physical splice. Block comments are non-nesting: the first `*/`
closes the block even if there is a nested-looking `/*` in the text.
Inside a line comment neither `/*` nor `*/` changes its interpretation;
inside a block comment neither `//` nor a second `/*` starts another comment.
The same characters inside a string literal are spelling, not trivia.

A comment separates adjacent tokens as one space, without becoming a syntax
node. A retained logical newline ends a line comment; an erased physical
newline does not. The following fixture demonstrates these rules:

```cpp
int/**/f() { // skip\
still skipped
return 1/**/+2; }
```

The public parser produces one function `f`, returning an addition of 1 and
2, with the INT computed type and physical expression range spanning the
written comment. The `return` token is on physical line 3, logical line
index 1; the preceding two physical lines form one logical line.
The direct spelling and a macro-generated token retain equal logical kind
and spelling while the latter carries the physical range of its invocation
and links to its definition. A comment between `F` and `(` in a macro
definition gives an object-like, not function-like, definition. In
particular `#define TWO 1/**/6` keeps two replacement tokens, not 16.

If vertical tab or form feed occurs in a line comment, the standard requires
only white space to follow before its terminating newline, with no diagnostic
required for a violation. CPG deliberately consumes the rest of such a
comment, including nonwhite text, rather than inventing a token or error.
An EOF-terminated line comment is accepted for recovery without adding
physical characters.

An **unterminated block comment** at physical EOF is instead one primary
`LEXICAL/ERROR`, code `lexicalError`, parameter
`UNTERMINATED_BLOCK_COMMENT`, on the range from its opening delimiter through
real physical EOF (including a trailing splice). Phase three records that
failure before inactive text or directive ranges are discarded. The
ordinary lexer and recovering parser reuse that same failure; a complete
earlier function stays in the graph, and an open function can retain its
earlier statements. A recovery node, if needed inside a statement, has the
exact primary comment range; a trailing top-level comment needs no fictitious
AST node. The comment can obscure a closing conditional directive, so the
secondary unclosed-conditional EOF report is suppressed in that case.
The primary diagnostic is retained even with syntax-only or OFF, like other
mandatory physical failures. It has one attached diagnostic node, including
after JSON round trip. An entered header with an unterminated comment after
completed declarations retains its own physical diagnostic and does not consume
the including file's tail. General recovery of an incomplete construct spanning
an include boundary is outside this task.
The low-level parser without the physical report channel still rejects an
unfinished top-level declaration; the public Parser can omit it while retaining
completed declarations. A historical JSON graph that stored the physical
comment error as SYNTAX retains that report rather than generating a duplicate
LEXICAL report on read.

```sh
java -jar target/cpg-0.0.1.jar --language cpp03 Comments.cpp --json comments.json
java -jar target/cpg-0.0.1.jar --language cpp03 UnterminatedComment.cpp --json broken.json
```

The first command exits 0; the second exits 1 with
`UnterminatedComment.cpp:2:1: ERROR lexicalError UNTERMINATED_BLOCK_COMMENT`,
and still writes the partial graph. Both are verified with LF, CRLF and CR.

The `2.7/1 Comments` group covers T1–T4, non-nesting, the line-comment
control-character restriction and the selected recovery policy. The
`2.6/1 Token Kinds and White Space` group tests its corpus vectors, all
five ordinary token categories on supported examples, token separation,
logical splicing, and direct versus macro-emitted kinds and ranges.
Adjacent spellings can form valid larger tokens (e.g. `intvalue`) or
preprocessing-number candidates rather than necessarily a lexical error.
The latter group remains PARTIAL: alphabetic alternative operator
spellings are separated as preprocessing names but ordinary operator
categorization belongs to task #323. That task must close the explicitly
recorded missing requirement before the stage is accepted.
