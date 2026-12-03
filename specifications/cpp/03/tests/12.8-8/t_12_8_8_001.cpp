#include <cassert>

int copies = 0;
struct A {
    int v;
    A() : v(0) {}
    A(const A& o) : v(o.v) { ++copies; }
};
struct B { A a; int n; };

int main() {
    B x;
    x.a.v = 3;
    x.n = 4;
    B y = x;
    assert(y.a.v == 3);
    assert(y.n == 4);
    assert(copies == 1);
    return 0;
}
