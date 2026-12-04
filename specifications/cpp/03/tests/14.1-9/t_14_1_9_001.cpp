#include <cassert>

template <class T = int> struct A { T v; };

int main() {
    A<> a;
    a.v = 3;
    assert(a.v == 3);
    return 0;
}
