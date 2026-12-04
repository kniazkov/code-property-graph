#include <cassert>

template <int I, int J, class T> struct X { int v; };
template <int I, int J> struct X<I, J, int> { long v; };
template <int I> struct X<I, I, int> { char v; };

int main() {
    X<1, 1, int> a;
    a.v = 1;
    assert(a.v == 1);
    return 0;
}
