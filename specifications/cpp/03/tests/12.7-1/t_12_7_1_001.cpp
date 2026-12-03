#include <cassert>

struct A { int a; };
struct B : A { int j; };

int main() {
    B b;
    b.a = 1;
    b.j = 2;
    assert(b.a == 1);
    assert(b.j == 2);
    return 0;
}
