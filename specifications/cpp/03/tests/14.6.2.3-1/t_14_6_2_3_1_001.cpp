#include <cassert>

template <int N> struct A { int n[N]; };

int main() {
    A<3> a;
    a.n[0] = 1;
    assert(a.n[0] == 1);
    return 0;
}
