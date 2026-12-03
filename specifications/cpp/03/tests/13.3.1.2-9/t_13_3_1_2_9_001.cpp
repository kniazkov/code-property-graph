#include <cassert>

struct X { int v; };

int main() {
    X x;
    x.v = 1;
    X* p = &x;
    assert(p->v == 1);
    return 0;
}
