#include <cassert>

struct A { int v; A() : v(5) {} };

int main() {
    A a;
    assert(a.v == 5);
    int z = int();
    assert(z == 0);
    return 0;
}
