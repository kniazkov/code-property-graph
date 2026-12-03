#include <cassert>

struct A {
    int v;
    A(int x) : v(x) {}
    A(const A& o) : v(o.v) {}
};
A make() {
    A t(3);
    return t;
}

int main() {
    A a = make();
    assert(a.v == 3);
    return 0;
}
