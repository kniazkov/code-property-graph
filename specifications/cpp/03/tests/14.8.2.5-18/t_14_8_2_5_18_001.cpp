#include <cassert>

template <template <class T> class X> struct A { };
template <template <class T> class X> void f(A<X>) { }
template <class T> struct B { };

int main() {
    A<B> ab;
    f(ab);
    assert(true);
    return 0;
}
