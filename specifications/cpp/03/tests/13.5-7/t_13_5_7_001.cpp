#include <cassert>

struct A { int v; };
A& operator+=(A& x, const A& y) { x.v += y.v; return x; }

int main() {
    A a;
    a.v = 1;
    A b;
    b.v = 2;
    a += b;
    assert(a.v == 3);
    return 0;
}
