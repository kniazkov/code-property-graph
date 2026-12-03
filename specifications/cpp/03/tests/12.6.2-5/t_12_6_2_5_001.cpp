#include <cassert>

int order[3];
int n = 0;
struct A { A() { order[n++] = 1; } };
struct B { B() { order[n++] = 2; } };
struct D : A {
    B b;
    int z;
    D() : z(0) { order[n++] = 3; }
};

int main() {
    D d;
    (void)d;
    assert(n == 3);
    assert(order[0] == 1);
    assert(order[1] == 2);
    assert(order[2] == 3);
    return 0;
}
