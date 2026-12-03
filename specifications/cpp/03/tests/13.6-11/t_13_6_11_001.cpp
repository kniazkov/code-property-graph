#include <cassert>

struct C { int v; };

int main() {
    int C::* m = &C::v;
    C c; c.v = 6;
    C* p = &c;
    assert(p->*m == 6);
    return 0;
}
