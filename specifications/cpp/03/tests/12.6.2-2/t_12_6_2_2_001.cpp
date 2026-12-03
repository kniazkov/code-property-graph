#include <cassert>

struct A {
    int v;
    A() : v(1) {}
};
typedef A global_A;
struct C : public A { C(); };
C::C() : global_A() {}

int main() {
    C c;
    assert(c.v == 1);
    return 0;
}
