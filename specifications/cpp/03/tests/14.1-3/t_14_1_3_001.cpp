#include <cassert>

template <typename T> struct A { T v; };

int main() {
    A<int> a;
    a.v = 4;
    assert(a.v == 4);
    return 0;
}
