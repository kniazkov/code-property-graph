#include <cassert>

template <int I, int J> struct A { int v; };
template <int I> struct A<I, I> { long v; };

int main() {
    A<2, 2> a;
    a.v = 1;
    assert(a.v == 1);
    return 0;
}
