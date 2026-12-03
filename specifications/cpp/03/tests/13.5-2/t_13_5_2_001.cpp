#include <cassert>

struct A { int v; };
A operator-(const A& x) { A r; r.v = -x.v; return r; }
A operator-(const A& x, const A& y) { A r; r.v = x.v - y.v; return r; }

int main() {
    A a;
    a.v = 5;
    A b;
    b.v = 2;
    A c = a - b;
    A d = -a;
    assert(c.v == 3);
    assert(d.v == -5);
    return 0;
}
