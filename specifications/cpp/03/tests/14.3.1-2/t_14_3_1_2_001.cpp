#include <cassert>

template <class T> struct X { T v; };
struct S { int v; };

int main() {
    X<S> x;
    x.v.v = 3;
    assert(x.v.v == 3);
    return 0;
}
