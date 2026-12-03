#include <cassert>

struct B { int i; int j; };
struct A { int x; B b; };

int main() {
    A a = { 1, { 2, 3 } };
    assert(a.x == 1);
    assert(a.b.i == 2);
    assert(a.b.j == 3);
    return 0;
}
