# C++03 preprocessing

The source reader replaces trigraphs before removing backslash–newline pairs. For example, physical lines ending with `??=define N 1??/` and then containing `6` form the logical line `#define N 16`. The `6` still maps to physical line two. LF, CRLF and CR are supported.

Logical lines and lexer tokens refer to the original UTF-16 source. A token spanning a splice retains the original spelling in its physical fragment. Ending the file without a newline does not create a character or move the physical EOF.

This step does not execute directives or expand macros. The public parser uses the translated characters for the syntax it already supports.
