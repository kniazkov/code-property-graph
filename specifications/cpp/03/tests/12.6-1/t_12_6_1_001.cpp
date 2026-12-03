#include <cassert>

struct A {
    int v;
    A() : v(3) {}
};

int main() {
    A a;
    A b = A();
    assert(a.v == 3);
    assert(b.v == 3);
    return 0;
}
