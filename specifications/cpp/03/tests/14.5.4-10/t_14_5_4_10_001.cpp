#include <cassert>

template <class T> struct A { int v; };
template <class T> struct A<T*> { long v; };

int main() {
    A<int*> a;
    a.v = 1;
    assert(a.v == 1);
    return 0;
}
