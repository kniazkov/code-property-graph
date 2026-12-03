#include <cassert>

struct A { virtual int f(int a = 7) { return a; } };
struct B : A { int f(int a) { return a + 1; } };

int main() {
    B b;
    A* pa = &b;
    assert(pa->f() == 8);
    return 0;
}
