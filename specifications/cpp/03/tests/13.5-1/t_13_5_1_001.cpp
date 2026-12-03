#include <cassert>

struct A { int v; };
A operator+(const A& x, const A& y) {
    A r;
    r.v = x.v + y.v;
    return r;
}

int main() {
    A a;
    a.v = 1;
    A b;
    b.v = 2;
    A c = a + b;
    assert(c.v == 3);
    return 0;
}
