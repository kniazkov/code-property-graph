namespace N {
    struct X { int f(); };
    int X::f() { return later; }
    int later = 1;
}
