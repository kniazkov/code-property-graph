# C++03 function types, parameters and redeclarations

## Written parameter clauses (#605)

A newly parsed simple function or constructor owns one `FunctionSuffix` node.
The old `parameters()` API remains an immutable projection of its ordered ordinary
parameters; each parameter actually belongs to the suffix, not to both owners.
Historical JSON with direct parameter children remains readable and round-trips
without synthesizing a suffix whose original spelling cannot be known.

```cpp
int f();
int g(void);
int h(int,...);
int i(...);
int j(int...);
int run(){return f();}
class C{C(void){} int m(int x,const int* p)const{return x;}};
```

Parse with `new Parser(Language.CPP03)` or use
`java -jar target/cpg-0.0.1.jar --language cpp03 example.cpp --json example.json --svg example.svg`.
`f` and `g` take no ordinary parameters, but only `g` contains
`VoidParameterClause` at the actual `void` token. `h`, `i`, and `j` contain
an `Ellipsis` node at the actual three dots; only `h` has
`precededByComma=true`. The suffix includes its parentheses when every token
can be represented in one physical source envelope. A mixed-source clause
has no invented physical envelope. Method `const` remains separate, as before.

Direct named/qualified/non-sole void parameters are diagnosed with
`syntax.invalidVoidParameter`; `void*` is permitted. An extra token after
ellipsis receives `syntax.invalidParameterEllipsis`. A complete simple
function definition inside a block receives `syntax.blockFunctionDefinition`
at its opening body brace, recovering only the actual balanced body when
available. An independent subsequent declaration or statement is kept.

The graph retains prototype versus definition scopes, ordinary parameter
types and the existing result-type interpretation. No canonical function
type, default arguments, or variadic overload/argument processing is inferred.
A visible potentially viable variadic call competitor prevents an arbitrary
fixed target. Interprocedural call dataflow and default-constructor field
initialization do not pretend a variadic constructor/function is a fixed
signature. A typedef of void, additional parameter restrictions and argument
processing remain #376/#380/#382/#384; canonical signatures remain #373.
Recursive function/array suffixes and common function declarators are
#606/#607; namespace/qualified definitions #395/#415, function-try-block #431.

A sole unnamed bare named type with unknown or proven void type blocks a guessed arity; a known non-void alias keeps its ordinary parameter behavior. GCC 14.2 and Clang 19.1 with `-std=c++03 -pedantic-errors -fsyntax-only` accepted the example and sole `typedef void V; int alias(V);`, and rejected named/non-sole/qualified direct void, extra tokens after ellipsis and a function definition in a block. These are syntax controls, not evidence that the project implements the remaining semantics.
