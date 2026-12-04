#include <cassert>

template <class T> struct A { T v; };
template <class T> T id(T x) { return x; }

int main() {
    A<int> a;
    a.v = 1;
    assert(a.v == 1);
    assert(id(2) == 2);
    return 0;
}
