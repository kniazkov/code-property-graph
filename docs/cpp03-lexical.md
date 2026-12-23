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
At #318, the latter group was PARTIAL: alphabetic alternative operator
spellings had not yet acquired their primary ordinary operator kinds.
Task #323 closes that missing requirement.

## Research: universal-character names in the original C++03 literal slice (#319)

The published [2.2/2 Universal Character Names corpus](../specifications/cpp/03/statements/2.2-2.md)
marks T1 (`"\u00E9"`) well-formed and T2–T4 (`"\u0041"`, `"\u001F"`,
`"\u007F"`) ill-formed. The latter designate, respectively, a basic source
letter, a low control character and the first character of the excluded
0x7F–0x9F control range. This research PR freezes the explanation and
observations, without changing the corpus or the CPG decoder.

### Which language revision?

The primary WG21 paper [N2170, Universal Character Names in Literals
(2007-02-02)](https://www.open-std.org/jtc1/sc22/wg21/docs/papers/2007/n2170.html)
describes the earlier C++ prohibition of these control and basic source
characters and proposes removing it **inside character and string literals**.
It also proposes excluding surrogate code points everywhere. The
[CWG 558 record](https://cplusplus.github.io/CWG/issues/558.html) identifies
the adoption of N2170 in October 2007. Thus the later literal exception
is a real revision difference relevant to this experiment. A modern
compiler's `-std=c++03` switch is not, by itself, proof that it exactly
reproduces the originally published C++03 text without later resolutions.
For this project's deliberately frozen original slice, retain the three
negative corpus expectations and the existing CPG rejection. Any decision
to apply later defect resolutions or update the public corpus is separate.
This conclusion is based on the historical rule and paper chronology,
not a majority vote of compilers.

### Reproducible observations

Run the experiment from the repository root:

```sh
python3 -B .github/scripts/probe_cpp03_ucn.py --output /tmp/cpg-ucn-probe.json
python3 -B -m unittest discover -s .github/scripts
```

The script reads each unchanged corpus source and the eight checked-in
[minimal direct/macro fixtures](../src/test/resources/fixtures/cpp/03/lexical/ucn/).
For example, the requested minimal input is:

```cpp
int f() { "\u0041"; return 0; }
```

Both compilers were actually invoked on Foundry19 (x86-64 Linux) with
`LC_ALL=C`, `-std=c++03 -pedantic -fsyntax-only -fdiagnostics-color=never`,
then separately with `-pedantic-errors` in place of `-pedantic`. There are
no external headers, linking or execution in any probe. The complete
[archived experiment](cpp03-ucn-research.json) contains the full compiler
version/target strings, each relative source path and SHA-256, invocation
flags, raw stdout/stderr, exit status and derived classification. Forty-eight
invocations cover both compilers, both flag sets and all 12 inputs.

| Case | Expected in original C++03 corpus | GCC 14.2.0 Debian 14.2.0-19 | Clang 19.1.7 Debian 3+b1 | CPG decision |
| --- | --- | --- | --- | --- |
| U+00E9 (T1) | well-formed | 0, accepted | 0, accepted | decoded U+00E9 |
| U+0041 (T2) | ill-formed | 0, accepted without diagnostic | 1, basic-character UCN diagnostic | reject |
| U+001F (T3) | ill-formed | 0, accepted without diagnostic | 1, control-character UCN diagnostic | reject |
| U+007F (T4) | ill-formed | 0, accepted without diagnostic | 1, control-character UCN diagnostic | reject |

Results are the same under both flag sets and both direct/macro forms for
acceptance/rejection. GCC accepted all 24 invocations with no output.
Clang rejected all 18 negative invocations with a UCN-specific error.
It accepted all six positive invocations; the two direct expression
fixtures emitted an unrelated unused-expression warning, while the corpus
and macro fixtures emitted no output. The warning is not a failed UCN.
The script distinguishes accepted cleanly, accepted with output, rejected
with a UCN diagnostic and inconclusive other/environment failures; it
does not convert compiler invocation failures into negative semantic
evidence. The Python tests verify the **archived** outcomes and fixture
hashes, not arbitrary future compiler versions. GCC's result is consistent
with the later exception; we do not infer the exact reason behind its
implementation or claim every version behaves identically.

### Observable CPG behavior

For all four spellings the direct phase-three and ordinary token views
retain the whole string-literal token with no lexical token-boundary error.
The macro fixture `#define VALUE "\u0041"` followed by
`int f() { VALUE; return 0; }` emits the same literal category and spelling
at the `VALUE` invocation, with the original definition token linked by
`MACRO_TOKEN_ORIGIN`. Under the current strict CPG decoder the three
negatives produce `ErrorExpression` and precisely one
`SYNTAX/ERROR syntax.invalidStringLiteral` on the whole literal or macro
invocation. This is the existing decoder/recovery diagnostic, not a
lexer token-classification failure. The positive produces a StringLiteral
with value U+00E9. In either case the following return 0 and computed INT
type remain available, and the observed string/error-expression has no
guessed computed type. Graph JSON retains diagnostic phase, code,
parameters (empty list for this legacy decoder), physical range and
macro origin. The packaged CLI returns 0 for the two positive minimal
forms, 1 for the six negative forms, writes the partial graph, and
prints the physical location at column 11 (line 1 direct, line 2 macro).

This research does not claim FULL coverage for §2.2/2: the dedicated
statement group, shared four/eight-digit UCN decoding, precise error
locations, boundary cases and adjacent-token behavior are the next task
#320. The historical corpus files and strict CPG decoder remain unchanged,
as does current statement coverage.

### Universal character names: recognition and scalar validation (#320)

The common decoder recognizes exactly four ASCII hexadecimal digits after
`\u` or eight after `\U`. It leaves subsequent digits to the surrounding
token, and never interprets the result of an escaped backslash as a second
escape. It uses the frozen C++03 basic source set and rejects values below
0x20, 0x7F–0x9F, basic source characters, surrogate values and values above
U+10FFFF. In particular, U+0024, U+0040 and U+0060 are not members of the
basic source set. These scalar checks do not imply any particular literal
execution encoding or identifier eligibility (the latter belongs to #321).

Unlike the historical observations recorded in #319, an ordinary invalid
UCN in a string now produces one `syntax.invalidStringLiteral` finding with
two ordered arguments: the logical UCN spelling and its stable reason
(`incomplete`, `control`, `basicSource`, `surrogate`, `outOfRange`).
Its physical range covers just the attempted escape, including original
trigraphs and removed splices. A non-hexadecimal following unit is not part
of an incomplete UCN. For generated tokens without a matching physical
spelling, the range is the invocation and the macro origin retains the
original replacement spelling. The parser retains the full consumed bounds
and recovered neighboring literal tokens, and continues with subsequent
statements; it does not invent a decoded value for an invalid sequence.
The preprocessor's own directive and stringization diagnostic policy is
unchanged.

The exact fixture `src/test/resources/fixtures/cpp/03/lexical/ucn/decoder-example.cpp`
contains the following input:

```cpp
int f() { "\u00E9"; "\u0041"; return 2; }
```

Run the packaged CLI with `--language cpp03`, the fixture path and
`--json result.json`. The status is 1, the first literal has value U+00E9,
the second has a typed syntax diagnostic, and the integer return remains 2.

### Identifier spelling and identity (#321)

The phase-seven C++03 lexer distinguishes a token's logical written spelling
from its semantic identifier name. The two UCN widths and hexadecimal letter
cases that name the same allowed code point produce the same identifier.
ASCII letter case and every subsequent character remain significant; no
case folding, Unicode normalization or length truncation is performed.

The allowed UCN code points come from the historical Annex E table, not
the JVM's current Unicode identifier categories. The WG21 October 1997
[extendid](https://www.open-std.org/jtc1/sc22/WG21/docs/wp/html/oct97/extendid.html)
and [N1905](https://www.open-std.org/jtc1/sc22/wg21/docs/papers/2005/n1905.pdf)
pp. 831–832 agree on these ranges. A UCN is an identifier-nondigit in this
edition; an ASCII digit alone cannot start an identifier. The existing policy
for physical non-ASCII source characters is unchanged.

The exact fixture is `src/test/resources/fixtures/cpp/03/lexical/ucn/identifier-example.cpp`:

```cpp
int f(int \u00E9) { return \U000000E9; }
```

Run the packaged CLI with `--language cpp03`, that fixture and
`--json result.json`. The name of both the parameter and its use is
U+00E9, the use refers to the parameter, and the original physical
ranges have different lengths. A macro-generated identifier retains
the invocation range and its original replacement-token spelling.
An invalid candidate is not a later grammar failure:
`lexical.invalidIdentifier` carries the invalid UCN spelling and reason
and preserves the next valid statement in a recognized function body.

At the end of #321, coverage was PARTIAL for 2.10/1: equivalent UCN macro and parameter
names in phase-four lookup/rescan were the residual subsequently addressed by #522. The existing
macro stringization/pasting spelling and provenance are not changed here.

Canonical class and member names are stored consistently, and written class
types resolve through the existing type pass. Field binding itself remains
outside this task, as with ASCII field names; no reference is invented for a
yet unsupported field access.

### Phase-four macro and parameter name keys (#522)

The macro table indexes definitions by the same canonical identifier used
in phase seven. Definitions, parameter tokens, expansion origins and emitted
tokens still retain their original UCN spelling and physical range.
Directive checks (`#ifdef`, `#ifndef`, `defined`, `#undef`), configured
`-D`/`-U`, argument binding, generated rescanning and permanent expansion
suppression all consult the canonical key. An invalid UCN cannot install a
macro or parameter binding. The configured-name API rejects an invalid name
before parsing and does not manufacture a physical source range for it.

The exact fixture `src/test/resources/fixtures/cpp/03/lexical/ucn/macro-key-example.cpp`
is checked at preprocessing level, because the current syntax parser does
not yet accept arbitrary file-scope object declarations:

```cpp
#define \u00E9 7
#define F(\u00E9) #\U000000E9
int n = \U000000E9;
const char *s = F(abc);
```

It produces replacement tokens `7` and `"abc"`. The equivalent
function-body variants are checked through the public Parser and CLI,
including graph JSON round trips. Stringization copies the raw argument,
and token paste joins raw spellings before the resulting identifier is
compared by canonical key. The public preprocessing snapshot's
`macros()` map is keyed by canonical names; each value's `name()` retains
the written spelling.

Redefinition still requires identical *written* parameter and replacement
token spellings and gaps, as specified by 16.3/1–3. An equivalent UCN spelling
for the **macro name** does not create a separate binding; a changed raw
replacement or parameter list remains a redefinition conflict under the
frozen C++03 policy. This preserves the raw spelling that may later be used
by `#` and `##`. The former phase-four residual of 2.10/1 is covered.

Macro expansion and invocation nodes retain their historical definition
name in `name`. If the actual triggering identifier is written differently,
`rawSpelling` records that spelling independently of the definition, even
after JSON round-trip. For the same spelling this optional field is omitted,
as in older graphs.

### Frozen keyword and alternative-word classification (#322)

The C++03 profile has an explicit inventory of 63 original keywords and
11 reserved alphabetic operator spellings. It uses the WG21
[October 1997 working draft, §2.11 tables 3 and 4](https://www.open-std.org/jtc1/sc22/WG21/docs/wp/html/oct97/lex.html),
rather than importing a newer compiler's keyword table: for example,
`static_assert` was added in later work, and `constexpr`, `nullptr`
and `override` are ordinary names in this profile.

Ordinary keywords remain identifiers while preprocessing executes.
For example, `#define if value` can replace the written name before
phase seven; a remaining `if` is a keyword and cannot declare an
identifier. Alternative words differ: they are preprocessing
operator/punctuator tokens and cannot name macros, including configured
`-D`/`-U` operations. Existing C++03 conditional preprocessing
expressions continue to accept the alternate operators.
After phase four, direct and emitted keyword/operator tokens have
identical categories, still preserving their logical spelling and
physical source or invocation range. This classification does not
imply that every classified token has a supported grammar production.

The exact fixture `src/test/resources/fixtures/cpp/03/lexical/keywords/reserved-example.cpp` is:

```cpp
int f() { int and; return 3; }
```

Run the packaged CLI with `--language cpp03`, the fixture path and
`--json result.json`. It reports `syntax.reservedIdentifier` at the
written `and` token, retains the following integer return 3,
and does not report a lexer error. Replacing `and` with the name
`value` succeeds. A macro-generated reserved word preserves the
corresponding invocation range in its diagnostic and graph provenance.

At #322, alternative word kinds were distinct from their primary operator
kinds. Task #323 normalizes the complete alternative word and punctuator
set while retaining raw spelling; ordinary expression semantics for
the still unsupported primary operators remain separately tracked.

The previously accepted single-word written built-in types (for example
`long`, `short` and `wchar_t`) retain their syntax after changing from
identifier tokens to keyword tokens; this does not add computed types.
Macro-generated declarations retain the existing binding limitations of
the analysis passes; lexical keyword classification does not change them.

### Primary kinds for alternative token representations (#323)

Every one of the seventeen alternative C++03 spellings has exactly the
same ordinary token kind as its primary spelling. The phase-three
punctuator category, logical token spelling, original physical range
and macro provenance are unchanged. In particular, longest-match
lexing recognizes `%:%:` as one hash-hash token, and alphabetic
operators separated by whitespace or comments become ordinary
operator kinds without being treated as macro identifiers.

The exact fixture
`src/test/resources/fixtures/cpp/03/lexical/keywords/alternative-example.cpp`
contains:

```cpp
int f(int x) <% return x and x; %>
```

Run the packaged CLI with `--language cpp03`, that fixture and
`--json result.json`. It succeeds and produces the same LogicalAnd
node, parameter references and Boolean expression type as
`int f(int x) { return x && x; }`. The live graph's source fragments
include the actual digraphs and word operator. JSON stores the original
source name and physical coordinates, not a second copy of the source
file. A macro-generated alternative also retains its raw replacement
token spelling in the graph after JSON round-trip.

Stringization of `<:` and `[` yields different strings, as does
stringization of `and` and `&&`; the original spelling is not
canonicalized before `#` or `##`. The alternate `%:` and `%:%:` forms
work in macro directives and replacements. Pasting `an` and `d` emits
the spelling `and`, with ordinary kind AND_AND.

This task closes the lexical inventory and boundary requirements
2.5/1, 2.6/1 and 2.12/1. Groups 2.5/2 and 2.11/2 remain PARTIAL,
not because alternate spellings differ lexically but because ordinary
primary expression support is incomplete. The existing logical AND/OR
nodes and the preprocessor's arithmetic/condition evaluation are checked
now. Ordinary unary `!`/`~` (#526), binary `&`/`|`/`^`/`!=` (#527),
compound assignments after #445, Boolean literals (#335) and array
declaration/subscript semantics (#352/#357) have separate residual
acceptance. An unsupported primary token and its alternative both give
a later syntax error, not a lexical error; no operator node or evaluated
result is invented by the normalizer.

### Maximal preprocessing-number boundaries (#324)

Both direct syntax lexing and preprocessing now share the C++03 numeric
boundary scanner. A pp-number starts with a digit or a dot followed by a
digit, continues through digits, identifier characters, written universal
names and dots, and absorbs a contiguous sign only after `e` or `E`.
The C++03 profile does not absorb a sign after `p` or `P`.
Thus `x+++y` is `x ++ + y`, `x+++++y` is `x ++ ++ + y`, and
`1e+2`, `1e+` and `1Ex` are each a single pp-number, unlike `1 + 2`.
The longer lexical match takes precedence over any later grammar success.
A splice within a token changes its logical spelling, not its physical
range. Macro replacement retains the token boundary, and token pasting
checks that its result is exactly one preprocessing token.

The exact fixture
`src/test/resources/fixtures/cpp/03/lexical/numbers/maximal-example.cpp`
contains:

```cpp
#define STR(x) #x
int f() { log(STR(1Ex)); return 3; }
```

Run the packaged CLI with `--language cpp03`, the fixture path and
`--json result.json`. The string literal value is `1Ex`, its origin is
the single written macro argument token, and the following integer return
is 3. There is no numeric conversion diagnostic. Directly using `1Ex`
as an expression produces the existing `invalidInteger` syntax finding.
Using `1e+` directly or through a macro or `##` produces one
`syntax.unconvertedNumber` finding on the whole written token or macro
invocation; the next valid statement/function remains accessible.
JSON retains the ranges, stringization origin and diagnostic parameters.

`DECIMAL_INTEGER` remains the legacy digit-and-identifier candidate kind,
not a promise that its spelling is a valid decimal literal.
`PP_NUMBER` retains other numeric candidates that have no supported
conversion yet (for example `.5`, `1.5e2` and `1e+2`). This is a
deliberate intermediate token kind, not a claim that a valid floating
literal is malformed. Full phase-seven conversion is still #326, integer
bases and suffixes #327, and floating literal syntax #333. Coverage for
2.4/3 concerns maximal boundaries, not post-increment grammar or semantic
validity. The lexical examples for 2.9/1 are checked, but the statement
remains PARTIAL until the remaining literal conversions are demonstrated.

### Header-name context and undefined written content (#325)

Only the first operand after a line-leading include introducer can be
a phase-three header-name token. Both `<name>` and `"name"` are kept as
one token here; `a < b` is instead ordinary comparison syntax, and a
quoted spelling outside that context is an ordinary literal. A
header-looking expression is not a header lookup even if its grammar
is invalid. Macro replacement lists retain ordinary preprocessing
tokens; computed directives form a name only after bounded rescan
according to the existing §16.2/4 profile.

The exact fixture
`src/test/resources/fixtures/cpp/03/lexical/headers/header-example.cpp`
contains:

```cpp
#include <cstddef>
int f(int a, int b) { return a < b; }
```

Its sibling file `cstddef` contains `int marker();`. From the repository
root, run the packaged CLI:

```sh
java -jar target/cpg-0.0.1.jar --language cpp03 -I src/test/resources/fixtures/cpp/03/lexical/headers src/test/resources/fixtures/cpp/03/lexical/headers/header-example.cpp --json header.json
```

The configured virtual source provider is consulted only for the first
line, using the explicit include directory. The marker declaration owns
its header's physical fragment and FROM_INCLUDE relation; the comparison
has Boolean type and references its two local parameters. JSON preserves
these results and the physical ranges. The quoted form still tries the
including file's directory first.

In the original §2.8/2, a single quote, backslash, `/*` or `//` in a
written header-name token, and a double quote in its angle form, have
undefined behavior. CPG keeps such a phase-three token and its raw span,
then chooses a conservative static profile: a complete, active written
name with one of these sequences is rejected before path normalization,
absolute alias handling or any provider query. The existing
`preprocessing.invalidInclude` error contains three parameters:
`undefinedHeaderContent`, the first offending sequence, and the
logical header-name spelling. The directive records the original
operand and logical header spelling; the diagnostic covers the
directive and further declarations are retained. The same rule applies
to a known written name at depth zero, not to inactive directives.
This rejection is a project policy, not a required C++03 diagnostic.

The established computed-include mapping remains unchanged: after
macro expansion the formed name is not re-lexed as a written
phase-three header-name token. In particular a replacement literal
containing two written backslashes still supplies the exact spelling
to the existing provider-path policy; there is no escape decoding.
Valid Unicode spellings remain distinct, and the provider still owns
resource identity and path behavior. The C++03 standard does not
prescribe a behavior for the undefined direct-name cases.

### Translating preprocessing token categories (#326)

The phase-three token categories are now explicit: header name,
identifier, preprocessing number, character literal, string literal,
preprocessing operator or punctuator, and a residual non-whitespace
character. A single quoted-token boundary scanner is shared by the
preprocessor and ordinary lexer; it distinguishes character and
string literals (including the C++03 wide forms) without decoding
escapes. A lone unpaired quote falls into the residual category,
which is undefined in C++03; CPG's bounded lexical recovery reports
the failed quote rather than consuming the rest of its logical line.

Written and macro-emitted ordinary tokens use one conversion table.
A phase-three identifier can become an ordinary keyword or name; an
operator/punctuator becomes its primary kind; a numeric candidate keeps
the boundary from #324; and quoted candidates retain their written
spelling and narrow/wide category. Header names are consumed by
preprocessing and never become ordinary syntax tokens. Other residual
tokens are not ordinary language tokens. Replacement pieces are not
re-lexed as source files, and no type or value is assigned by this
table.

The exact fixture
`src/test/resources/fixtures/cpp/03/lexical/conversion/conversion-example.cpp`
contains:

```cpp
#define N 2
int value() { return N + 1; }
```

Run the packaged CLI with `--language cpp03`, the fixture path and
`--json conversion.json`. The ordinary tokens include INT, IDENTIFIER
for value, two decimal candidates and PLUS. The graph has an addition
with integers 2 and 1, and the expansion of N provides the first
literal's written origin. JSON preserves the semantic types, constant
values, ranges and expansion edges.

An active residual `@` produces one `LEXICAL/ERROR lexicalError`
finding with parameter `UNKNOWN_SYMBOL`, precisely on the written
token (or on the macro invocation that emits it). A string
`"@"`, `STR(@)` with STR defined as stringization, or an inactive
conditional body does not expose an ordinary residual token and
produces no such error. The following recoverable syntax survives.
Previously serialized graphs with a stored SYNTAX lexical-error report
retain that historical report without an additional duplicate.

The character candidates CHARACTER_LITERAL and WIDE_CHARACTER_LITERAL
are genuine bounded token categories; ordinary AST/value conversion
is not implemented yet. On consumption the current parser reports
one `syntax.unconvertedCharacterLiteral` finding with the raw spelling,
rather than falsely diagnosing a valid quote as unknown punctuation.
The full integer, character and floating conversions remain #327,
#332 and #333. Coverage for 2.4/2 (categories and bounded undefined-quote
policy) is FULL; 2.4/1 remains PARTIAL until those literal conversions
are proven.

**Update #327:** [integer literal forms](cpp03-literals.md) now convert every C++03 base and suffix to an exact magnitude. Only the character/floating conversion residuals remained for 2.4/1, and the floating residual for 2.9/1.

**Update #332:** [character literal conversion](cpp03-literals.md) now constructs ordinary and wide character nodes with exact target values and HAS_TYPE. Only floating conversion (#333) remains for 2.4/1.

**Update #333:** [floating literal forms](cpp03-literals.md) now convert valid decimal pp-numbers to exact ordinary FloatingLiteral nodes. Malformed decimal floating candidates (including 1Ex and 1e+) have the dedicated syntax.invalidFloatingLiteral code, without changing preprocessing boundaries or stringization. 2.9/1 is FULL; 2.4/1 still requires computed floating types and representability (#334).

**Update #334:** [target floating formats](cpp03-literals.md) complete the actual floating type and range contract; the existing 2.4/1 group is now FULL.
