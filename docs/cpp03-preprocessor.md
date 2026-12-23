# C++03 preprocessing

The source reader replaces trigraphs before removing backslash–newline pairs. For example, physical lines ending with `??=define N 1??/` and then containing `6` form the logical line `#define N 16`. The `6` still maps to physical line two. LF, CRLF and CR are supported.

Logical lines and lexer tokens refer to the original UTF-16 source. A token spanning a splice retains the original spelling in its physical fragment. Ending the file without a newline does not create a character or move the physical EOF.

These source-reading phases do not execute directives or expand macros. The public parser uses the translated characters for the syntax it already supports.

## Preprocessing tokens

The preprocessing reader sees logical spelling and the original fragment for each token, together with whether whitespace or a comment separates it from what came before and whether it starts a logical line. A splice does not add whitespace. Thus the opening parenthesis after `F` in `#define F(x) x` is adjacent, while a comment between a name and its opening parenthesis separates them. A hash inside a quoted literal remains part of that token.

Preprocessing numbers can include suffixes such as `16UL`. The preprocessing stream also preserves `##` and `%:%:` as individual tokens and recognizes a header name after a line-leading include introducer. This does not run the directive. Ordinary C++ tokens still use the existing lexer view, which discards whitespace and comments and keeps its public token types.

## Recognizing directives

The ordinary `Parser` starts a directive reader for each translation unit. A line-leading `#`, `%:` or `??=` introduces a directive. A hash in another position, in a literal or in a comment does not. The directive name is read as written in the preprocessing token stream and is not expanded.

The translation unit has a `HAS_DIRECTIVE` edge to each recorded occurrence; JSON preserves its original range and outcome. A null directive records `noEffect`. Other recognized directives are marked `deferred` unless described below: this step does not include headers. Unknown directives record `unsupportedDirective` and a preprocessing error; forbidden inter-token whitespace such as vertical tab records `invalidWhitespace` and a preprocessing error. Space, horizontal tab and space represented by comments are accepted. In each case the reader skips just the directive's logical line and the C++ parser can continue with the next line.

## Messages and pragmas

`#error MSG unavailable` reports an error, and `#warning keep going` reports a warning (an extension). The message uses the original preprocessing token spellings, with gaps reduced to single spaces. For example, `#error "two   spaces"` keeps all three spaces inside the quotes. Message tokens are not macro-expanded. A bare `#error` has an empty message and still reports an error.

An unrecognized pragma such as `#pragma ascend custom` records the name `ascend`, original range and `ignoredPragma` status without a diagnostic. Diagnostics link back to their directive occurrence through `HAS_DIAGNOSTIC` and survive JSON export. If export succeeds, the CLI returns 1 for an error and 0 for a warning or ignored pragma alone. Parsing still continues after the directive. Conditional activity for simple conditions is described below.

## Conditional groups

The conditional stack belongs to one translation unit. For `#if` and `#elif`, the default evaluator accepts only `0` and `1`. The first true branch wins; `#else` is selected only if no earlier branch won. After selection, no later condition is evaluated. Inside a skipped parent, nesting is tracked without executing ordinary directives, so a hidden `#error` stays silent.

A skipped body is recorded as `cpp.inactiveCode` with its original half-open range and its local selection condition; the translation unit links to it via `HAS_INACTIVE_CODE`. For example, the final `#else` after `#if 0` and `#elif 1` has condition `!(0) && !(1)`. Nested skipped bodies can give overlapping ranges, but are removed from parser input only once. Unexpected or repeated boundaries and trailing operands on `#else` or `#endif` are diagnosed without blocking the next valid declaration. An unclosed group is reported at its opening directive.

## Object-like macro definitions

Active `#define NAME replacement` registers an object-like macro for the current translation unit, even inside a C++ block. A definition may have an empty replacement. The token list retains internal separation and physical token locations, not leading or trailing whitespace. `#define F (x)` is object-like; `#define F(x) x` registers a function-like macro.

Active `#undef NAME` removes the definition; an unknown name has no effect. Malformed directives and directives in inactive branches do not mutate the table. The graph retains written definitions and their ranges, including those subsequently removed. Macro names never replace written directive keywords. Object-like names in ordinary C++ code are expanded as described below.

### Testing whether a name is defined

`#ifdef NAME` selects its branch when the name is in the current translation unit's macro table. `#ifndef NAME` does the reverse. Both an empty definition and a definition with replacement `0` count as defined. After `#undef NAME`, the name is absent.

A checked directive needs exactly one identifier. Missing or extra operands produce a preprocessing error and the JSON outcome `invalidCondition`; recovery treats the condition as false. The same malformed directive within an inactive outer branch is not evaluated or diagnosed.

### Object-like replacement and rescanning

In active ordinary code, a macro name is replaced by its current token list. An empty list produces no token. For example, with `EMPTY` empty, `PLUS` defined as `+` and `WIDTH` as `16`, `return EMPTY x PLUS WIDTH;` becomes a return of `x + 16`.

The replacement is rescanned for other active object-like names. A name already being expanded on that chain is left as a token, which also stops indirect cycles. Generated tokens use the original invocation range; they cannot introduce new directives. Macro expansion inside directive operands remains out of scope.

### Tracing a macro in the graph

Follow `HAS_MACRO_EXPANSION` from a syntax node to an invocation contained in its original range. An addition can therefore point to the macro that supplied its operator as well as to a macro that supplied an operand. The translation unit also links to empty invocations, which produce no syntax or output tokens.

Follow `HAS_MACRO_DEFINITION` from an expansion to the definition active at that use. `NESTED_MACRO_EXPANSION` retains rescans, using the written nested name's range. Follow `HAS_MACRO_TOKEN` from an expansion to an emitted token and then `MACRO_TOKEN_ORIGIN` to its written token in a definition or argument. Use `macroTokenIndex` to order tokens; graph edges are unordered. Separate uses are distinct nodes, and later redefinitions do not change older links. These nodes and edges survive JSON export and import.

### Redefining an object-like macro

The written replacement lists are compared before any expansion. Token count, order, spelling and the presence of a gap at each token boundary must match. The amount of whitespace does not matter, and a comment acts as a gap. Equivalent redefinitions do not warn. For a conflicting valid object-like definition, the parser reports a warning and uses the new definition from that point. For example, redefining `TILE` from `16` to `32` does not change the definition linked to an earlier use. This warning-and-continue behavior is recovery for an ill-formed redefinition; the CLI still exits 0 if there are no errors.

## Translation-unit settings

Set defaults with `ParserConfiguration.builder(Language.CPP03).translationUnit(options)`. A `TranslationUnitOptions` holds the working directory, ordered include directories and ordered `MacroOperation` values. `parse(StringSource, options)` and `parsePath(path, options)` override the defaults for one call. Lists are immutable snapshots. Relative file paths resolve against the unit directory; include paths are available to a resolver in the supplied order. Direct headers are looked up and inserted as described below.

With `--language cpp03` and the conditional example in `mode.cpp`:

- `-DTILE=8 -DDEBUG=1 -UDEBUG -Ione -I two mode.cpp` selects the branch returning `0`.
- `-D TILE=16 -U DEBUG -DDEBUG=1 -I one -Itwo mode.cpp` selects the branch returning `16`.

`-DNAME` means `-DNAME=1`, while `-DNAME=` uses an empty replacement. `--working-directory DIR` sets the unit's working directory. Without export options the CLI parses without writing output files. No compilation database is required.

### Function-like definitions

An opening parenthesis immediately after the name starts a function-like definition. The parameter list may be empty; otherwise it contains comma-separated unique identifiers. A duplicate name, malformed list or missing closing parenthesis reports an error and leaves the previous definition in effect. A valid redefinition compares the macro kind, ordered parameter names and written replacement list. A conflict warns and installs the new definition at that line.

The definition's `macroKind` and the `HAS_MACRO_NAME` and `HAS_MACRO_PARAMETER` token edges retain the original ranges through JSON. Parameters use `macroTokenIndex` for order. A function-like name by itself is not expanded.

### Collecting function-like arguments

A function-like name followed by `(` starts an invocation, even on the next logical line. The outer comma separates arguments; commas inside literals or nested parentheses do not. `F()` has no arguments for a zero-parameter definition but represents an empty argument for a definition that expects one. Raw argument ranges, count and closing parenthesis are available through the invocation graph.

The scanner looks for the matching close before using a recovery delimiter. If EOF or a new directive prevents completion, recovery leaves the nearest outer `;` or `}` available; otherwise it stops at the directive or the opening logical line boundary. A failed expression retains independently parsed complete arguments as syntax children for name lookup, not for evaluation.

### Ordinary argument substitution

The preprocessor substitutes an argument into each ordinary parameter occurrence after expanding object-like macros in that argument. An unused argument produces no code. For example, `SQUARE(get())` with `SQUARE(x)` defined as `((x) * (x))` creates two separate call nodes. Both resolve to the function `get`; their `MACRO_ARGUMENT_ORIGIN` edges lead to the same written `get()` range. The expansion links back to the definition that was active at the call. These distinct nodes and shared origin survive JSON export. The generated syntax retains the invocation's physical span; the origin edge identifies the narrower written argument.

Stringification, token pasting and general rescanning of nested function-like invocations are outside this step.

### Rescanning at the source boundary

With `#define APPLY(x) ((x) + 1)` and `#define ALIAS APPLY` on separate lines, `ALIAS(2)` expands to `((2) + 1)`. The generated `APPLY` takes the opening parenthesis and arguments from the original source. In JSON, follow `NESTED_MACRO_EXPANSION` from the outer `ALIAS` to `APPLY`; each expansion links to its own active definition. The nested expansion retains the written `APPLY` token in the alias definition, while its `HAS_MACRO_INVOCATION` edge gives the original `ALIAS(2)` range and argument.

The closing delimiter and recovery still belong to the original source. An incomplete call cannot consume a following directive. An empty replacement leaves the next source token alone, and a generated `#` is never a directive opener. Written nested calls such as PLUS(PLUS(2)) are prescanned before substitution, and the graph records their invocation ancestry even when generated syntax shares a physical range. A blocked token carries its suppression when substituted later; a fresh written use is independent. The same rule applies to a fully generated functional invocation: an active macro name becomes unavailable even if no opening parenthesis is yet visible. With F(x) → x, ALIAS → F(F) and PASS(x) → x, both ALIAS(2) and PASS(ALIAS)(2) leave the ordinary call F(2), whereas PASS(F)(2) expands to 2. The occurrence that was blocked stays blocked through later substitution and physical suffix rescan; a different F(2) is still eligible.

### String literal nodes

A single ordinary string token and a single L-prefixed token both produce a StringLiteral. Its stringValue is decoded, its wide flag distinguishes the two spellings, and its physical range identifies the written token, including quotes and any prefix. JSON retains these fields separately. Macro-emitted tokens use their invocation range and the existing token-origin edges. C++03 escape decoding lives in the parser; the shared node does not assume C++ syntax or a target execution encoding. Adjacent ordinary strings are joined, and adjacent wide strings are joined separately. Each token is decoded first: "\\xA" "B" is a newline and B, not one larger hex escape. A joined StringLiteral has ordered part nodes with their own spelling and range; a macro-generated part links to its exact emitted token. JSON retains that order and provenance. Original C++03 leaves mixed width undefined; this parser reports one diagnostic and keeps the individual fragments without inventing a joined value.

### Direct stringizing

A functional replacement may use # (or %:) only before a parameter. STR(N) with STR(x) defined as #x yields N even when N is a macro. One space replaces separating whitespace or comments; edge whitespace is discarded. Quotes and backslashes within literal tokens are escaped in the generated token. The StringLiteral retains the invocation range; MACRO_ARGUMENT_ORIGIN and the expansion edges preserve the written argument and definition. A wrapper defined as XSTR(x) → STR(x) prescans its ordinary parameter first: with N defined as 16, STR(N) gives N and XSTR(N) gives 16. Generated argument tokens keep their written origins and links to the outer argument. Complete generated invocations support mixed uses: ordinary positions receive expanded tokens, while # receives the input tokens of the inner invocation itself. With ARG defined as 4, BOTH(x) → #x, x produces "ARG", 4. The C++03 rule escapes every backslash inside a character or string literal, including the initial backslash of an explicitly written UCN; the implementation-defined exception in C99 is not used (see WG21 [N1566, 2004 comparison](https://open-std.org/JTC1/SC22/WG21/docs/papers/2004/n1566.htm)). For example, `STR("\u03B1")` emits `"\"\\u03B1\""` in C++ spelling, whose decoded value consists of a quotation mark, the six written characters of the UCN, and another quotation mark. A bare identifier UCN instead gives `"\u03B1"`, decoded to α in the graph's Unicode string model. Both paths produce a single narrow token even for a wide input literal. An invalid stringization result is undefined in C++03; the static profile rejects it before further rescan (without replaying source-file translation phases), with `preprocessing.invalidStringization` for ordinary source or the existing directive-specific diagnostic. For example, stringizing a lone backslash cannot yield a valid string literal and cannot trigger an include-provider lookup. This is not a native execution claim and does not fix an unspecified order for multiple #/## operators.

### Direct token pasting

Object-like and direct function-like replacements support ## (also %:%:), but not at either edge of the definition. A parameter next to the operator supplies its written tokens, without prescan; only the adjacent boundary tokens are joined. Each join must re-lex as exactly one preprocessing token. This project processes chains left to right and uses an internal placemarker for an empty paste operand as a profile extension, not a strict C++03 guarantee. The result can itself expand as a macro. Invalid pastes report an error and do not supply a value. JSON retains both argument origins of a pasted name. For XCAT(a,b) defined as CAT(a,b) and N defined as 16, XCAT(1,N) produces 116. The outer parameters use ordinary prescan, then the complete generated CAT call supplies its resulting tokens raw to the same paste engine. JSON links each operand to the original outer argument and its defining token. A complete plain function-like call formed by replacement is recognized both in the main stream and within an outer argument. Written inputs are captured before prescan; ordinary arguments expand within their own boundaries before the replacement rejoins the surrounding rescan. Independent argument views support mixed ordinary and operator uses: ordinary positions are prescanned, while # and positions adjacent to ## retain the inner invocation input. With ARG = 4, pARG = 16 and p4 = 99, a generated MIX(ARG) for MIX(x) → x + p ## x produces 4 + 16. At the root of ordinary source expansion an open generated argument list can consume following written tokens up to its matching closer. For example, if PREFIX → ADD(4, then PREFIX 6) calls ADD(4,6); following syntax is not consumed. A mixed input argument without a contiguous physical spelling has no fragment, but its individual tokens and origin edges retain exact written sources. Failed lookahead recovers at the source boundary. During ordinary prescan of a written outer argument, the same continuation is restricted to that argument’s own tokens, including when an inner physical functional invocation supplies the generated opener. Its raw input is unchanged, and borrowed tokens retain the outer argument origin. A failed list cannot consume a sibling argument or the outer closing delimiter. The same continuation is available when expanding conditional operands, computed includes and macro-expanded line controls. Each directive uses its own logical-line token sequence with an EOF sentinel. Conditional operands normalize written defined tests before rescan; include resolution and presumed coordinates consume only the resulting operand. A failed mixed call reports the directive’s usual diagnostic without reading a later logical line.

### Recovered macro arguments are not executed

A call with the wrong argument count carries one preprocessing diagnostic and one error expression spanning the full call. Its recoverable written arguments retain order, coordinates and ordinary name lookup; a malformed argument can be omitted, and unknown names keep no declaration link. A written a++ in a discarded argument is retained as recovery-only postfix syntax. Its operand can resolve, but recovery establishes no executed increment, call or data/control flow. Existing JSON error expressions without children remain readable.

### Preparing condition tokens

For an eligible #if or #elif, both defined NAME and defined(NAME) check the current macro table without expanding NAME. Other macros are expanded within the directive line, and an ordinary remaining identifier contributes 0. A malformed written defined, a macro-generated defined, or a token outside the supported condition token profile produces one invalidCondition mark and takes the false branch. Skipped #elif is not checked. A valid #if 0 has no mark. The parser validates grouped operands, unary and binary precedence, and right-associative conditional operators before the evaluation boundary. Even an operand that a future evaluator can skip must be syntactically complete. Casts and trailing tokens are invalid.

### Decoded condition operands

The default C++03 preprocessing profile decodes integer operands in collapsed signed and unsigned 64-bit ranges, with decimal, octal, hexadecimal and the U/L suffix families. A single narrow character uses the profile’s 8-bit Unicode mapping; a wide character uses the code point, with the same escape decoding as string literals. For a narrow multi-character operand, validate all decoded units and pack them left to right, retaining the last four bytes; interpret the packed value as signed 32-bit and sign-extend it to signed 64-bit. A wide multi-character operand uses the last decoded Unicode scalar. For example, the profile gives 'ab' the value 0x6162. These are project choices for implementation-defined C++03 behavior, not host values or portable results. This does not add multi-character literal support to the ordinary AST. A checked directive has HAS_CONDITION_OPERAND links to spelling, exact decimal value, sign, kind and token order. JSON uses a string for the decimal value to preserve every bit. Invalid or out-of-range literals are marked at the operand.

### Condition arithmetic kernel

The condition evaluator kernel operates on the normalized signed/unsigned 64-bit preprocessing profile. Unsigned calculations wrap; unrepresentable signed results, division by zero and out-of-range shift counts are faults. Negative signed right shift is arithmetic in this target. Logical and conditional operands are evaluated lazily; the conditional common type is determined independently of evaluating the unselected arm. The default evaluator now uses this kernel for eligible #if and #elif. Only a nonzero result selects the branch. An evaluated fault produces one diagnostic on the directive, marks invalidCondition and acts false, so later branches remain eligible. The graph retains condition expansions and their definitions separately from ordinary syntax.

### Shared input within a project run

`parseProjectUnits(List<Parser.ProjectInput>)` accepts ordered in-memory units with individual translation-unit options; `parseProject` and `parseProjectPaths` still use the configured defaults. Within one run, equal language, source name and complete text share an immutable preprocessing token snapshot, including physical ranges and logical line boundaries. Each unit scans that input independently: macro definitions and expansions, active branches, inactive ranges and preprocessing diagnostics are recomputed using its own options. Separate parser calls start a new cache, and nothing is written to disk.

### Resolving direct headers

Active literal `#include "tile.h"` tries the directory of the current source, then the configured `-I` directories in order. For an unnamed string, the first step is used only with an explicit working directory. `#include <tile.h>` searches only the `-I` list; relative entries resolve against the translation unit's working directory. There are no implicit system directories. Defined names inside the delimiters are taken literally. A name must be relative and stay inside its candidate directory after lexical path normalization; nested names such as `nested/tile.h` are allowed. This check does not inspect the filesystem or resolve symbolic links: the configured provider controls what can actually be read.

For the conservative CPG profile of §2.8/2 written header-name tokens, see [header-name context](cpp03-lexical.md#header-name-context-and-undefined-written-content-325). Computed names retain the established mapping below.

Only the configured `SourceProvider` is queried. An absent candidate allows the next lookup; any returned source, including an empty file, ends the search. A read error stops this include and reports a diagnostic without blocking later directives or declarations. Malformed literal includes are diagnosed without lookup. Inactive includes are not read. A successful directive records the provider's resolved source name as `resolvedIncludeName`; its tokens are inserted at that position. Macro-formed names follow the rules below.

The C++03 mapping profile for §16.2/5 uses the built-in in-memory provider: accepted simple names within one search directory map to exact, case-sensitive keys. The original portable form is a nonempty stem of nondigits, a period and one nondigit (for example, alpha.h); the resolver can also accept names outside that form, including digits in names. Header spellings are not interpreted as universal-character-name escapes or folded to a Unicode normalization form. This contract concerns distinct plain keys, not explicit provider aliases, normalized path components, or the identity rules of a host filesystem. A standard name such as cassert is processed when supplied through the provider or an explicit CLI -I directory; CPG does not ship SDK headers.

### Syntax stream coordinates

Syntax consumes tokens in stream order, not in physical-offset order. The syntax input can distinguish two occurrences of one immutable source while retaining each original name and character range. A syntax node that spans different occurrences has no single fragment; its children keep their own ranges. Macro-argument recovery attaches to the particular failed token in that stream. These rules apply to direct header occurrences.

### Nested and repeated headers

Occurrences in one translation unit share its macro table: definitions and removals made in a header are visible after returning. Each occurrence has its own cursor, coordinates and conditional stack, so header condition mistakes do not close a parent group. By default, up to 256 nested entries are allowed, with the primary file at depth zero. A declined entry reports a diagnostic without calling the provider; parsing resumes in the including file. Only the primary EOF is emitted.

The CPG links syntax and preprocessing nodes in an included file to the directive that introduced that occurrence (`FROM_INCLUDE`). A parent include links to nested directives via `HAS_NESTED_INCLUDE`. The entered includes carry a one-based `includeOrdinal` in depth-first entry order, including empty and repeated headers.

A mixed-file expression has no `fragment` field in JSON. Its children keep their own positions; an omitted child fragment does not change the inherited source. A zero-length error location is still a real fragment.

The CLI treats absent paths, directory candidates and non-directory ancestors as misses and continues the explicit include search. Access denied and other I/O errors stop that lookup only; the diagnostic and graph keep the attempted path. Include errors exit 1 with or without JSON; unreadable primary input and export errors exit 2.

The include graph distinguishes the written operand, the path actually passed to the provider, and its opaque resource identity. Quoted includes in a header start from its entry path, even if the provider reports a different source name. Unmapped rooted and lexically escaping literals remain rejected before any provider read.

An embedding application may opt into exact absolute-literal aliases with the fourth `TranslationUnitOptions` argument. Map the written header name without its delimiters to an already supplied relative provider key. The parser calls that key once, never the written absolute name. Unmapped absolute names are diagnosed without reads. The standalone CLI supplies no aliases and retains default denial.

A nonliteral include operand is macro-rescanned on its logical line before adjacent string concatenation. It must form one narrow quoted name or one angle form. Quoted spelling is not decoded; an angle name retains one space for each interior gap (including after the opening bracket) and discards the gap before the closing bracket. A malformed result does not call the provider. Direct literal operands remain untouched. The explicit absolute-name aliases apply only to a literal written in the directive, not a name generated by macros.

### Once and unrecognized pragmas

The active, exact `#pragma once` extension marks the current provider source identity for this translation unit. Later includes that resolve to that identity remain in the graph as `includeSkippedPragmaOnce`, but do not enter a new header or insert its tokens. Separate sources with equal contents are not aliases, and another translation unit starts with no marks. Inactive pragmas have no effect. Unknown pragmas keep their name and range as `ignoredPragma`; `#pragma once extra` is ignored with a warning and does not mark its source. The existing nesting limit still prevents additional provider reads when the current request has not already resolved to a known once-protected source.

The non-negative `TranslationUnitOptions.maxIncludeDepth` (CLI: `--max-include-depth N`) defaults to 256. The primary source is at depth zero. Exceeding the limit skips only the attempted entry, reports the limit and include chain, and retains the remaining partial graph. A proven once-suppressed self-include does not need an entry.

Depth zero keeps active includes as `skippedByConfiguration` without searching headers. `includeHeaderSpelling` is present only when a header spelling is known after expansion; an unresolved operand has no guessed name. An empty include still reports a malformed directive, and a complete written name with undefined content is also diagnosed before any lookup. Local macros, inactive groups and ordinary parsing are unchanged. `includeOperandSpelling` retains the original operand verbatim.

## Missing angle headers

After all configured locations miss an angle include, an exact C++03 standard header name (including the C-compatible names) is allowed to be absent. Add an SDK name per translation unit with `allowedMissingHeaders` or repeat `--allow-missing-header NAME`. Names match in full after macro expansion, not by basename. Allowed absence records `includeMissingAllowed` and an INFO diagnostic; filtering INFO does not remove the outcome. Quoted misses, denied access and read errors still report errors. A readable header, even an empty one, still enters normally.

## Condition uncertainty

A checked, valid condition can carry the boolean `DirectiveOccurrence.BRANCH_MAY_CHANGE` property if a preceding skipped header could change one of its macro dependencies. This includes allowed missing headers and depth zero. A later definite definition or undefinition fixes that name until another skipped include. Expansions and `defined` operands are tracked. Read the flag through `graph.property`; it survives JSON and does not change the actual selected branch. Invalid and unevaluated conditions do not carry this flag.

`branchMayChange` describes the tested condition. The boolean `Properties.MAY_BE_ABSENT` (`mayBeAbsent`) instead marks a particular AST occurrence controlled by that condition, including nested branches and headers entered there. Read it via `graph.property`; JSON keeps it and the semantic edges for the observed configuration. A conditional literal does not mark the common surrounding call or function.

## Inspecting a partial graph without an SDK

Export with `--json partial.json` (and `--svg partial.svg` if Graphviz is available). Exit 1 can still mean the exports succeeded and contain usable partial results. An omitted header's directive carries its requested spelling, location and outcome; the diagnostic distinguishes an allowed miss from a required one. A call with no proved target retains its name, arguments and local references without a fabricated `CALLS` edge. A second parse with an available SDK can add the target without altering the original graph. Under `--allow-missing-header sdk/tile.h`, an allowed miss alone does not make the CLI fail.

## Comparing configurations of one source

For a source whose `#if TILE_SIZE == 16` selects `fast()` rather than `slow()`, run the same file with `-I sdk/include` and compare JSON with and without `-DTILE_SIZE=8`. A guarded header can supply the default, but the configured value wins when the header keeps existing definitions. Follow `HAS_MACRO_EXPANSION` from the condition and `HAS_MACRO_DEFINITION` to the definition actually used, then `CALLS` from the selected call to its declaration. A missing header can make the observed branch uncertain without removing its known target. Search paths and `-D`/`-U` operations are processed in the specified order; `-DDEBUG=0` still satisfies `#ifdef DEBUG`.

## Physical and presumed line numbers

`Fragment` always retains original positions and UTF-16 offsets. A written numeric `#line N` starts presumed numbering at the next physical line after the logical directive, including any splices. The operand is decimal from 1 through 32767; the counter can subsequently exceed 32767. Invalid numeric forms produce a diagnostic and leave the previous mapping in effect. Inactive directives have no effect. `PresumedLocations.fragment(graph, node)` reads the presumed range; checkpoint relationships are retained in JSON without embedding source text. Each include occurrence starts its own count, and returning to its parent resumes the parent's mapping. A single narrow string in `#line N "name"` sets the presumed filename and is decoded using normal escapes. Numeric-only checkpoints retain that name. The CLI displays both locations when they differ; the graph preserves the original physical range separately. Include lookup and `#pragma once` always use the physical source, never the presumed filename. When the written operands do not form a number with an optional single narrow name, the preprocessor rescans them as macro tokens within the same logical line and tries the same grammar. It reports only the final error, leaves the old map, and records available expansion and definition links. Adjacent string tokens never combine for this directive. A valid written form is not expanded. `__LINE__` and `__FILE__` are not implemented here.

### Predefined source location macros

`__LINE__` emits a decimal integer and `__FILE__` emits a narrow string (empty for
an unnamed input). They use the presumed location at the use, not where a
replacement list was defined. An included file has its own mapping; returning
from it restores the including file's mapping. Both values respect `#line`, and
quotes and backslashes in the resulting filename are escaped in the token
spelling. The graph retains physical use positions, nested expansion edges,
and definitions marked `builtIn` with no source range.

### Numeric macros in the cpp03 profile

`__cplusplus` expands to `199711L`. The C++03 standard leaves the presence and
value of `__STDC__` implementation-defined; this profile defines it as `1`.
Both are available in conditional directives and ordinary code and do not
change with a header or a presumed source location. The parser keeps the exact
spelling of decimal literals with one `L` or `l` suffix alongside their integer
value, whether written or expanded. This does not extend the tree's numeric
range or implement additional literal bases. Valid C++03 suffixes such as
`U` and `UL` remain unsupported in ordinary AST expressions; the separate
`#if`/`#elif` integer decoder is unchanged.

### Reproducible translation date and time

`__DATE__` and `__TIME__` use one instant per translation unit, shared by all
its headers. Values are UTC, with an English month name and a blank-padded day
(e.g. `Jan  2 2003` and `03:04:05`), regardless of host locale or time zone.
Pass `--translation-instant 2003-01-02T03:04:05Z` to the CLI or
`TranslationUnitOptions.DEFAULT.withTranslationInstant(Instant.parse("2003-01-02T03:04:05Z"))`
to the Parser for reproducible output. Fixed instants use UTC years 0001–9999.
Otherwise the parser takes one reading from its configured clock when
preprocessing begins. Other translation units take their own reading.

### Protected predefined names

The cpp03 profile protects `__LINE__`, `__FILE__`, `__DATE__`, `__TIME__`,
`__cplusplus`, `__STDC__`, and the operator name `defined`. The C++03 standard
leaves behavior undefined when a source attempts to define or undefine one of
these names. This profile instead diagnoses an active attempt and keeps the
original meaning. An inactive directive has no effect. For ordinary macro
names, conflicting definitions still produce a warning.
A syntactically valid `-D` or `-U` for a protected name yields a diagnostic
attached to the translation unit with the option kind and its 1-based position
among macro settings, but no file location. Parsing and export still run (CLI
status 1). A malformed flag is a command error (status 2), before parsing.

### Macro expansion inside directives

The directive name, a written replacement list, operands of `#ifdef`, `#ifndef`,
`#undef` and `defined`, and form of an `#error`, `#warning` or unsupported
`#pragma` stay as written. Diagnostic messages normalize token gaps but keep
characters inside literals. A name written within a replacement list is
looked up when that macro is used, not when it is defined.

Eligible `#if` and `#elif` expressions expand other macro operands. A skipped
`#elif` does not expand them. A direct `#include` header or valid written
`#line` takes precedence; otherwise their computed operand uses the macro
rescan and is validated once. Inactive non-structural directives are not
executed. A hash produced by a macro cannot introduce a new directive.

### Isolated configurations for one shared header

Use `Parser.parseProjectUnits` with one `Parser.ProjectInput` per input and
its own `TranslationUnitOptions`. A project shares only immutable input
token snapshots, not macro bindings, line mappings, time, diagnostics, or
`#pragma once` decisions. For example, two roots can both include `shared.h`
twice and use `ENTRY` and `VALUE` in their own function. The header uses
`#pragma once`, `#line LOC` and a function named by `FN` that reads
`__FILE__`, `__LINE__`, `__DATE__` and `__TIME__`.
Pass separate `ENTRY=a,FN=left,VALUE=16,LOC=40 "a.dsl"` and
`ENTRY=b,FN=right,VALUE=8,LOC=70 "b.dsl"` bindings and different fixed UTC
instants. Each header appears once per unit; its physical name is still
`shared.h`, but the assumed name and line follow that unit's mapping.
Use individual `-D` options and `--translation-instant` for the equivalent
single-file CLI reproductions. Unit results in the project remain in input
order even with multiple workers.

### Recovering a partial graph after directive errors

Save the following as `src/kernel.cpp`:

```cpp
#define MSG 7
#line 40 "device.dsl"
#if 0
#error hidden
#endif
#error MSG
int twice(int x) { return x + x; }
int run() { return twice(__LINE__); }
```

Run `java -jar target/cpg-0.0.1.jar --language cpp03 src/kernel.cpp --json graph.json --svg graph.svg`
with Graphviz `dot` available. The one preprocessing error is
`device.dsl:43:1 (physical src/kernel.cpp:6:1)` and its argument is the
written token `MSG`. Both exports are written and the exit status is 1,
whether or not an export was requested. The partial graph still has
`run` → `twice` (`CALLS`), both references to the parameter `x`, and
the argument 45 with its builtin origin. The inactive `#error` is not
reported. Replacing only the active error with `#warning` changes the level
and returns 0. An unreadable input or unwritable output returns 2.

An unterminated macro use does not consume the following directive on
recovery; a valid multiline call is still accepted. Wrong-arity macro
arguments can retain name links, but are not an ordinary function call.
Unmatched conditional directives in included files are reported against
the header without changing the including file's active branch.

### Macro lifetime and an alias followed by a call

Only the selected conditional group can install its bindings. If it writes
`#define RESULT VALUE`, ordinary use of `RESULT` looks up `VALUE` then,
not when the definition is read. After `#undef VALUE` and a new definition,
the next expansion therefore uses the new value; the earlier graph still
points to its earlier definition. No binding survives the translation unit.

For `#define BRIDGE PASS` and `#define PASS(x) x`, `BRIDGE` followed
by a written `(RESULT)` can invoke `PASS` even across a newline. The JSON
graph retains the outer expansion, the nested invocation and the exact
written argument instead of treating the alias as a new directive.

### Replacement identity and arguments that disappear after expansion

Macro replacement identity compares token count, order, spelling, and
whether there is whitespace between consecutive tokens. The amount of
whitespace in a gap is immaterial; removing the gap is not. An identical
function-like definition also keeps the parameter names and their order.
A conflicting definition is not a conforming C++03 redefinition; this
analyzer reports a warning and uses the later valid definition as recovery.

An argument written as `EMPTY` is still one collected argument, even when
`EMPTY` expands to no tokens. For example, with `#define KEEP(x,y) x y` and
`#define EMPTY`, `KEEP(8, EMPTY)` yields 8. This is not the same as leaving
the second argument unwritten. Actual argument boundaries are set by the
outer parentheses and top-level commas, before substitution.

### Names and tokens in checked preprocessing conditions

The written operands of both forms of `defined` are tested for membership
before macro expansion. After other macro replacements, remaining names,
including keyword spellings used as operands, become zero. For example,
`#define WORD sizeof` followed by `#if !WORD && !new` selects the branch.
`true`, `false`, and alternative operator spellings such as `and` keep their
roles. A single name such as `static_cast` is not itself a cast.
An actual cast, a malformed token (such as `0x`), and a lexically valid
string used as an integer operand are separate reasons for the same
recoverable condition diagnostic. The condition is false and processing
continues; a skipped `#elif` is not scanned for these errors.

## Reproducible acceptance of the 48 preprocessing statements

The acceptance gate is intentionally narrower than general C++03 coverage. It
pins the 47 published Clause 16 locators and the adjacent-string rule 2.13.4/3,
including their exact English titles. The verifier independently reads the
published manifest and checks each of those rows in the analyzer report. A
missing, duplicate, unexpected or wrong-title row, or a
non-FULL status, an absent executable group, a zero-success group, any failed,
skipped, aborted, unrun or incomplete-container count, or a missing requirement
list or nonempty list of requirements blocks acceptance. A row from a different
corpus cannot replace a required row. The gate does not demand FULL status for
the unrelated published statements.

Run from the repository root with JDK 21, Python 3 and Graphviz available:

```sh
mvn -B -Pall-tests verify
python3 -B -m unittest discover -s .github/scripts
python3 .github/scripts/verify_cpp03_preprocessor.py target/statement-coverage.json
mvn -B verify
```

The verifier is read-only by default; a successful run prints 48/48 FULL and
returns zero. Its regression tests also construct invalid reports to prove each
rejection. The public Parser/JSON acceptance test and the packaged CLI/Graphviz
test use the same
[PreprocessingAcceptance.cpp](../src/test/resources/fixtures/cpp/03/PreprocessingAcceptance.cpp)
fixture. It contains exactly one active function, `ok`, whose argument to
`log` is `tile:16` with distinct written and macro-generated part origins; its
return expression is 16 and the inactive `#error` contributes no diagnostic.
It can also be reproduced directly:

```sh
java -jar target/cpg-0.0.1.jar --language cpp03 \
  src/test/resources/fixtures/cpp/03/PreprocessingAcceptance.cpp \
  --json target/preprocessor-acceptance.json --svg target/preprocessor-acceptance.svg
```

The Analyzer statement coverage workflow performs the same gate on
`current.json` and publishes the report even when the gate fails. On success it
also records `current-revision.json` in the `statement-coverage` artifact:
the checked-out commit and tree IDs and the SHA-256 of the actual report.
After merge, check that the Java and Analyzer statement coverage workflows are
green for the merged revision, then download that revision's
`statement-coverage` artifact. Use a clean checkout at its recorded commit
(the PR merge-preview revision is not the post-merge revision) and regenerate
rather than reuse a stale local report:

```sh
git checkout --detach <commit-from-current-revision.json>
mvn -B -Pspec-statements clean test
python3 .github/scripts/verify_cpp03_preprocessor.py target/statement-coverage.json \
  --compare-artifact /path/to/downloaded/statement-coverage
```

The comparison verifies the artifact's commit/tree and report hash, checks the
48-row gate on both reports, and compares the complete report data, including
the other published rows and counts. An unrelated row may be PARTIAL or
UNCOVERED, but its reported data must reproduce at the same revision. The
`--record-revision <metadata-file>` option explicitly writes metadata for a
fresh report from a clean checkout; it is only needed when producing an
artifact, not for ordinary dry verification. Do not mark the checklist
complete until the merged revision passes both workflows and this comparison.
This is acceptance of the documented static preprocessing/graph behavior,
not a claim that all C++03 is covered or its native code is executed.
