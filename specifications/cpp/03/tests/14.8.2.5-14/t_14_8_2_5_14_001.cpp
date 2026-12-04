#include <cassert>

template <int i> class A { };
template <int i> void f(A<i>, A<i + 1>) { }

int main() {
    A<1> a1;
    A<2> a2;
    f(a1, a2);
    assert(true);
    return 0;
}
