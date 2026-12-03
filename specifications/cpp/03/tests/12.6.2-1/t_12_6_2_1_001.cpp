#include <cassert>

struct A {
    int v;
    A(int x) : v(x) {}
};
struct B {
    int w;
    B(int y) : w(y) {}
};
struct D : A {
    B b;
    int z;
    D(int x) : A(x), b(x + 1), z(x + 2) {}
};

int main() {
    D d(1);
    assert(d.v == 1);
    assert(d.b.w == 2);
    assert(d.z == 3);
    return 0;
}
