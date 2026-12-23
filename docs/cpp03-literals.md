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
