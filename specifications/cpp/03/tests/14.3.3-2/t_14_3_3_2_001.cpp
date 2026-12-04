#include <cassert>

template <class T> struct A { int v; };
template <class T> struct A<T*> { long v; };
template <template <class> class V> struct C { V<int*> z; };

int main() {
    C<A> c;
    c.z.v = 1;
    assert(c.z.v == 1);
    return 0;
}
