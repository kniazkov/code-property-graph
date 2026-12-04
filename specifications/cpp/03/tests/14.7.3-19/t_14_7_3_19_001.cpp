#include <cassert>

template <class T> struct A {
    template <class U> void f(U) { }
};

template <> template <class U> void A<int>::f(U) { }

int main() {
    A<int> a;
    a.f(1);
    assert(true);
    return 0;
}
