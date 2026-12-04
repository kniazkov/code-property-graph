#include <cassert>

template <class T> struct A { int v; };
template <template <class> class T> struct B { T<int> a; };

int main() {
    B<A> b;
    b.a.v = 1;
    assert(b.a.v == 1);
    return 0;
}
