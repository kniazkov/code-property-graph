#include <cassert>

struct A {
    int v;
    A operator+(const A& o) const { A r; r.v = v + o.v; return r; }
};
A operator-(const A& x, const A& y) { A r; r.v = x.v - y.v; return r; }

int main() {
    A a; a.v = 5;
    A b; b.v = 2;
    A c = a + b;
    A d = a - b;
    assert(c.v == 7);
    assert(d.v == 3);
    return 0;
}
