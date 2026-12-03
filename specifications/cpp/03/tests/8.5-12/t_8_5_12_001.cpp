#include <cassert>

struct A { int v; A(int x) : v(x) {} };

int main() {
    A a = A(3);
    A b(4);
    assert(a.v == 3);
    assert(b.v == 4);
    return 0;
}
