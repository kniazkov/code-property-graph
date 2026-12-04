#include <cassert>

template <const int N> struct A { int v; };

int main() {
    A<3> a;
    a.v = 3;
    assert(a.v == 3);
    return 0;
}
