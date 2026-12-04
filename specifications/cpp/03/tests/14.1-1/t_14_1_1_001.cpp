#include <cassert>

template <typename T, int N> struct A { T v[N]; };

int main() {
    A<int, 3> a;
    a.v[0] = 1;
    assert(a.v[0] == 1);
    return 0;
}
