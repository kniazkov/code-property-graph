#include <cassert>

struct A { int f(); };
int A::f() { return 3; }

int main() {
    A a;
    assert(a.f() == 3);
    return 0;
}
