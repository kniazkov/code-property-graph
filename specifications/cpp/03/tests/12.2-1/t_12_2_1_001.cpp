#include <cassert>

struct A {
    int v;
    A(int x) : v(x) {}
    A(const A& o) : v(o.v) {}
};

int main() {
    const A& r = A(4);
    assert(r.v == 4);
    return 0;
}
