#include <cassert>

struct A {
    int i;
    operator int() { return 7; }
};

struct B { A a1, a2; int z; };

int main() {
    A a;
    B b = { 4, a, a };
    assert(b.a1.i == 4);
    assert(b.z == 7);
    return 0;
}
