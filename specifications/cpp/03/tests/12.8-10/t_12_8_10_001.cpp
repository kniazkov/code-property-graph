#include <cassert>

struct A {
    int v;
    A() : v(0) {}
    A& operator=(const A& o) { v = o.v; return *this; }
};
struct B { A a; };

int main() {
    B x;
    x.a.v = 6;
    B y;
    y = x;
    assert(y.a.v == 6);
    return 0;
}
