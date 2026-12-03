#include <cassert>

struct A { int f() { return 1; } };
struct B { friend int A::f(); };

int main() {
    A a;
    assert(a.f() == 1);
    return 0;
}
