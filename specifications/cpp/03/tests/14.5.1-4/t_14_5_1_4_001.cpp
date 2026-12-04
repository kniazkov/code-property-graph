#include <cassert>

template <class T> struct A;
template <class T> struct A { T v; };

int main() {
    A<int> a;
    a.v = 1;
    assert(a.v == 1);
    return 0;
}
