#include <cassert>

template <class T> struct A { T v; };

void f(A<int>& a) { a.v = 1; }

int main() {
    A<int> a;
    a.v = 0;
    f(a);
    assert(a.v == 1);
    return 0;
}
