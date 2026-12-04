#include <cassert>

template <class T> struct A { void f(T) { } };
template <> void A<int>::f(int) { }

int main() {
    A<int> a;
    a.f(1);
    assert(true);
    return 0;
}
