#include <cassert>

struct A { int v; };
struct B : A { };

int main() {
    B b;
    b.v = 3;
    A& ra = b;
    assert(ra.v == 3);
    return 0;
}
