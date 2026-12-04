template <class T> struct X { T v; };

void f() {
    struct S { int v; };
    X<S> x;
}

int main() {
    return 0;
}
