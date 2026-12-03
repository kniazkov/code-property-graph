#include <cassert>

struct A {
    int v;
    A() : v(0) {}
    A(const A& o) : v(o.v) {}
};
struct B { A a; };

int main() {
    B x;
    x.a.v = 5;
    B y = x;
    assert(y.a.v == 5);
    return 0;
}
