#include <cassert>

struct A { virtual int f() { return 1; } };
struct B : A { int f() { return 2; } };

int main() {
    B b;
    A* p = &b;
    assert(p->f() == 2);
    return 0;
}
