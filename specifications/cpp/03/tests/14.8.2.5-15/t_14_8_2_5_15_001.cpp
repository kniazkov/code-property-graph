#include <cassert>

template <int i> class A { };
template <int i> void f(A<i>) { }

int main() {
    A<1> a;
    f(a);
    assert(true);
    return 0;
}
