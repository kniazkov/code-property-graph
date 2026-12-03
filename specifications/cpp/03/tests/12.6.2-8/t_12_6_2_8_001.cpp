#include <cassert>

struct A {
    int v;
    A(int x) : v(x) {}
};
struct B : A {
    int j;
    int f() { return 2; }
    B() : A(1), j(f()) {}
};

int main() {
    B b;
    assert(b.v == 1);
    assert(b.j == 2);
    return 0;
}
