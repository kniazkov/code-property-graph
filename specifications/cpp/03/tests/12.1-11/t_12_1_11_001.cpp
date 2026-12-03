#include <cassert>

struct A { int v; };
union U { A a; int i; };

int main() {
    U u;
    u.i = 3;
    assert(u.i == 3);
    return 0;
}
