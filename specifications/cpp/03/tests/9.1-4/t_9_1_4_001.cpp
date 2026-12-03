#include <cassert>

namespace N { struct A; }
struct N::A { int v; };

int main() {
    N::A a;
    a.v = 3;
    assert(a.v == 3);
    return 0;
}
