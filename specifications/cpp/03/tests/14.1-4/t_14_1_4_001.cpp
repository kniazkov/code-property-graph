#include <cassert>

template <int N> struct A { int v; };
template <int* P> struct B { int v; };

int g;
int main() {
    A<3> a;
    a.v = 3;
    B<&g> b;
    b.v = 5;
    assert(a.v == 3);
    assert(b.v == 5);
    return 0;
}
