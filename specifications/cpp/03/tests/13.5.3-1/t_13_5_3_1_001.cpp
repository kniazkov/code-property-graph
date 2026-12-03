#include <cassert>

struct B { int v; };
struct D : B { };

int main() {
    D a; a.v = 1;
    D b; b.v = 2;
    b = a;
    assert(b.v == 1);
    return 0;
}
