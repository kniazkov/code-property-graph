#include <cassert>

struct A {
    struct B { int v; };
    int a;
    int Y;
};

template <class B, class a> struct X : A {
    B b;
};

int main() {
    X<A::B, int> x;
    x.b.v = 1;
    assert(x.b.v == 1);
    return 0;
}
