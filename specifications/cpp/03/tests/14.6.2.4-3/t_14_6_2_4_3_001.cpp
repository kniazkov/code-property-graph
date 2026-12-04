#include <cassert>

template <int* P> struct A { int v; };
int g;

int main() {
    A<&g> a;
    a.v = 1;
    assert(a.v == 1);
    return 0;
}
