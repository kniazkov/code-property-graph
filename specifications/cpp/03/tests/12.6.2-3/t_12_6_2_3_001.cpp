#include <cassert>

struct A {
    int v;
    A() : v(0) {}
    A(int x) : v(x) {}
};
struct D {
    A a;
    int n;
    D(int x) : a(x), n(x + 1) {}
};

int main() {
    D d(4);
    assert(d.a.v == 4);
    assert(d.n == 5);
    return 0;
}
