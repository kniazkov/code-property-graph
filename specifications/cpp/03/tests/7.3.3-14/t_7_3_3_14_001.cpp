#include <cassert>

struct B { int f() { return 4; } };
struct D : B { using B::f; };

int main() {
    D d;
    assert(d.f() == 4);
    return 0;
}
