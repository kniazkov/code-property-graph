#include <cassert>

struct B { int m; };
struct D : B { };

int main() {
    D d;
    B* p = &d;
    p->m = 4;
    assert(p->m == 4);
    return 0;
}
