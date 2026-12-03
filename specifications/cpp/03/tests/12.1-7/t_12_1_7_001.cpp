#include <cassert>

struct A {
    int v;
    A() : v(3) {}
};
struct B { A a; };

int main() {
    B b;
    assert(b.a.v == 3);
    return 0;
}
