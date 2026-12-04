#include <cassert>

template <class T> struct A { void f(T) { } };
template <> struct A<int> { void f(int); };
void A<int>::f(int) { }

int main() {
    A<int> a;
    a.f(16);
    assert(true);
    return 0;
}
