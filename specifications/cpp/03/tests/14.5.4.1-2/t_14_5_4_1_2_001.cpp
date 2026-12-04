#include <cassert>

template <class T, int I> struct A { int v; };
template <class T> struct A<T*, 2> { long v; };

int main() {
    A<int*, 2> a;
    a.v = 1;
    assert(a.v == 1);
    return 0;
}
