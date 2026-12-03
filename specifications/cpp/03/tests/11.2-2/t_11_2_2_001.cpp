#include <cassert>

struct B { int v; };
struct D : B { };

int main() {
    D d;
    d.v = 3;
    assert(d.v == 3);
    return 0;
}
