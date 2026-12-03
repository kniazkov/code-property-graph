#include <cassert>

struct A { int v; A() : v(4) {} };

int main() {
    A a;
    assert(a.v == 4);
    return 0;
}
