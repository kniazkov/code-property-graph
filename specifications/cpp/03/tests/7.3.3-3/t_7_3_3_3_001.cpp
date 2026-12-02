#include <cassert>

struct B { int f(char) { return 1; } };
struct D : B {
    using B::f;
    int f(int) { return 2; }
};

int main() {
    D d;
    assert(d.f('a') == 1);
    assert(d.f(1) == 2);
    return 0;
}
