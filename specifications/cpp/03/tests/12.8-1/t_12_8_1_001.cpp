#include <cassert>

struct A {
    int v;
    A(int x) : v(x) {}
    A(const A& o) : v(o.v) {}
    A& operator=(const A& o) { v = o.v; return *this; }
};

int main() {
    A a(1);
    A b = a;
    A c(0);
    c = a;
    assert(b.v == 1);
    assert(c.v == 1);
    return 0;
}
