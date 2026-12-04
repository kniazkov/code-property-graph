#include <cassert>

template <class T = float> struct B { T v; };
template <template <class TT = float> class T> struct A { T<> t; };

int main() {
    A<B> a;
    a.t.v = 1.5f;
    assert(a.t.v == 1.5f);
    return 0;
}
