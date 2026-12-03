#include <cassert>

struct A { int v; A(int x) : v(x) {} };

int main() {
    A a(1);
    assert(a.v == 1);
    return 0;
}
