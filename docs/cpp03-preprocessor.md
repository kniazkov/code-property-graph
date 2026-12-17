# C++03 preprocessing

The source reader replaces trigraphs before removing backslash–newline pairs. For example, physical lines ending with `??=define N 1??/` and then containing `6` form the logical line `#define N 16`. The `6` still maps to physical line two. LF, CRLF and CR are supported.

Logical lines and lexer tokens refer to the original UTF-16 source. A token spanning a splice retains the original spelling in its physical fragment. Ending the file without a newline does not create a character or move the physical EOF.

This step does not execute directives or expand macros. The public parser uses the translated characters for the syntax it already supports.

## Preprocessing tokens

The preprocessing reader sees logical spelling and the original fragment for each token, together with whether whitespace or a comment separates it from what came before and whether it starts a logical line. A splice does not add whitespace. Thus the opening parenthesis after `F` in `#define F(x) x` is adjacent, while a comment between a name and its opening parenthesis separates them. A hash inside a quoted literal remains part of that token.

Preprocessing numbers can include suffixes such as `16UL`. The preprocessing stream also preserves `##` and `%:%:` as individual tokens and recognizes a header name after a line-leading include introducer. This does not run the directive. Ordinary C++ tokens still use the existing lexer view, which discards whitespace and comments and keeps its public token types.

## Recognizing directives

The ordinary `Parser` starts a directive reader for each translation unit. A line-leading `#`, `%:` or `??=` introduces a directive. A hash in another position, in a literal or in a comment does not. The directive name is read as written in the preprocessing token stream and is not expanded.

The translation unit has a `HAS_DIRECTIVE` edge to each recorded occurrence; JSON preserves its original range and outcome. A null directive records `noEffect`. A recognized directive is marked `deferred`: this step does not define macros, include headers, or evaluate conditionals. Unknown directives record `unsupportedDirective` and a preprocessing error; forbidden inter-token whitespace such as vertical tab records `invalidWhitespace` and a preprocessing error. Space, horizontal tab and space represented by comments are accepted. In each case the reader skips just the directive's logical line and the C++ parser can continue with the next line.
