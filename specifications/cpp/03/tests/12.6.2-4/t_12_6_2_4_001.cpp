#include <cassert>

struct A {
    int v;
    A() : v(0) {}
};
struct D {
    A a;
    int n;
    D() : n(5) {}
};

int main() {
    D d;
    assert(d.a.v == 0);
    assert(d.n == 5);
    return 0;
}
