#include <cassert>

template <int N> struct A { A<N>* a; };

int main() {
    A<3> x;
    x.a = 0;
    assert(x.a == 0);
    return 0;
}
