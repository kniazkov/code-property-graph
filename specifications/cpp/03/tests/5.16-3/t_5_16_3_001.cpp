#include <cassert>

struct A {
    int v;
    A(int x) : v(x) {}
};

struct B {
    int v;
    B(const A& a) : v(a.v) {}
};

int main() {
    A a(3);
    B b = true ? a : B(a);
    assert(b.v == 3);
    return 0;
}
