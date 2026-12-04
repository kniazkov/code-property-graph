#include <cassert>

template <class T> struct A { int v; };
template <template <class> class V> struct C { V<int> y; };

int main() {
    C<A> c;
    c.y.v = 1;
    assert(c.y.v == 1);
    return 0;
}
