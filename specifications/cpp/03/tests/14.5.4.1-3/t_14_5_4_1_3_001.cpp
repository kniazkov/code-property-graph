#include <cassert>

template <class T, int I> struct A { int v; };
template <int I> struct A<int, I> { long v; };

int main() {
    A<int, 3> a;
    a.v = 1;
    assert(a.v == 1);
    return 0;
}
