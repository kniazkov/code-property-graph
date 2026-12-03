#include <cassert>

struct A {
    int v;
    A() : v(0) {}
    A(int x) : v(x) {}
};

int main() {
    A a(1);
    A b = 2;
    assert(a.v == 1);
    assert(b.v == 2);
    return 0;
}
