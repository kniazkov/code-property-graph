#include <cassert>

struct B { int f(int) { return 1; } };
struct D : B { int f(char*) { return 2; } };

int main() {
    D d;
    assert(d.f("x") == 2);
    assert(d.B::f(1) == 1);
    return 0;
}
