struct S; typedef S Alias; S f(S); S* pointer(S* p) { return p; } S& reference(S& p) { return p; } void array(S a[2]) {} struct S { int n; static S self(S s) { return s; } }; S f(S s) { return s; }
