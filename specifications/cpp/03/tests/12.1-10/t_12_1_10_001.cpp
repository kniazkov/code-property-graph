#include <cassert>

struct A {
    int v;
    A() : v(0) {}
    A(const A& o) : v(o.v + 1) {}
};

int main() {
    A a;
    a.v = 5;
    A b = a;
    assert(b.v == 6);
    return 0;
}
