#include <cassert>

template <class T> struct A {
    struct B { int v; };
    void f();
};

template <class B> void A<B>::f() {
    B b;
    b.v = 1;
    assert(b.v == 1);
}

int main() {
    A<int> a;
    a.f();
    return 0;
}
