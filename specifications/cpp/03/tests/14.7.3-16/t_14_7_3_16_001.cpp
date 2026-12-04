#include <cassert>

template <class T> struct A {
    void f(T) { }
    void h(T) { }
};

template <> void A<int>::f(int) { }
template <> void A<int>::h(int) { }

int main() {
    A<int> a;
    a.f(1);
    a.h(1);
    assert(true);
    return 0;
}
