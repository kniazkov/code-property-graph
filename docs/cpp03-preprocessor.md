# C++03 preprocessing

The source reader replaces trigraphs before removing backslash–newline pairs. For example, physical lines ending with `??=define N 1??/` and then containing `6` form the logical line `#define N 16`. The `6` still maps to physical line two. LF, CRLF and CR are supported.

Logical lines and lexer tokens refer to the original UTF-16 source. A token spanning a splice retains the original spelling in its physical fragment. Ending the file without a newline does not create a character or move the physical EOF.

This step does not execute directives or expand macros. The public parser uses the translated characters for the syntax it already supports.

## Preprocessing tokens

The preprocessing reader sees logical spelling and the original fragment for each token, together with whether whitespace or a comment separates it from what came before and whether it starts a logical line. A splice does not add whitespace. Thus the opening parenthesis after `F` in `#define F(x) x` is adjacent, while a comment between a name and its opening parenthesis separates them. A hash inside a quoted literal remains part of that token.

Preprocessing numbers can include suffixes such as `16UL`. The preprocessing stream also preserves `##` and `%:%:` as individual tokens and recognizes a header name after a line-leading include introducer. This does not run the directive. The current C++ parser still uses the existing token view, whose trivia step discards whitespace and comments and whose public token types do not change.
