#include <cassert>

struct B { int f(int) { return 1; } };
struct D : B { using B::f; };

int main() {
    D d;
    assert(d.f(1) == 1);
    return 0;
}
