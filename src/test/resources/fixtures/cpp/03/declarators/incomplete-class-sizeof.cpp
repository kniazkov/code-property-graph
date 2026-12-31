struct S; extern S s; int a = sizeof(S); int b = sizeof(s); struct S { int n; }; int c = sizeof(S); int d = sizeof(S*);
