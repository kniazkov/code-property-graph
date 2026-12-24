# C++03 literals and typed constants

See [Russian version](cpp03-literals.ru.md), [source text and tokens](cpp03-lexical.md)
and [target and graph contracts](cpp03-contracts.md).

## Integer literal forms (#327)

The exact fixture
`src/test/resources/fixtures/cpp/03/literals/integer-forms.cpp` contains:

```cpp
int f() { return 12 + 014 + 0xC; }
```

From the repository root:

```sh
java -jar target/cpg-0.0.1.jar --language cpp03 src/test/resources/fixtures/cpp/03/literals/integer-forms.cpp --json integer-forms.json
```

Each lexical candidate begins as a single preprocessing number. The
ordinary parser now separates the base, suffix and exact magnitude before
choosing any target type:

* A leading nonzero digit is decimal; leading zero denotes octal, including
  `0`. `0x` and `0X` introduce hexadecimal digits.
* A single `u` or `U` denotes unsigned and a single `l` or `L` denotes
  long. Both letters can appear together in either order and case:
  `12Lu` and `12uL` are equivalent forms, but both written spellings survive.
* The most significant digit comes first. The magnitude is a nonnegative
  BigInteger, not a target-width or Java-int truncation. Unary minus is
  a separate operator.

The graph contains three IntegerLiteral nodes with exact magnitude
12; use `IntegerLiteral.spelling()` to obtain `12`, `014` and `0xC`
and `CppIntegerLiteralForm.parse(spelling)` to obtain their different
bases and suffix categories. Their proof of signed int type permits the
existing signed-int constant analysis to obtain 36 for the addition.
Direct and macro-generated forms use the same implementation. The
source fragment of a generated literal still covers its invocation;
the raw written replacement token is linked through the macro expansion.

The existing `integerSpelling` property is present when required to
retain a spelling (noncanonical base, suffix or wide value). Historical
small canonical-decimal JSON retains the compact `value` encoding
without a redundant spelling property; the spelling accessor returns
its canonical decimal form. Wide magnitudes retain the exact JSON
number `exactIntegerValue` described in #315. Old JSON and synthetic
signed-int nodes remain readable; `value()` still fails rather than
narrowing an out-of-int magnitude.

Malformed integer candidates are rejected as one `invalidInteger`
syntax finding covering their whole physical token or invocation,
with a reason:

* `08`, `09`: `octalDigit`
* `0x`, `0X`, `0xG`: `hexadecimalDigits`
* `12LL`, `12uU`, `12LuL`, `12f`, `0b1`: `integerSuffix`

No value or type is invented for an error node. The next valid statement
or function remains accessible. C++03 has no binary integer prefix or
long-long suffix; a later-edition compiler extension is not accepted.
Non-integer-shaped preprocessing numbers still await floating conversion
at #333, and raw stringization or the existing conditional
preprocessor evaluator is unchanged.

Until #328 and #329, the analysis publishes the existing int type and
signed-int constant only for an unsuffixed literal whose exact
magnitude fits the configured target's signed int and the existing
32-bit constant representation. Thus `0x8000` on a 16-bit-int model,
`0u`, `12Lu`, `2147483648` and `0xFFFFFFFFFFFFFFFFUL` all retain their
exact magnitudes, but no guessed INT type or signed-int constant.
`__cplusplus` still expands to exact `199711L` with the existing
provenance and conditional behavior, while the long type selection
waits for the dedicated pass. The known signed zero is distinct from
an exact zero whose analyzed target type/constant is not yet proved.
Even a magnitude beyond all current target types is kept as syntax
at this stage; representability findings are #329, not a lexical error.

Coverage: 2.13.1/1 is FULL; the integer-conversion residual of 2.9/1
and 2.4/1 is removed. The remaining floating and character conversion
requirements stay PARTIAL; the general type-selection and
representability statements 2.13.1/2–3 are not claimed.

## Integer literal type selection (#328)

The exact fixture
`src/test/resources/fixtures/cpp/03/literals/integer-types.cpp` contains:

```cpp
int f() { log(12,12u,12L,12UL,0xffffffff); return 0; }
```

Run the packaged CLI twice with
`--language cpp03 --cpp-data-model ilp32` and
`--language cpp03 --cpp-data-model lp64`, the fixture path, and
`--json result.json`. The independent argument expressions retain
their complete magnitude and each acquires its own HAS_TYPE edge.
The five selected types are int, unsigned int, long, unsigned long,
unsigned int in both profiles. Resolving the unknown call itself is not
required to type its arguments; the call remains unresolved.

The selection considers the original C++03 candidates **in this order**:

| Form and suffix | Candidate types |
|---|---|
| Decimal, no suffix | int, long |
| Octal or hexadecimal, no suffix | int, unsigned int, long, unsigned long |
| U | unsigned int, unsigned long |
| L | long, unsigned long |
| UL or LU | unsigned long |

The first type able to represent the exact nonnegative magnitude under
the owning translation unit's target model wins. No host compiler type
sizes, Java numeric narrowing or later C++ long-long types participate.
For example, decimal `2147483648` selects long on LP64 and no type on
ILP32; hexadecimal `0x80000000` selects unsigned int on both.
`2147483648L` selects long on LP64 and unsigned long on ILP32.
Unrepresentable magnitudes still preserve their exact syntax value
without a HAS_TYPE edge; the dedicated #329 pass will attach the
representability error. A detached historical synthetic wide node
without written spelling does not provide base/suffix evidence and
remains unknown.

The new stable computed kinds UNSIGNED_INT, LONG and UNSIGNED_LONG
are distinct from INT and each other, even if int and long are both
32 bits. The type pool shares a kind only when its relevant target
width and character-byte size match; `CppIntegralType.layoutForNode`
reconstructs the layout from the actual HAS_TYPE edge and the containing
unit's model. The same source/macro form with the same model selects the
same kind. JSON preserves semantic identity, source range, written
spelling/magnitude and macro origins.

This task does not add declaration syntax, usual arithmetic conversions
or long/unsigned constant folding. Existing CONSTANT_VALUE remains
the signed Java-int property for a selected int whose exact magnitude
fits it. A selected unsigned zero has exact magnitude 0 and a type,
but not a fabricated signed-int CONSTANT_VALUE; #330 handles unsigned
arithmetic separately. Enclosing arithmetic outside the supported
subset stays unknown. A syntax-only request does not attach types.

The selection rule in 2.13.1/2 is checked through the actual semantic
types, including the four corpus suffix vectors and the target-specific
rank/width boundaries. The separate unrepresentable-literal diagnosis
of 2.13.1/3 is not implemented here.

## Unrepresentable integer literals (#329)

The exact fixture
`src/test/resources/fixtures/cpp/03/literals/unrepresentable-integer.cpp`
contains:

```cpp
int f() { log(18446744073709551616UL); return 4; }
```

Run the packaged CLI in the 64-bit-long model:

```sh
java -jar target/cpg-0.0.1.jar --language cpp03 --cpp-data-model lp64 src/test/resources/fixtures/cpp/03/literals/unrepresentable-integer.cpp --json unrepresentable.json
```

The CLI returns exit 1 with a semantic error, while still exporting the
graph. The syntax contains an IntegerLiteral with exact magnitude
18446744073709551616 and the complete spelling
`18446744073709551616UL`, not zero or a truncated machine number.
Its range is the written token (or macro invocation if generated);
its error is linked to that literal using HAS_DIAGNOSTIC. No HAS_TYPE
edge or signed-int CONSTANT_VALUE is invented for the literal, and
enclosing arithmetic requiring that unknown operand is not folded.
The independent `return 4` remains available.

The stable SEMANTIC/ERROR code is `type.unrepresentableIntegerLiteral`.
Its ordered parameters are the logical token spelling, the full
candidate type list from §2.13.1/2, the target int width and the target
long width (in bits). The English and Russian message formatters both
use these parameters. This is distinct from `invalidInteger`, which
rejects malformed source spellings before type selection, for example
`08` or `12LL`. A valid source form whose all permitted candidates
are exhausted is retained but diagnosed exactly once per committed
literal occurrence. Repeated emitted literals with equal reports at
the same physical invocation retain distinct anchors, but the existing
collector presents one physical finding. JSON retains its exact magnitude,
parameters, location, diagnostic edge and macro provenance.

The original C++03 §2.13.1/2 says that an unsuffixed decimal literal
fitting neither int nor long has undefined behavior; §2.13.1/3 describes
a translation unit containing an integer literal not representable
by an allowed type as ill-formed. CPG adopts a conservative static
policy for both cases: report this semantic error and leave its type
unknown. This is deliberately not a claim that implementations must
diagnose the former undefined case in the same way. The selection
uses only the original ordered candidates and the explicit target
widths, not a later-edition long-long extension or host compiler
behavior. Thus `4294967296UL` is unrepresentable in ILP32 but has
unsigned long type in LP64, and `18446744073709551615UL` fits LP64
while the example's value does not.

The literal's exact arbitrary precision survives even a very long
written magnitude. The existing full/type-selected analysis publishes
the semantic diagnostic at ERROR, WARNING or INFO thresholds. As in
the diagnostic contract, syntax-only and selected analyses that do
not run type analysis, or a diagnostic threshold of OFF, do not
publish this optional semantic diagnostic. A detached synthetic
node or unproved historical spelling is not diagnosed merely because
its type is unknown. Inactive, stringized and discarded macro arguments
are not converted ordinary literal failures; a recovered raw argument
under a preprocessing error keeps that primary error. No preprocessing evaluation or literal folding
rules are changed.

Coverage: 2.13.1/3 is FULL for the project profile.

## Modular unsigned arithmetic (#330)

The fixture `src/test/resources/fixtures/cpp/03/literals/unsigned-arithmetic.cpp`
contains `int f() { log(0xffffffffU + 1U); return 0; }`. Run:

```sh
java -jar target/cpg-0.0.1.jar --language cpp03 --cpp-data-model ilp32 src/test/resources/fixtures/cpp/03/literals/unsigned-arithmetic.cpp --json unsigned.json
```

The argument remains an Addition with two IntegerLiteral children. Its
HAS_TYPE edge targets UNSIGNED_INT; the new graph property
`Properties.UNSIGNED_CONSTANT_VALUE` (`unsignedConstantValue` in JSON) is
the exact nonnegative BigInteger zero. An absent property means the
value was not established; zero is present. The existing signed-int
`CONSTANT_VALUE` (Integer) is not written for unsigned expressions.
The original literal magnitudes, source spans and macro origins remain
independent of these derived properties.

For matching unsigned int or unsigned long types, addition, subtraction,
multiplication and unary negation reduce each established result modulo
2^n, where n is the ordinary-language type width in the owning translation
unit. Grouping retains the type and value. Thus 0U - 1U is 4294967295 for
a 32-bit int, and 0UL - 1UL is 18446744073709551615 for a 64-bit long.
The #if evaluator is unchanged. Full analysis publishes both the type
and constant; constants-only independently computes the value without
introducing type edges, and syntax-only emits neither. The new registered
graph property uses exact integer JSON numbers; historical graphs without it
remain readable.

Signed overflow yields no constant, including overflow of any supported
intermediate expression in the configured signed-int width. The signed
constant representation still cannot encode values outside Java Integer
range. Unknown operands, mixed-rank or mixed-sign arithmetic and unsupported
operators do not acquire guessed constants. The later conversion and operator
tasks will handle those forms; this pass does not implement variable-value
propagation, declaration conversions or the corpus illustration's bitwise
complement. The 3.9.1/4 vectors T1 and T2 are tested as equivalent literal-only
max-plus-one and subtraction-underflow expressions, including 32- and 64-bit
boundaries, multiplication and additional configured widths.

## Token-local escape sequences (#331)

The fixture `src/test/resources/fixtures/cpp/03/literals/escape-sequences.cpp`
contains:

```cpp
int f() { log("\101", "\x41", "\n"); return 0; }
```

```sh
java -jar target/cpg-0.0.1.jar --language cpp03 src/test/resources/fixtures/cpp/03/literals/escape-sequences.cpp --json escapes.json
```

The three StringLiteral arguments have values A, A and line feed (code
10), respectively. Each single token now additionally stores its logical
spelling in the optional shared property `RAW_SPELLING` (`rawSpelling` in
JSON); its physical fragment and macro-origin relations are unchanged.
Concatenated literals retain their existing ordered StringLiteralPart
children instead of acquiring one fabricated spelling. Historical JSON
without the new property is still accepted. String-array HAS_TYPE is
not yet available (#358).

One decoder works for both character and string token delimiters. Simple
escapes denote one character: the seven standard control characters and
escaped quote, apostrophe, question mark and backslash. Octal escapes
consume one to three octal digits; hexadecimal escapes consume **all**
hex digits within the current token and require at least one. A following
non-digit is left as a separate character. Thus `"\1011"` is A followed
by 1; `"\xA" "B"` is code 10 followed by B, while `"\xAB"` is one
character of code 171. Leading zeros do not limit a hex run; a very large
magnitude is detected without truncating or stopping consumption early.
A NUL value (`"\0"`) is not an empty string.

For ordinary numeric escapes, the chosen target storage domain determines
the permitted code range, independently of the scalar encoding (#576).
The original text-only mapping described in #331 remains the separate
preprocessing/legacy policy.
An out-of-range numeric escape has an implementation-defined value in
the original C++03 wording. CPG deliberately chooses conservative
rejection rather than guessing a wrapped value; this is not a claim that
C++03 mandates that diagnostic. An unspecified escape has undefined
behavior under the original standard and is also rejected conservatively.
The existing stable error `syntax.invalidStringLiteral` carries parameters
[logical escape spelling, reason], where the reason is
`unspecifiedEscape`, `missingHexDigits` or `numericEscapeOutOfRange`.
The diagnostic spans the full offending written escape (including a
physical splice), or the macro invocation when generated. No aggregate
value is emitted for a malformed sequence, and later expressions are
still accessible. The legacy UCN, #if, #line and stringization decoding
contracts are unchanged; direct source and UCN execution mapping for
typed characters is handled by #332, and the string type/size by #358.

Coverage: 2.13.2/3 and 2.13.2/4 are PARTIAL. All listed simple and numeric
character-token decoding vectors and the ordinary string results are
checked; the public Parser's typed ordinary character-literal values
remain the explicit residual for #332. No synthetic character AST or
HAS_TYPE edge is invented to close that gap.

## Ordinary and wide character literals (#332)

The exact fixture `src/test/resources/fixtures/cpp/03/literals/character-literals.cpp`
contains:

```cpp
int f() { log('A',L'A','ab',L'\u00E9'); return 0; }
```

```sh
java -jar target/cpg-0.0.1.jar --language cpp03 src/test/resources/fixtures/cpp/03/literals/character-literals.cpp --json characters.json
```

The arguments are dedicated CharacterLiteral syntax nodes of types CHAR,
WCHAR_T, INT and WCHAR_T with values 65, 65, 24930 and 233 in the
default profile. The node owns `CHARACTER_TEXT` (decoded character
sequence), `WIDE`, `RAW_SPELLING` and `CHARACTER_VALUE` (exact signed
or unsigned BigInteger). The graph's HAS_TYPE edge is computed separately.
Syntax-only still retains the literal's execution value but does not
invent a type edge. An actual zero value is present as zero; a rejected
literal has no character value. The old integer-literal and signed
integer-constant properties are not overloaded.

The explicit implementation profile uses the configured execution encoding
and integer layout:

- One ordinary character has type char; interpret its execution code in
  the configured plain-char width and signedness. For example Latin1 é
  has decoded code 233, and its signed 8-bit char value is -23, or 233
  when char is unsigned.
- More than one ordinary character has type int. Pack codes left to right
  into target char-width slots; retain the low target int-width bits and
  interpret the resulting signed representation using the chosen
  two's-complement layout. On a 32-bit int with eight-bit chars, 'abcd'
  is 0x61626364 and 'abcdef' retains 0x63646566.
- A wide literal always has type wchar_t. A single character has its
  configured wide execution code; for a multicharacter wide literal the
  chosen policy is the final decoded code. This is implementation-defined
  and not a universal claim about C++03 implementations. GCC 14.2 in
  C++03 mode accepts L'ab' with a warning and returns 98 in a controlled
  test; Clang 19.1 rejects that spelling. Both pass the ordinary single,
  multi and wide single type/value oracle; GCC also confirms signed
  Latin1 char value -23 with its explicit execution charset option.
- All codes must be representable in the selected mapping, including codes
  which may later be discarded by the packing rule. An unrepresentable
  UCN or direct extended character is rejected conservatively; no
  replacement code is fabricated. A configurable alternate encoding
  remains required for the implementation-defined fallback part of
  §2.13.2/5.

Malformed escapes and unrepresentable characters produce
`syntax.invalidCharacterLiteral`; a malformed escape preserves the
precise logical escape parameters and written span, an absent execution
encoding uses the whole written token or macro invocation with reason
`unrepresentableCharacter`. An empty quoted token is already rejected
at the lexical boundary. JSON preserves the exact character data, source
range, computed type, diagnostics and macro origin. Character type
identities share only compatible target representations: char width,
plain-char sign and narrow encoding; wchar_t width, underlying type and
wide encoding. Unrelated pointer and long widths do not split char or
wchar_t types.

The former #331 escape groups 2.13.2/3 and 2.13.2/4 now also test the
actual typed ordinary character nodes and become FULL. 2.13.2/1 and
2.13.2/2 are FULL for the documented target policy. 2.13.2/5 remains
PARTIAL for the absent alternate encoding. 2.4/1 retains only the
floating literal conversion residual (#333). Preprocessing character
arithmetic is unchanged; no ordinary character promotions, declaration
type completion, string-array types or later integer conversions are
introduced here.

## Explicit UCN fallback execution mapping (#539)

An ordinary character literal whose source character has no representation in
the selected execution set can now use an **explicit, optional** mapping.
The default policy remains disabled: missing mappings cause the existing
`syntax.invalidCharacterLiteral` diagnostic with reason
`unrepresentableCharacter`. This is an implementation-defined profile,
not a universal C++03 or host compiler mapping.

The fixture `src/test/resources/fixtures/cpp/03/literals/character-fallback.cpp`
contains `int f() { log('\u00E9'); return 0; }`. ASCII cannot represent
U+00E9, so the first command reports an error and exports a graph with no
value or type for that expression; the second explicitly selects code 65.

```sh
java -jar target/cpg-0.0.1.jar --language cpp03 --cpp-character-profile ascii-wchar32 src/test/resources/fixtures/cpp/03/literals/character-fallback.cpp --json rejected.json
java -jar target/cpg-0.0.1.jar --language cpp03 --cpp-character-profile ascii-wchar32 --cpp-char-fallback U+00E9=65 src/test/resources/fixtures/cpp/03/literals/character-fallback.cpp --json mapped.json
```

The successful CharacterLiteral has decoded source text é, its unchanged
raw spelling, exact `characterCodes: [65]`, `characterValue: 65` and
HAS_TYPE CHAR. For a macro-generated literal the same fields and value
are retained, with physical fragment at the invocation and macro token
origin at the definition. A raw extended source character follows the
same execution mapping. A mapping to zero is explicit, not absence.
Independent units may map the same character to different values; their
otherwise compatible character types remain identical.

`CppCharacterFallback` is an immutable snapshot of two maps (narrow and
wide, Unicode code point to exact nonnegative BigInteger). Attach it to
a `CppCharacterProfile` with `withFallback`, then select that model on the
translation unit. CLI options `--cpp-char-fallback` and
`--cpp-wchar-fallback` accept comma-separated `U+HHHH=decimal` entries
(4–6 hex digits for the code point). The JSON target metadata saves both
canonical sorted maps as `cppNarrowFallback` and `cppWideFallback`.
The exact ordered selected execution codes of a new character literal are
stored as an array of integers; old character nodes without that array
remain readable. Existing profiles and historical JSON without fallback
metadata retain the disabled policy.

Only valid C++03 UCN keys absent from the primary execution set may be
configured; an attempt to override a primary encoding is rejected.
Duplicate, malformed or invalid Unicode keys and negative or fractional
codes are invalid. Explicit fallback codes must fit the nonnegative
range of the configured target type: for signed 8-bit char the maximum
is 127, for unsigned 8-bit char it is 255. This stricter fallback
configuration rule rejects rather than reinterprets an out-of-range
requested code; the existing interpretation of **primary** raw codes
(e.g. Latin1 233 as signed char -23) is unchanged.
For example `--cpp-wchar-fallback U+1F600=60000` works with the
unsigned 16-bit wchar_t BMP profile. An unmapped source character still
receives the exact original diagnostic. A numeric escape is not a UCN and cannot access the fallback, even if
its numeric digits happen to equal a configured key. It is checked against
the target storage domain, not the primary scalar encoding (#576).

This policy affects only ordinary character literal values. String
literals, preprocessing arithmetic, stringization, token pasting and
`#line` filename decoding continue to use their original mechanisms.
A pasted token may subsequently be interpreted by the ordinary parser
using the unit's explicit policy; the paste itself is unaffected.
All requirements of 2.13.2/5 are now checked including the explicit
fallback vector T2, and the same coverage group becomes FULL.

## Exact floating literal forms (#333)

The fixture `src/test/resources/fixtures/cpp/03/literals/floating-literals.cpp`
contains:

```cpp
int f() { log(.5,5.,1e2,1.5F,2.0L); return 0; }
```

```sh
java -Duser.language=fr -Duser.country=FR -jar target/cpg-0.0.1.jar --language cpp03 src/test/resources/fixtures/cpp/03/literals/floating-literals.cpp --json floating.json
```

Each argument is a distinct FloatingLiteral. The requested precision is
DOUBLE, DOUBLE, DOUBLE, FLOAT and LONG_DOUBLE respectively, as indicated
by the original C++03 suffix. The exact written mantissa (including
leading/trailing zero digits and the decimal point), the signed decimal
exponent as BigInteger (zero when omitted), the required precision and
raw spelling are independent typed properties. The exact mathematical
number is the integer `significand()` multiplied by
10 raised to `decimalExponent()`; the latter subtracts the count of
fractional digits from the written exponent. No such power or rounded
host floating value is materialized. The representation handles very
large positive and negative exponents, including beyond machine integer
and BigDecimal scale bounds, without allocating memory proportional to
the exponential magnitude. A written zero is an exact zero significand,
not a missing value. A leading unary minus remains a separate node.

The grammar uses ASCII decimal digits; the fraction or integer digits
may be absent, but not both. A decimal point or exponent is required.
An exponent has e/E, optional +/-, and at least one digit. The only
suffixes are f/F or l/L. Thus 09.00E-02f, .5, 5., 1e2L and 1.e+02
are valid even under a comma-decimal host locale; 1e+, 1Ex, 1.0ff and
1e2u are not. The phase-three pp-number boundary is unchanged, including
macro replacement and paste. Malformed apparent decimal floating forms
now produce `syntax.invalidFloatingLiteral`, with parameters
[logical spelling, grammar constraint] for the whole written token or
macro invocation. Unknown non-floating candidates and invalid integer
literals retain their original diagnostic mechanisms. Stringization and
directives still process raw pp-numbers before ordinary conversion.

The exact syntax is **not** a claim of representability in the target:
no floating storage or precision/range model exists yet in the target
profile. This task does not manufacture HAS_TYPE, rounded constants,
infinities, or false signed-integer constants for a floating node.
#334 will supply the explicit target floating profiles, corresponding
semantic type identities and out-of-range diagnostics with range
boundaries; astronomical exponents are retained exactly until that
analysis (including a zero mantissa). This is why 2.13.3/1 is PARTIAL
rather than FULL. 2.4/1 remains PARTIAL solely for the typed
representability result in #334; 2.9/1 is FULL for the actual conversion
of pp-number 1.5e2 into its exact ordinary FloatingLiteral. JSON and
the real packaged CLI preserve the exact syntax and spelling.

## Target floating types and exact binary rounding (#334)

The fixture `src/test/resources/fixtures/cpp/03/literals/floating-types.cpp`
contains `int f() { log(1.0f,1.0,1.0L); return 0; }`. Run:

```sh
java -jar target/cpg-0.0.1.jar --language cpp03 src/test/resources/fixtures/cpp/03/literals/floating-types.cpp --json floating-types.json
java -jar target/cpg-0.0.1.jar --language cpp03 --cpp-long-double-format binary64 src/test/resources/fixtures/cpp/03/literals/floating-types.cpp --json equal-formats.json
```

The three exact source literals have distinct HAS_TYPE targets FLOAT,
DOUBLE and LONG_DOUBLE, even when two or all three target numerical
formats coincide. The default **project** profile for both ILP32 and
LP64 is binary32, binary64, binary80 respectively, independently of the
host JVM/CPU/operating system. These names specify numerical precision
and exponent range, not C++ object storage size or alignment:

| Format | Significant bits p | Minimum normal exponent | Maximum normal exponent |
| --- | ---: | ---: | ---: |
| binary32 | 24 | -126 | 127 |
| binary64 | 53 | -1022 | 1023 |
| binary80 | 64 | -16382 | 16383 |
| binary128 | 113 | -16382 | 16383 |

The explicit `CppFloatingProfile` selects one such format (or UNKNOWN)
for each language type on an immutable translation unit data model.
Options `--cpp-float-format`, `--cpp-double-format` and
`--cpp-long-double-format` accept binary32, binary64, binary80,
binary128 or unknown. Known wider types must contain the values of
known narrower types. Non-default formats are stored as an atomic group
`cppFloatFormat`, `cppDoubleFormat`, `cppLongDoubleFormat` on the
translation unit; old JSON without this group uses the fixed default.
The type pool distinguishes the language kind and relevant numerical
format, not unrelated pointer/integer widths.

For known formats, finite positive decimal values are rounded using
exact integer arithmetic to nearest, ties to even, with subnormals.
The rounded value is stored as two **graph** properties:
`floatingConstantCoefficient` (BigInteger) and
`floatingConstantExponent` (Integer), meaning coefficient times
2^exponent. Normal nonzero results have a p-bit coefficient;
subnormals have fewer bits at the minimum scale; exact zero is
coefficient 0 and exponent 0. For 1.0f under binary32 the pair is
(8388608, -23); for 1.0L under binary80 it is (9223372036854775808, -63).
The original decimal mantissa, exponent, requested type and raw
spelling remain unchanged. No Java float/double conversion is involved.
The exact algorithm compares integer ratios, tests the full finite range
and rounds the quotient by comparing twice the remainder to its
denominator. Coarse decimal-order bounds reject astronomical nonzero
exponents before materializing a power of ten; the remaining power is
bounded by the written mantissa length and finite format.

The conservative **chosen profile policy**, not a claim about every
C++03 implementation, rejects any strictly positive magnitude below
the smallest positive subnormal or above the largest finite value.
It does not substitute zero, infinity or a wrapped exponent. Exact
zero is valid for any written exponent. The diagnostic
`type.unrepresentableFloatingLiteral` is SEMANTIC/ERROR and carries
[raw spelling, language kind, numerical format, aboveMaximum or
belowMinimum]. It preserves the original literal and source range
(including the macro invocation when generated), does not invent a
type edge or rounded value for that erroneous occurrence, and permits
following independent syntax to survive. In UNKNOWN numerical format
the suffix still establishes the language kind (HAS_TYPE), but neither
rounded value nor range diagnosis is guessed, even for zero.
With constants-only analysis a known valid literal has its rounded
pair without creating HAS_TYPE; full/type-selected analysis applies
the semantic diagnostic threshold as in the integer range contract.
Syntax-only creates neither derived property nor type edge.

Corpus 2.13.3/1 and 2.4/1 are now FULL: actual types, correct suffix,
exact finite range and precision policy, direct/macro tokens, JSON
and both supported/unknown profiles are checked. The tests use exact
dyadic decimal spellings of half-way positions, adjacent coefficients,
largest subnormal, smallest normal, minimum subnormal and maximum
finite of all four formats. This is literal rounding and type identity,
not floating arithmetic operations or mixed conversions, and it does
not change the preprocessing arithmetic model.

### Boolean literals

```cpp
bool f() { return true; } bool g() { return false; }
```

Parse this input with the public CPP03 `Parser` or the packaged CLI
(`--language cpp03 --json graph.json input.cpp`). The graph contains distinct
`booleanLiteral` nodes with native Boolean `booleanValue` properties. Both
`HAS_TYPE` edges target the same `BOOL` computed type. When constant analysis
is requested, `booleanConstantValue` is present even for false. An unknown
Boolean expression has no proved constant; integer zero is a different value
and node kind. Syntax-only graphs retain the literal's own value. JSON round
trips preserve both values, type identity, and the physical fragment; macro
tokens also preserve their expansion and origin links. Boolean literals can be
conditions and branches of the supported conditional expression without
rewriting them to integer literals.

Address-of a Boolean literal remains for #350, rejection of signed/unsigned/
short/long bool specifier combinations for #339, and actual Boolean-to-int
promotion values for #465. These residuals explicitly keep the two corpus
groups partial. This task does not add general Boolean expression folding.

### Five literal kinds and the preprocessing-number boundary

```cpp
#define V 3.14
int f() { log(42,'A',V,"ok",true); return 0; }
```

Save this input in a file and use the public CPP03 `Parser`, or run the
packaged CLI with `--language cpp03 --json graph.json input.cpp`. The five
call arguments remain in source order as integer, character, floating,
string and Boolean syntax nodes. Before analysis the literal forms and
decoded values already exist. Full analysis supplies the integer `INT`,
character `CHAR`, floating `DOUBLE` and Boolean `BOOL` type edges and the
supported constant properties. For the default binary64 double, the exact
written value 314 × 10⁻² has the rounded pair 7070651414971679 × 2⁻⁵¹.
The string is still a distinct `StringLiteral`; its array type is deferred
to #358. An unresolved call has no proven integer result, while the final
return expression has the proven integer value zero.

At phase 3, both `42` and `3.14` are preprocessing-number tokens: they
carry a spelling and physical range, not a language value or type.
After conversion to ordinary phase-7 literals the graph can express their
values and types. The written `V` invocation and its replacement token
`3.14` remain linked through macro provenance. `STR(3.14)` using
`#define STR(x) #x` creates string text, not a floating value. The same
number in inactive code is retained as inactive source, not an ordinary
literal. Invalid whole token `1e+` has no type or numerical value and
reports a stable syntax diagnostic; subsequent declarations remain
available. JSON round trips preserve the distinctions, ranges and links.

`NodeReplacer` can replace one call argument in the immutable syntax tree,
sharing all unchanged arguments and other unaffected subtrees. It does not
mutate the old tree or recompute semantic facts for the replacement. This
test closes the five-kind and preprocessing-number boundary groups; it
does not claim full array typing or general call evaluation.
