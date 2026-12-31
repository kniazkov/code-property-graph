struct S; S f(S); S bad(S s) { return s; } struct S { int n; }; S ok(S s) { return s; }
