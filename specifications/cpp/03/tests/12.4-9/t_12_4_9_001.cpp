#include <cassert>

struct A { int v; };
union U { A a; int i; };

int main() {
    U u;
    u.i = 2;
    assert(u.i == 2);
    return 0;
}
