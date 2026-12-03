#include <cassert>

struct A { int v; };
struct B { A a; int w; };

int main() {
    B b;
    b.a.v = 1;
    b.w = 2;
    assert(b.a.v == 1);
    assert(b.w == 2);
    return 0;
}
